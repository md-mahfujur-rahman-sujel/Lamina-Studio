package org.lamina.backend.service

import jakarta.mail.internet.InternetAddress
import org.lamina.backend.model.PasswordResetTokenEntity
import org.lamina.backend.repository.PasswordResetTokenRepository
import org.lamina.backend.repository.UserRepository
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID

interface RecoveryEmailSender {
    fun sendPasswordReset(email: String, resetLink: String)
}

@Service
@ConditionalOnProperty(name = ["lamina.auth.recovery.enabled"], havingValue = "true")
class SmtpRecoveryEmailSender(
    private val mailSender: JavaMailSender,
    @Value("\${lamina.auth.mail.from:}") private val from: String,
) : RecoveryEmailSender {
    override fun sendPasswordReset(email: String, resetLink: String) {
        require(from.isNotBlank() && runCatching { InternetAddress(from).validate(); true }.getOrDefault(false)) {
            "Password recovery sender address is not configured."
        }
        val message = SimpleMailMessage().apply {
            setFrom(from)
            setTo(email)
            subject = "Reset your Lamina account password"
            text = "Use this one-time link within 30 minutes to reset your password:\n\n$resetLink\n\nIf you did not request this, ignore this message."
        }
        mailSender.send(message)
    }
}

data class PasswordRecoveryRequestResult(val emailQueued: Boolean)

@Service
class PasswordRecoveryService(
    private val users: UserRepository,
    private val resetTokens: PasswordResetTokenRepository,
    private val passwordEncoder: org.springframework.security.crypto.password.PasswordEncoder,
    private val mailSender: ObjectProvider<RecoveryEmailSender>,
    @Value("\${lamina.auth.reset-url:}") private val resetUrl: String,
) {
    private val random = SecureRandom()
    private val tokenLifetime = Duration.ofMinutes(30)

    @Transactional
    fun requestReset(email: String): PasswordRecoveryRequestResult {
        val normalizedEmail = email.trim().lowercase()
        if (normalizedEmail.isBlank() || normalizedEmail.length > 255) return PasswordRecoveryRequestResult(false)
        val user = users.findByEmailIgnoreCase(normalizedEmail) ?: return PasswordRecoveryRequestResult(false)
        val sender = mailSender.ifAvailable ?: return PasswordRecoveryRequestResult(false)
        val safeResetUrl = validatedResetUrl() ?: return PasswordRecoveryRequestResult(false)

        resetTokens.deleteAllByUserId(user.id)
        val rawTokenBytes = ByteArray(32).also(random::nextBytes)
        val rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawTokenBytes)
        val hash = sha256(rawToken)
        val entity = resetTokens.save(
            PasswordResetTokenEntity(
                id = UUID.randomUUID(),
                userId = user.id,
                tokenSha256 = hash,
                expiresAt = Instant.now().plus(tokenLifetime),
            ),
        )
        val resetLink = "$safeResetUrl#token=$rawToken"
        try {
            sender.sendPasswordReset(user.email, resetLink)
        } catch (error: Exception) {
            resetTokens.delete(entity)
            throw IllegalStateException("Password recovery email could not be delivered.", error)
        }
        return PasswordRecoveryRequestResult(true)
    }

    @Transactional
    fun resetPassword(rawToken: String, newPassword: String): Boolean {
        if (rawToken.length !in 40..64 || newPassword.length !in 8..128) return false
        val token = resetTokens.findByTokenSha256ForUpdate(sha256(rawToken)) ?: return false
        val now = Instant.now()
        if (token.usedAt != null || !token.expiresAt.isAfter(now)) return false
        val user = users.findById(token.userId).orElse(null) ?: return false
        user.passwordHash = passwordEncoder.encode(newPassword)
        user.authTokenVersion += 1
        users.save(user)
        token.usedAt = now
        resetTokens.save(token)
        resetTokens.deleteAllByUserId(user.id)
        return true
    }

    private fun validatedResetUrl(): String? {
        val parsed = runCatching { URI(resetUrl.trim()) }.getOrNull() ?: return null
        if (parsed.host.isNullOrBlank() || parsed.userInfo != null || parsed.fragment != null) return null
        val localHttp = parsed.scheme.equals("http", true) && parsed.host in setOf("localhost", "127.0.0.1", "::1")
        if (!parsed.scheme.equals("https", true) && !localHttp) return null
        return parsed.toASCIIString().trimEnd('?','&')
    }

    private fun sha256(token: String): String = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray(Charsets.US_ASCII))
        .joinToString("") { "%02x".format(it) }
}
