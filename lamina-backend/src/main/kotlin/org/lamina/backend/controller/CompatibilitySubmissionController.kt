package org.lamina.backend.controller

import com.fasterxml.jackson.databind.ObjectMapper
import org.lamina.backend.model.CompatibilityTestSubmissionEntity
import org.lamina.backend.model.ModerationStatus
import org.lamina.backend.repository.CompatibilityTestSubmissionRepository
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.security.JwtTokenService
import org.lamina.backend.security.PublisherTrustService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.security.MessageDigest
import java.util.UUID

data class CompatibilityTestSubmissionRequest(
    val manufacturer: String = "",
    val model: String = "",
    val androidVersion: String = "",
    val oemFamily: String = "",
    val buildFingerprint: String = "",
    val androidApi: Int = 0,
    val rootEnvironment: String = "NONE",
    val outcome: String = "",
    val testedFeatures: List<String> = emptyList(),
    val notes: String = "",
    val evidenceSha256: String = "",
    val signingKeyId: String = "",
    val signatureBase64: String = "",
)

@RestController
@RequestMapping("/api/v1/themes/{themeId}/compatibility-reports")
class CompatibilitySubmissionController(
    private val jwt: JwtTokenService,
    private val users: UserRepository,
    private val themes: MarketplaceThemeRepository,
    private val keys: PublisherSigningKeyRepository,
    private val submissions: CompatibilityTestSubmissionRepository,
    private val trust: PublisherTrustService,
    private val objectMapper: ObjectMapper,
) {
    @PostMapping
    @Transactional
    fun submit(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody request: CompatibilityTestSubmissionRequest,
    ): ResponseEntity<Any> {
        val userId = jwt.parseUserId(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val theme = themes.findById(themeId).orElse(null)
            ?.takeIf { it.moderationStatus == ModerationStatus.PUBLISHED.name && (!it.requiresRoot || it.rootReviewApproved) }
            ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        val normalized = normalize(request) ?: return error(HttpStatus.BAD_REQUEST, "Compatibility report fields are invalid or incomplete.")
        val key = keys.findById(normalized.signingKeyId).orElse(null)
        if (key == null || key.ownerUserId != userId || key.revoked) return error(HttpStatus.FORBIDDEN, "A non-revoked publisher key owned by this account is required.")
        val canonical = canonicalPayload(themeId, normalized)
        val actualHash = sha256(canonical)
        if (!actualHash.equals(normalized.evidenceSha256, true)) return error(HttpStatus.BAD_REQUEST, "Compatibility evidence digest does not match the report contents.")
        val verified = trust.verifyPackageTrust(
            packageSha256Hex = normalized.evidenceSha256,
            archiveBytes = canonical,
            signatureBase64 = normalized.signatureBase64,
            signingKey = key,
            requiresRoot = false,
        )
        if (!verified.publisherSignatureValid || key.revoked) return error(HttpStatus.FORBIDDEN, "Compatibility report signature verification failed.")
        val user = users.findById(userId).orElse(null) ?: return error(HttpStatus.UNAUTHORIZED, "Account is unavailable.")
        val entity = submissions.save(
            CompatibilityTestSubmissionEntity(
                themeId = theme.id,
                reporterUserId = userId,
                manufacturer = normalized.manufacturer,
                deviceModel = normalized.model,
                androidVersion = normalized.androidVersion,
                oemFamily = normalized.oemFamily,
                firmwareFingerprint = normalized.buildFingerprint,
                androidApi = normalized.androidApi,
                rootEnvironment = normalized.rootEnvironment,
                testResult = normalized.outcome,
                testedFeaturesJson = objectMapper.writeValueAsString(normalized.testedFeatures),
                notes = normalized.notes,
                evidenceSha256 = normalized.evidenceSha256.lowercase(),
                signingKeyId = normalized.signingKeyId,
                signatureBase64 = normalized.signatureBase64,
            ),
        )
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
            mapOf(
                "submissionId" to entity.id.toString(),
                "status" to entity.status,
                "deviceTested" to false,
                "message" to "Signed report received. It will not appear as device-tested until reviewed.",
                "reporter" to user.displayName,
            ),
        )
    }

    private fun normalize(request: CompatibilityTestSubmissionRequest): CompatibilityTestSubmissionRequest? {
        if (request.manufacturer.length > 120 || request.model.length > 120 || request.androidVersion.length > 32 ||
            request.oemFamily.length > 120 || request.buildFingerprint.length > 512 || request.signingKeyId.length > 80 ||
            request.signatureBase64.length > 512
        ) return null
        val manufacturer = request.manufacturer.trim()
        val model = request.model.trim()
        val androidVersion = request.androidVersion.trim()
        val oem = request.oemFamily.trim()
        val fingerprint = request.buildFingerprint.trim()
        val root = request.rootEnvironment.trim().uppercase()
        val outcome = request.outcome.trim().uppercase()
        val features = request.testedFeatures.map(String::trim).filter(String::isNotBlank).distinct().sorted()
        val notes = request.notes.trim()
        val hash = request.evidenceSha256.trim().lowercase()
        if (manufacturer.isBlank() || model.isBlank() || androidVersion.isBlank() || oem.isBlank() || fingerprint.isBlank()) return null
        if (request.androidApi !in 21..100 || root !in ROOT_ENVIRONMENTS || outcome !in OUTCOMES) return null
        if (features.isEmpty() || features.size > 64 || features.any { !FEATURE_ID.matches(it) } || notes.isBlank() || request.notes.length > 4_000) return null
        if (!SHA256.matches(hash) || request.signingKeyId.isBlank() || request.signatureBase64.isBlank()) return null
        return request.copy(
            manufacturer = manufacturer,
            model = model,
            androidVersion = androidVersion,
            oemFamily = oem,
            buildFingerprint = fingerprint,
            rootEnvironment = root,
            outcome = outcome,
            testedFeatures = features,
            notes = notes,
            evidenceSha256 = hash,
            signingKeyId = request.signingKeyId.trim(),
        )
    }

    private fun canonicalPayload(themeId: UUID, report: CompatibilityTestSubmissionRequest): ByteArray = objectMapper.writeValueAsBytes(
        listOf(
            "lamina-compatibility-report-v1",
            themeId.toString(),
            report.manufacturer,
            report.model,
            report.androidVersion,
            report.oemFamily,
            report.buildFingerprint,
            report.androidApi.toString(),
            report.rootEnvironment,
            report.outcome,
            objectMapper.writeValueAsString(report.testedFeatures),
            report.notes,
        ),
    )

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun error(status: HttpStatus, message: String): ResponseEntity<Any> = ResponseEntity.status(status).body(mapOf("error" to message))

    companion object {
        private val SHA256 = Regex("^[a-f0-9]{64}$")
        private val FEATURE_ID = Regex("^[A-Za-z0-9._-]{1,64}$")
        private val ROOT_ENVIRONMENTS = setOf("NONE", "MAGISK", "KERNEL_SU", "APATCH", "OTHER")
        private val OUTCOMES = setOf("PASSED", "PARTIAL", "FAILED")
    }
}
