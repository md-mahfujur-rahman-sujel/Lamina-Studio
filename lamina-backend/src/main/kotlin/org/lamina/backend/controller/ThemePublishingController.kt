package org.lamina.backend.controller

import com.fasterxml.jackson.databind.JsonNode
import org.lamina.backend.model.MarketplaceCategory
import org.lamina.backend.model.MarketplaceThemeEntity
import org.lamina.backend.model.ModerationStatus
import org.lamina.backend.model.MonetizationTier
import org.lamina.backend.model.ThemeVersionEntity
import org.lamina.backend.repository.CreatorProfileRepository
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.repository.ThemeVersionRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.security.JwtTokenService
import org.lamina.backend.security.PublisherTrustService
import org.lamina.backend.service.ObjectStorageService
import org.lamina.backend.service.PackageValidationService
import org.lamina.backend.service.PackageMalwareScanService
import org.lamina.backend.service.MalwareScanStatus
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.Base64
import java.util.UUID

data class PublishThemeRequest(
    val packageId: String = "",
    val name: String = "",
    val description: String = "",
    val categorySlug: String = "ios-inspired",
    val version: String = "",
    val changelog: String = "",
    val requiresRoot: Boolean = false,
    val monetizationTier: String = "FREE",
    val declaredCompatibility: JsonNode? = null,
    val archiveBase64: String = "",
    val publisherSignatureBase64: String? = null,
    val signingKeyId: String? = null,
)

@RestController
@RequestMapping("/api/v1/themes")
class ThemePublishingController(
    private val jwt: JwtTokenService,
    private val users: UserRepository,
    private val profiles: CreatorProfileRepository,
    private val themes: MarketplaceThemeRepository,
    private val versions: ThemeVersionRepository,
    private val publisherKeys: PublisherSigningKeyRepository,
    private val validation: PackageValidationService,
    private val malwareScanner: PackageMalwareScanService,
    private val storage: ObjectStorageService,
    private val trust: PublisherTrustService,
    private val catalog: MarketplaceCatalogController,
) {
    @PostMapping("/publish")
    @Transactional
    fun publish(
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody request: PublishThemeRequest,
    ): ResponseEntity<Any> {
        val userId = jwt.parseUserId(authorization)
            ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val user = users.findById(userId).orElse(null)
            ?: return error(HttpStatus.UNAUTHORIZED, "Account is unavailable.")
        if (profiles.findById(userId).orElse(null) == null) {
            return error(HttpStatus.FORBIDDEN, "A creator profile is required to publish themes.")
        }
        if (request.archiveBase64.isBlank() || request.archiveBase64.length > 70_000_000) {
            return error(HttpStatus.BAD_REQUEST, "Theme archive is empty or exceeds the upload limit.")
        }
        val archiveBytes = runCatching { Base64.getDecoder().decode(request.archiveBase64) }.getOrNull()
            ?: return error(HttpStatus.BAD_REQUEST, "Theme archive must be valid base64 data.")
        val scan = validation.validateStandardPackageZip(archiveBytes)
        if (!scan.valid) return ResponseEntity.badRequest().body(mapOf("error" to (scan.errors.firstOrNull() ?: "Theme package validation failed."), "errors" to scan.errors))
        if (scan.packageType !in setOf("standard-theme", "hybrid-theme")) {
            return error(HttpStatus.BAD_REQUEST, "Only Standard Theme Packages can be published in the theme marketplace.")
        }
        if (scan.packageId != request.packageId || scan.name != request.name.trim() || scan.version != request.version.trim()) {
            return error(HttpStatus.BAD_REQUEST, "Listing identity and version must match manifest.json.")
        }
        if (scan.requiresRoot != request.requiresRoot) {
            return error(HttpStatus.BAD_REQUEST, "Root requirements must match manifest.json.")
        }
        val selectedCategory = MarketplaceCategory.entries.firstOrNull {
            it.name.equals(request.categorySlug.replace('-', '_'), true) || it.label.equals(request.categorySlug, true)
        } ?: return error(HttpStatus.BAD_REQUEST, "Unsupported marketplace category.")
        val tier = MonetizationTier.entries.firstOrNull { it.name == request.monetizationTier }
            ?: return error(HttpStatus.BAD_REQUEST, "Unsupported monetization tier.")

        val existing = themes.findByPackageId(scan.packageId!!)
        if (existing != null && existing.creatorId != userId) {
            return error(HttpStatus.CONFLICT, "This package identifier belongs to another creator.")
        }
        if (existing != null && existing.moderationStatus in setOf(ModerationStatus.WITHDRAWN.name, ModerationStatus.REVOKED_SECURITY.name)) {
            return error(HttpStatus.CONFLICT, "This listing is withdrawn or revoked and cannot be republished under the same identifier.")
        }

        // An administrator hold on a non-root listing must survive a new version upload.
        val heldByAdmin = existing != null && !existing.requiresRoot &&
            existing.moderationStatus == ModerationStatus.UNDER_REVIEW.name

        val versionNumber = scan.version!!
        if (existing != null && versions.existsByThemeIdAndVersion(existing.id, versionNumber)) {
            return error(HttpStatus.CONFLICT, "Theme version $versionNumber is already published.")
        }
        val signingKey = request.signingKeyId?.let { publisherKeys.findById(it).orElse(null) }
        if (!request.signingKeyId.isNullOrBlank() && (signingKey == null || signingKey.ownerUserId != userId)) {
            return error(HttpStatus.FORBIDDEN, "The selected publisher key is unavailable to this creator.")
        }
        if (request.requiresRoot && request.publisherSignatureBase64.isNullOrBlank()) {
            return error(HttpStatus.FORBIDDEN, "Root-capable packages require a trusted publisher signature.")
        }
        if (!request.publisherSignatureBase64.isNullOrBlank() && signingKey == null) {
            return error(HttpStatus.BAD_REQUEST, "A publisher signature requires its registered public key.")
        }
        val trustResult = trust.verifyPackageTrust(
            packageSha256Hex = scan.packageSha256Hex,
            archiveBytes = archiveBytes,
            signatureBase64 = request.publisherSignatureBase64,
            signingKey = signingKey,
            requiresRoot = request.requiresRoot,
        )
        if (!trustResult.sha256IntegrityValid || trustResult.keyRevoked ||
            (!request.publisherSignatureBase64.isNullOrBlank() && !trustResult.publisherSignatureValid) ||
            !trustResult.rootTrustSatisfied
        ) {
            return error(HttpStatus.FORBIDDEN, trustResult.trustSummary)
        }
        val malwareResult = malwareScanner.scan(archiveBytes)
        when (malwareResult.status) {
            MalwareScanStatus.CLEAN -> Unit
            MalwareScanStatus.INFECTED -> return error(HttpStatus.UNPROCESSABLE_ENTITY, "Package rejected by malware scanner.")
            MalwareScanStatus.UNAVAILABLE, MalwareScanStatus.UNSCANNED ->
                return error(HttpStatus.SERVICE_UNAVAILABLE, "Package publication is blocked because malware scanning is unavailable.")
        }

        val now = java.time.Instant.now()
        val theme = existing?.apply {
            name = scan.name!!
            description = request.description.trim().ifBlank { scan.name }
            category = selectedCategory.label
            monetizationTier = tier.name
            priceCents = 0
            requiresRoot = scan.requiresRoot
            updatedAt = now
            moderationStatus = if (scan.requiresRoot || heldByAdmin) ModerationStatus.UNDER_REVIEW.name else ModerationStatus.PUBLISHED.name
        } ?: MarketplaceThemeEntity(
            packageId = scan.packageId!!,
            creatorId = userId,
            name = scan.name!!,
            description = request.description.trim().ifBlank { scan.name },
            category = selectedCategory.label,
            monetizationTier = tier.name,
            priceCents = 0,
            requiresRoot = scan.requiresRoot,
            moderationStatus = if (scan.requiresRoot) ModerationStatus.UNDER_REVIEW.name else ModerationStatus.PUBLISHED.name,
        )
        val savedTheme = themes.saveAndFlush(theme)
        val objectKey = "themes/${savedTheme.id}/versions/${versionNumber}.zip"
        val storedKey = storage.putPackageBytes(objectKey, archiveBytes)
        cleanupOnRollback(storedKey)
        versions.save(
            ThemeVersionEntity(
                themeId = savedTheme.id,
                version = versionNumber,
                schemaVersion = scan.schemaVersion,
                packageSha256 = scan.packageSha256Hex,
                signatureBase64 = request.publisherSignatureBase64.orEmpty(),
                signatureVersion = 1,
                signingKeyId = signingKey?.keyId,
                signatureVerified = trustResult.publisherSignatureValid,
                storageObjectKey = storedKey,
                byteSize = archiveBytes.size.toLong(),
                declaredCompatibilityJson = request.declaredCompatibility?.takeIf { it.isObject }?.toString()
                    ?: scan.declaredCompatibilityJson,
                changelog = request.changelog.trim().take(2_000),
                malwareScanStatus = malwareResult.status.name,
                malwareScanSummary = malwareResult.summary,
            ),
        )
        val detailBody = if (scan.requiresRoot) {
            mapOf(
                "summary" to mapOf(
                    "themeId" to savedTheme.id.toString(),
                    "packageId" to savedTheme.packageId,
                    "name" to savedTheme.name,
                    "moderationStatus" to savedTheme.moderationStatus,
                ),
                "description" to savedTheme.description,
            )
        } else {
            catalog.getTheme(savedTheme.id).body
        }
        return ResponseEntity.status(if (scan.requiresRoot) HttpStatus.ACCEPTED else HttpStatus.CREATED).body(
            mapOf("detail" to detailBody),
        )
    }

    private fun cleanupOnRollback(objectKey: String) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCompletion(status: Int) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) storage.deletePackageBytes(objectKey)
            }
        })
    }

    private fun error(status: HttpStatus, message: String): ResponseEntity<Any> =
        ResponseEntity.status(status).body(mapOf("error" to message))
}

