package org.lamina.backend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lamina.backend.model.PasswordResetTokenEntity
import org.lamina.backend.model.UserEntity
import org.lamina.backend.repository.PasswordResetTokenRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.service.PasswordRecoveryService
import org.lamina.backend.service.RecoveryEmailSender
import org.mockito.Mockito
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentCaptor
import org.springframework.beans.factory.ObjectProvider
import org.springframework.security.crypto.password.PasswordEncoder
import java.time.Instant

class PasswordRecoveryServiceTest {
    @Test
    fun `reset token is delivered once stored only by digest expires and invalidates earlier access tokens`() {
        val user = UserEntity(email = "creator@example.com", passwordHash = "old-hash")
        val users = Mockito.mock(UserRepository::class.java)
        val tokens = Mockito.mock(PasswordResetTokenRepository::class.java)
        val encoder = Mockito.mock(PasswordEncoder::class.java)
        val sender = CapturingRecoveryEmailSender()
        @Suppress("UNCHECKED_CAST")
        val senderProvider = Mockito.mock(ObjectProvider::class.java) as ObjectProvider<RecoveryEmailSender>
        Mockito.`when`(senderProvider.ifAvailable).thenReturn(sender)
        Mockito.`when`(users.findByEmailIgnoreCase("creator@example.com")).thenReturn(user)
        Mockito.`when`(users.findById(user.id)).thenReturn(java.util.Optional.of(user))
        Mockito.`when`(encoder.encode("new-secure-password")).thenReturn("new-bcrypt-hash")
        Mockito.`when`(tokens.save(any(PasswordResetTokenEntity::class.java))).thenAnswer { it.arguments[0] }

        val service = PasswordRecoveryService(users, tokens, encoder, senderProvider, "https://studio.example/reset-password")
        assertTrue(service.requestReset(" CREATOR@example.com ").emailQueued)
        val rawToken = sender.resetLink!!.substringAfter("#token=")
        assertEquals(43, rawToken.length)

        val tokenCaptor = ArgumentCaptor.forClass(PasswordResetTokenEntity::class.java)
        Mockito.verify(tokens).save(tokenCaptor.capture())
        val storedToken = tokenCaptor.value
        assertFalse(storedToken.tokenSha256.contains(rawToken))
        assertEquals(64, storedToken.tokenSha256.length)
        assertTrue(storedToken.expiresAt.isAfter(Instant.now()))

        Mockito.`when`(tokens.findByTokenSha256ForUpdate(storedToken.tokenSha256)).thenReturn(storedToken)
        assertTrue(service.resetPassword(rawToken, "new-secure-password"))
        assertEquals("new-bcrypt-hash", user.passwordHash)
        assertEquals(1, user.authTokenVersion)
        assertFalse(service.resetPassword(rawToken, "another-secure-password"))
        Mockito.verify(tokens, Mockito.times(2)).deleteAllByUserId(user.id)
    }

    @Test
    fun `unknown users, missing delivery, unsafe reset URLs, and expired tokens do not expose or consume accounts`() {
        val user = UserEntity(email = "creator@example.com", passwordHash = "old-hash")
        val users = Mockito.mock(UserRepository::class.java)
        val tokens = Mockito.mock(PasswordResetTokenRepository::class.java)
        val encoder = Mockito.mock(PasswordEncoder::class.java)
        @Suppress("UNCHECKED_CAST")
        val senderProvider = Mockito.mock(ObjectProvider::class.java) as ObjectProvider<RecoveryEmailSender>
        Mockito.`when`(users.findByEmailIgnoreCase("missing@example.com")).thenReturn(null)
        Mockito.`when`(users.findByEmailIgnoreCase("creator@example.com")).thenReturn(user)
        Mockito.`when`(senderProvider.ifAvailable).thenReturn(null)

        val noDelivery = PasswordRecoveryService(users, tokens, encoder, senderProvider, "http://public.example/reset")
        assertFalse(noDelivery.requestReset("missing@example.com").emailQueued)
        assertFalse(noDelivery.requestReset("creator@example.com").emailQueued)
        Mockito.verify(tokens, Mockito.never()).save(any(PasswordResetTokenEntity::class.java))

        Mockito.`when`(senderProvider.ifAvailable).thenReturn(CapturingRecoveryEmailSender())
        val unsafeUrl = PasswordRecoveryService(users, tokens, encoder, senderProvider, "http://recovery.example/reset")
        assertFalse(unsafeUrl.requestReset("creator@example.com").emailQueued)
        Mockito.verify(tokens, Mockito.never()).save(any(PasswordResetTokenEntity::class.java))

        val rawExpiredToken = "x".repeat(43)
        val tokenHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(rawExpiredToken.toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it) }
        val expired = PasswordResetTokenEntity(
            userId = user.id,
            tokenSha256 = tokenHash,
            expiresAt = Instant.now().minusSeconds(1),
        )
        Mockito.`when`(tokens.findByTokenSha256ForUpdate(expired.tokenSha256)).thenReturn(expired)
        val recoveryService = PasswordRecoveryService(users, tokens, encoder, senderProvider, "https://studio.example/reset")
        assertFalse(recoveryService.resetPassword(rawExpiredToken, "new-secure-password"))
        Mockito.verify(users, Mockito.never()).save(user)
    }

    private class CapturingRecoveryEmailSender : RecoveryEmailSender {
        var resetLink: String? = null
        override fun sendPasswordReset(email: String, resetLink: String) {
            this.resetLink = resetLink
        }
    }
}
