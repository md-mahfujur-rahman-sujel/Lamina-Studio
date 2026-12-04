package org.lamina.backend.controller

import org.lamina.backend.model.MarketplaceCategory
import org.lamina.backend.model.ModerationStatus
import org.lamina.backend.model.ModerationReportEntity
import org.lamina.backend.model.PublisherSigningKeyEntity
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.ModerationReportRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.security.JwtTokenService
import org.lamina.backend.security.PublisherTrustService
import org.lamina.backend.service.PackageValidationService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.security.KeyFactory
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

data class AuthRegisterRequest(val email: String, val password: String, val displayName: String, val handle: String)
data class AuthLoginRequest(val email: String, val password: String)
data class KeyRegisterRequest(val algorithm: String = "SHA256withECDSA", val publicKeySpkiBase64: String, val rotateFromKeyId: String? = null)
data class KeyRevokeRequest(val reason: String)
data class ModerationReportRequest(val reportType: String, val details: String)

@RestController
@RequestMapping(path = ["/api/v1", "/api/v1/marketplace"])
class MarketplaceV1Controller(
    private val jwtService: JwtTokenService,
    private val validationService: PackageValidationService,
    private val trustService: PublisherTrustService,
    private val publisherKeys: PublisherSigningKeyRepository,
    private val themes: MarketplaceThemeRepository,
    private val moderationReports: ModerationReportRepository,
) {
    @GetMapping("/categories")
    fun listCategories(): List<String> = MarketplaceCategory.entries.map { it.label }

    @PostMapping("/themes/validate-upload")
    fun validateUpload(
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestParam("packageFile") packageFile: MultipartFile,
    ): ResponseEntity<Map<String, Any?>> {
        val caller = jwtService.parseUserId(authorization)
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Authentication required."))
        val scan = validationService.validateStandardPackageZip(packageFile.bytes)
        return if (scan.valid) {
            ResponseEntity.ok(
                mapOf(
                    "valid" to true,
                    "callerId" to caller.toString(),
                    "packageId" to scan.packageId,
                    "version" to scan.version,
                    "schemaVersion" to scan.schemaVersion,
                    "requiresRoot" to scan.requiresRoot,
                    "packageSha256" to scan.packageSha256Hex,
                ),
            )
        } else {
            ResponseEntity.badRequest().body(mapOf("valid" to false, "errors" to scan.errors))
        }
    }

    @PostMapping("/themes/{themeId}/report")
    fun reportTheme(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody req: ModerationReportRequest,
    ): ResponseEntity<Map<String, Any>> {
        val caller = jwtService.parseUserId(authorization)
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Authentication required."))
        val theme = themes.findById(themeId).orElse(null)
        if (theme == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mapOf("error" to "Theme not found."))
        }
        val reportType = req.reportType.trim().uppercase()
        val allowedTypes = setOf(
            "MALWARE_SUSPECT",
            "COPYRIGHT",
            "COPYRIGHT_INFRINGEMENT",
            "MISLEADING",
            "MISLEADING_COMPATIBILITY",
            "SUSPICIOUS_CREATOR",
            "BROKEN_PACKAGE",
            "OTHER",
        )
        if (reportType !in allowedTypes || req.details.isBlank() || req.details.length > 4_000) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Report type or details are invalid."))
        }
        if (moderationReports.existsByThemeIdAndReporterUserIdAndStatus(themeId, caller, "OPEN")) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(mapOf("error" to "An open report from this account already exists."))
        }
        val saved = moderationReports.save(
            ModerationReportEntity(themeId = themeId, reporterUserId = caller, reportType = reportType, details = req.details.trim()),
        )
        return ResponseEntity.accepted().body(
            mapOf(
                "reportId" to saved.id.toString(),
                "themeId" to themeId.toString(),
                "reporterId" to caller.toString(),
                "reportType" to reportType,
                "status" to ModerationStatus.UNDER_REVIEW.name,
                "moderationStatus" to theme.moderationStatus,
            ),
        )
    }

    @PostMapping("/keys", "/keys/rotate")
    fun registerPublisherKey(
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody req: KeyRegisterRequest,
    ): ResponseEntity<Map<String, Any?>> {
        val ownerId = jwtService.parseUserId(authorization)
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Authentication required."))
        val algorithm = req.algorithm.trim()
        if (algorithm != "SHA256withECDSA") {
            return ResponseEntity.badRequest().body(mapOf("error" to "Only SHA256withECDSA publisher keys are supported."))
        }
        val publicBytes = runCatching { Base64.getDecoder().decode(req.publicKeySpkiBase64) }.getOrNull()
            ?: return ResponseEntity.badRequest().body(mapOf("error" to "Public key must be valid base64 SPKI data."))
        val validKey = runCatching {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicBytes))
            val params = (key as java.security.interfaces.ECPublicKey).params
            params.order.bitLength() == 256
        }.getOrDefault(false)
        if (!validKey) return ResponseEntity.badRequest().body(mapOf("error" to "Publisher key must be a valid P-256 ECDSA public key."))
        val previous = req.rotateFromKeyId?.let { publisherKeys.findById(it).orElse(null) }
        if (!req.rotateFromKeyId.isNullOrBlank() && (previous == null || previous.ownerUserId != ownerId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(mapOf("error" to "Rotation source key is unavailable to this creator."))
        }
        val keyId = "lamina-" + java.security.MessageDigest.getInstance("SHA-256").digest(publicBytes)
            .joinToString("") { "%02x".format(it) }.take(24)
        val existing = publisherKeys.findById(keyId).orElse(null)
        if (existing != null) {
            return if (existing.ownerUserId == ownerId && !existing.revoked) {
                ResponseEntity.ok(mapOf("keyId" to existing.keyId, "keyVersion" to existing.keyVersion, "algorithm" to existing.algorithm, "publicKeySpkiBase64" to existing.publicKeySpkiBase64, "revoked" to false))
            } else ResponseEntity.status(HttpStatus.CONFLICT).body(mapOf("error" to "This publisher key is already registered."))
        }
        val version = (publisherKeys.findAllByOwnerUserIdOrderByKeyVersionDesc(ownerId).maxOfOrNull { it.keyVersion } ?: 0) + 1
        val saved = publisherKeys.save(
            PublisherSigningKeyEntity(
                keyId = keyId,
                ownerUserId = ownerId,
                algorithm = algorithm,
                publicKeySpkiBase64 = Base64.getEncoder().encodeToString(publicBytes),
                keyVersion = version,
                rotatedFromKeyId = previous?.keyId,
            ),
        )
        return ResponseEntity.status(HttpStatus.CREATED).body(
            mapOf("keyId" to saved.keyId, "keyVersion" to saved.keyVersion, "algorithm" to saved.algorithm, "publicKeySpkiBase64" to saved.publicKeySpkiBase64, "revoked" to saved.revoked),
        )
    }

    @GetMapping("/keys")
    fun listPublisherKeys(@RequestHeader("Authorization", required = false) authorization: String?): ResponseEntity<Any> {
        val ownerId = jwtService.parseUserId(authorization)
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Authentication required."))
        return ResponseEntity.ok(mapOf("keys" to publisherKeys.findAllByOwnerUserIdOrderByKeyVersionDesc(ownerId).map {
            mapOf("keyId" to it.keyId, "keyVersion" to it.keyVersion, "algorithm" to it.algorithm, "publicKeySpkiBase64" to it.publicKeySpkiBase64, "revoked" to it.revoked, "revokedReason" to it.revocationReason)
        }))
    }

    @PostMapping("/keys/{keyId}/revoke")
    fun revokePublisherKey(
        @PathVariable keyId: String,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody req: KeyRevokeRequest,
    ): ResponseEntity<Map<String, Any?>> {
        val ownerId = jwtService.parseUserId(authorization)
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Authentication required."))
        val key = publisherKeys.findById(keyId).orElse(null)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND).body(mapOf("error" to "Publisher key not found."))
        if (key.ownerUserId != ownerId) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(mapOf("error" to "Publisher key belongs to another creator."))
        if (req.reason.isBlank() || req.reason.length > 500) return ResponseEntity.badRequest().body(mapOf("error" to "A revocation reason of at most 500 characters is required."))
        key.revoked = true
        key.revocationReason = req.reason.trim()
        publisherKeys.save(key)
        return ResponseEntity.ok(mapOf("keyId" to key.keyId, "revoked" to true, "revokedReason" to key.revocationReason))
    }
}
