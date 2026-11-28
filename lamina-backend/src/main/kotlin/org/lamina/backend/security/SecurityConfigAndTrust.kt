package org.lamina.backend.security

import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.lamina.backend.model.PublisherSigningKeyEntity
import org.lamina.backend.repository.UserRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.stereotype.Service
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

@Configuration
class SecurityConfig {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder(12)

    @Bean
    fun corsConfigurationSource(@Value("\${lamina.web.allowed-origins:http://localhost:5173}") originsValue: String): CorsConfigurationSource {
        val configuration = CorsConfiguration().apply {
            allowedOrigins = originsValue.split(',').map(String::trim).filter(String::isNotBlank)
            allowedMethods = listOf("GET", "POST", "PATCH", "DELETE", "OPTIONS")
            allowedHeaders = listOf("Authorization", "Content-Type")
            exposedHeaders = listOf("Content-Disposition", "Content-Length", "Retry-After", "X-RateLimit-Limit", "X-RateLimit-Remaining")
            allowCredentials = false
            maxAge = 3600
        }
        return UrlBasedCorsConfigurationSource().apply { registerCorsConfiguration("/api/**", configuration) }
    }

    @Bean
    fun filterChain(http: HttpSecurity): SecurityFilterChain =
        http.cors { }
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { auth ->
                auth.requestMatchers("/api/v1/auth/**", "/api/v1/themes/**", "/api/v1/keys/public/**").permitAll()
                    .anyRequest().permitAll() // Controller-level JWT verification enforces user/creator checks cleanly
            }
            .build()
}

@Service
class JwtTokenService(
    @Value("\${lamina.security.jwt-secret:}") configuredSecret: String,
    @Value("\${lamina.security.jwt-expiration-ms:86400000}") private val expirationMs: Long,
    private val users: UserRepository? = null,
) {
    private val key: SecretKey = configuredSecret.toByteArray().let { secretBytes ->
        require(secretBytes.size >= 32) {
            "LAMINA_JWT_SECRET must contain at least 32 bytes; configure it before starting the backend."
        }
        Keys.hmacShaKeyFor(secretBytes)
    }

    fun issueToken(userId: UUID, email: String, role: String, authTokenVersion: Int = 0): String {
        val now = Date()
        return Jwts.builder()
            .subject(userId.toString())
            .claim("email", email)
            .claim("role", role)
            .claim("authv", authTokenVersion)
            .issuedAt(now)
            .expiration(Date(now.time + expirationMs))
            .signWith(key)
            .compact()
    }

    fun parseUserId(bearerHeader: String?): UUID? {
        val header = bearerHeader?.trim()?.takeIf { it.startsWith("Bearer ", ignoreCase = true) } ?: return null
        val token = header.substringAfter(' ').trim().takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            val claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).payload
            val userId = UUID.fromString(claims.subject)
            val issuedVersion = (claims["authv"] as? Number)?.toInt() ?: 0
            val currentVersion = users?.findById(userId)?.orElse(null)?.authTokenVersion
            if (users != null && (currentVersion == null || currentVersion != issuedVersion)) null else userId
        }.getOrNull()
    }
}

data class TrustEvaluationResult(
    val sha256IntegrityValid: Boolean,
    val publisherSignatureValid: Boolean,
    val keyRevoked: Boolean,
    val rootTrustSatisfied: Boolean,
    val trustSummary: String,
)

@Service
class PublisherTrustService {

    /**
     * Strictly separates SHA-256 package integrity from cryptographic publisher identity.
     * Root modifications (`requiresRoot == true`) MUST carry a non-revoked cryptographic publisher signature.
     */
    fun verifyPackageTrust(
        packageSha256Hex: String,
        archiveBytes: ByteArray,
        signatureBase64: String?,
        signingKey: PublisherSigningKeyEntity?,
        requiresRoot: Boolean,
    ): TrustEvaluationResult {
        val computedSha256Hex = java.security.MessageDigest.getInstance("SHA-256")
            .digest(archiveBytes)
            .joinToString("") { "%02x".format(it) }
        val shaOk = packageSha256Hex.equals(computedSha256Hex, ignoreCase = true)
        if (!shaOk) {
            return TrustEvaluationResult(
                sha256IntegrityValid = false,
                publisherSignatureValid = false,
                keyRevoked = signingKey?.revoked == true,
                rootTrustSatisfied = false,
                trustSummary = "SHA-256 package checksum mismatch.",
            )
        }

        if (signingKey == null || signatureBase64.isNullOrBlank()) {
            return TrustEvaluationResult(
                sha256IntegrityValid = true,
                publisherSignatureValid = false,
                keyRevoked = false,
                rootTrustSatisfied = !requiresRoot,
                trustSummary = if (requiresRoot) {
                    "Rejected for root distribution: SHA-256 hash verified, but cryptographic publisher signature is required."
                } else {
                    "SHA-256 integrity verified (unsigned standard visual package)."
                },
            )
        }

        if (signingKey.revoked) {
            return TrustEvaluationResult(
                sha256IntegrityValid = true,
                publisherSignatureValid = false,
                keyRevoked = true,
                rootTrustSatisfied = false,
                trustSummary = "Signing key ${signingKey.keyId} has been revoked (${signingKey.revocationReason ?: "security revocation"}).",
            )
        }

        val sigOk = runCatching {
            val pubBytes = Base64.getDecoder().decode(signingKey.publicKeySpkiBase64)
            val sigBytes = Base64.getDecoder().decode(signatureBase64)
            val keyAlgo = if (signingKey.algorithm.contains("ECDSA", ignoreCase = true)) "EC" else "RSA"
            val pubKey = KeyFactory.getInstance(keyAlgo).generatePublic(X509EncodedKeySpec(pubBytes))
            Signature.getInstance(signingKey.algorithm).run {
                initVerify(pubKey)
                update(archiveBytes)
                verify(sigBytes)
            }
        }.getOrDefault(false)

        return TrustEvaluationResult(
            sha256IntegrityValid = true,
            publisherSignatureValid = sigOk,
            keyRevoked = false,
            rootTrustSatisfied = sigOk || !requiresRoot,
            trustSummary = if (sigOk) {
                "Cryptographically signed by key ${signingKey.keyId} (v${signingKey.keyVersion}) with verified SHA-256."
            } else {
                "SHA-256 valid, but cryptographic publisher signature failed verification."
            },
        )
    }
}
