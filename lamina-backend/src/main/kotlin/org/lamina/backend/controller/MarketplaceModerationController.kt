package org.lamina.backend.controller

import com.fasterxml.jackson.databind.ObjectMapper
import org.lamina.backend.model.CompatibilityReportEntity
import org.lamina.backend.model.CompatibilityTestSubmissionEntity
import org.lamina.backend.model.ModerationReportEntity
import org.lamina.backend.model.ModerationAuditEntity
import org.lamina.backend.model.ModerationStatus
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.ModerationReportRepository
import org.lamina.backend.repository.ModerationAuditRepository
import org.lamina.backend.repository.CompatibilityReportRepository
import org.lamina.backend.repository.CompatibilityTestSubmissionRepository
import org.lamina.backend.repository.CreatorProfileRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.repository.ThemeVersionRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.security.JwtTokenService
import org.lamina.backend.security.PublisherTrustService
import org.lamina.backend.service.ObjectStorageService
import org.lamina.backend.service.PackageMalwareScanService
import org.lamina.backend.service.MalwareScanStatus
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import java.security.MessageDigest

data class RootReviewDecision(val approve: Boolean, val note: String = "")
data class ModerationReportDecision(val status: String, val resolutionNote: String, val themeAction: String? = null)

// Listing actions an administrator can attach when resolving an abuse report.
private val THEME_ACTIONS = setOf("HOLD", "REVOKE_SECURITY", "RESTORE")
data class CompatibilityReviewDecision(val approve: Boolean, val note: String)

@RestController
@RequestMapping("/api/v1/admin")
class MarketplaceModerationController(
    private val jwt: JwtTokenService,
    private val users: UserRepository,
    private val themes: MarketplaceThemeRepository,
    private val versions: ThemeVersionRepository,
    private val keys: PublisherSigningKeyRepository,
    private val reports: ModerationReportRepository,
    private val auditLog: ModerationAuditRepository,
    private val compatibilitySubmissions: CompatibilityTestSubmissionRepository,
    private val compatibilityReports: CompatibilityReportRepository,
    private val profiles: CreatorProfileRepository,
    private val storage: ObjectStorageService,
    private val trust: PublisherTrustService,
    private val objectMapper: ObjectMapper,
    private val malwareScanner: PackageMalwareScanService,
) {
    @GetMapping("/compatibility-review-queue")
    @Transactional(readOnly = true)
    fun compatibilityReviewQueue(@RequestHeader("Authorization", required = false) authorization: String?): ResponseEntity<Any> {
        if (adminUserId(authorization) == null) return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        return ResponseEntity.ok(mapOf("submissions" to compatibilitySubmissions.findAllByStatusOrderByCreatedAtDesc("PENDING_REVIEW").map(::submissionDto)))
    }

    @PatchMapping("/compatibility-submissions/{submissionId}")
    @Transactional
    fun reviewCompatibilitySubmission(
        @PathVariable submissionId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody decision: CompatibilityReviewDecision,
    ): ResponseEntity<Any> {
        val adminId = adminUserId(authorization) ?: return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val submission = compatibilitySubmissions.findById(submissionId).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Compatibility report submission not found.")
        if (submission.status != "PENDING_REVIEW") return error(HttpStatus.CONFLICT, "Compatibility report submission was already reviewed.")
        if (decision.note.isBlank() || decision.note.length > 2_000) return error(HttpStatus.BAD_REQUEST, "A review note of at most 2,000 characters is required.")
        if (decision.approve) {
            val key = keys.findById(submission.signingKeyId).orElse(null)
                ?: return error(HttpStatus.CONFLICT, "The signing key is no longer available.")
            if (key.revoked) return error(HttpStatus.CONFLICT, "The report signing key has been revoked.")
            val features = runCatching { objectMapper.readValue(submission.testedFeaturesJson, List::class.java).mapNotNull { it as? String } }.getOrDefault(emptyList())
            val canonical = compatibilityCanonicalPayload(submission, features)
            val actualHash = sha256(canonical)
            val trustResult = trust.verifyPackageTrust(
                packageSha256Hex = submission.evidenceSha256,
                archiveBytes = canonical,
                signatureBase64 = submission.signatureBase64,
                signingKey = key,
                requiresRoot = false,
            )
            if (actualHash != submission.evidenceSha256 || !trustResult.publisherSignatureValid) {
                return error(HttpStatus.CONFLICT, "Signed report evidence no longer verifies.")
            }
            val profile = profiles.findById(submission.reporterUserId).orElse(null)
                ?: return error(HttpStatus.CONFLICT, "Report author profile is unavailable.")
            compatibilityReports.save(
                CompatibilityReportEntity(
                    themeId = submission.themeId,
                    manufacturer = submission.manufacturer,
                    deviceModel = submission.deviceModel,
                    androidVersion = submission.androidVersion,
                    oemFamily = submission.oemFamily,
                    firmwareFingerprint = submission.firmwareFingerprint,
                    androidApi = submission.androidApi,
                    rootEnvironment = submission.rootEnvironment,
                    testResult = submission.testResult,
                    knownLimitations = submission.notes,
                    isDeviceTested = true,
                    reporterHandle = profile.handle,
                ),
            )
            submission.status = "VERIFIED_DEVICE_TEST"
        } else {
            submission.status = "REJECTED"
        }
        submission.reviewNote = decision.note.trim()
        compatibilitySubmissions.save(submission)
        auditLog.save(
            org.lamina.backend.model.ModerationAuditEntity(
                actorUserId = adminId,
                actionType = if (decision.approve) "COMPATIBILITY_REPORT_APPROVED" else "COMPATIBILITY_REPORT_REJECTED",
                targetId = submission.id,
                resolutionNote = decision.note.trim(),
            ),
        )
        return ResponseEntity.ok(submissionDto(submission))
    }

    @GetMapping("/root-review-queue")
    @Transactional(readOnly = true)
    fun rootReviewQueue(@RequestHeader("Authorization", required = false) authorization: String?): ResponseEntity<Any> {
        if (adminUserId(authorization) == null) return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val queue = themes.findAllByModerationStatusOrderByUpdatedAtDesc(ModerationStatus.UNDER_REVIEW.name)
            .filter { it.requiresRoot }
            .mapNotNull { theme ->
                val latest = versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id).firstOrNull()
                    ?.takeIf { it.malwareScanStatus == MalwareScanStatus.CLEAN.name }
                    ?: return@mapNotNull null
                mapOf(
                    "themeId" to theme.id.toString(),
                    "packageId" to theme.packageId,
                    "name" to theme.name,
                    "description" to theme.description,
                    "creatorId" to theme.creatorId.toString(),
                    "latestVersion" to latest?.version,
                    "sha256" to latest?.packageSha256,
                    "signingKeyId" to latest?.signingKeyId,
                    "signatureVerifiedAtPublish" to latest?.signatureVerified,
                    "updatedAt" to theme.updatedAt.toString(),
                )
            }
        return ResponseEntity.ok(mapOf("themes" to queue))
    }

    @GetMapping("/malware-review-queue")
    @Transactional(readOnly = true)
    fun malwareReviewQueue(@RequestHeader("Authorization", required = false) authorization: String?): ResponseEntity<Any> {
        if (adminUserId(authorization) == null) return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val items = versions.findAllByMalwareScanStatusNotOrderByPublishedAtAsc(MalwareScanStatus.CLEAN.name)
            .filterNot { it.revoked }
            .map { version ->
                mapOf(
                    "themeId" to version.themeId.toString(),
                    "version" to version.version,
                    "status" to version.malwareScanStatus,
                    "summary" to version.malwareScanSummary,
                    "sha256" to version.packageSha256,
                    "byteSize" to version.byteSize,
                )
            }
        return ResponseEntity.ok(mapOf("versions" to items))
    }

    @PostMapping("/themes/{themeId}/versions/{version}/malware-scan")
    @Transactional
    fun rescanPackageVersion(
        @PathVariable themeId: UUID,
        @PathVariable version: String,
        @RequestHeader("Authorization", required = false) authorization: String?,
    ): ResponseEntity<Any> {
        if (adminUserId(authorization) == null) return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val packageVersion = versions.findByThemeIdAndVersionAndRevokedFalse(themeId, version)
            ?: return error(HttpStatus.NOT_FOUND, "Theme version not found.")
        val bytes = storage.getPackageBytes(packageVersion.storageObjectKey)
            ?: return error(HttpStatus.CONFLICT, "Theme archive is missing from object storage.")
        val actualSha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (!actualSha.equals(packageVersion.packageSha256, true)) {
            packageVersion.malwareScanStatus = "INFECTED"
            packageVersion.malwareScanSummary = "Stored archive failed its recorded SHA-256 integrity check."
            versions.save(packageVersion)
            return error(HttpStatus.CONFLICT, "Stored archive integrity failed; package quarantined.")
        }
        val result = malwareScanner.scan(bytes)
        packageVersion.malwareScanStatus = result.status.name
        packageVersion.malwareScanSummary = result.summary
        versions.save(packageVersion)
        return when (result.status) {
            MalwareScanStatus.CLEAN -> ResponseEntity.ok(mapOf("themeId" to themeId.toString(), "version" to version, "status" to result.status.name, "summary" to result.summary))
            MalwareScanStatus.INFECTED -> error(HttpStatus.UNPROCESSABLE_ENTITY, "Package scan detected an unsafe payload; package is quarantined.")
            MalwareScanStatus.UNAVAILABLE, MalwareScanStatus.UNSCANNED -> error(HttpStatus.SERVICE_UNAVAILABLE, "Package remains unavailable until malware scanning succeeds.")
        }
    }

    @GetMapping("/reports")
    @Transactional(readOnly = true)
    fun reportQueue(
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestParam(defaultValue = "OPEN") status: String,
    ): ResponseEntity<Any> {
        if (adminUserId(authorization) == null) return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val normalized = status.trim().uppercase()
        if (normalized !in setOf("OPEN", "RESOLVED", "REJECTED")) return error(HttpStatus.BAD_REQUEST, "Unknown moderation status.")
        return ResponseEntity.ok(mapOf("reports" to reports.findAllByStatusOrderByCreatedAtDesc(normalized).map { report ->
            reportDto(report) + mapOf("reporterUserId" to report.reporterUserId.toString(), "details" to report.details, "createdAt" to report.createdAt.toString())
        }))
    }

    @PatchMapping("/themes/{themeId}/root-review")
    @Transactional
    fun decideRootReview(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody decision: RootReviewDecision,
    ): ResponseEntity<Any> {
        val adminId = adminUserId(authorization) ?: return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val theme = themes.findById(themeId).orElse(null) ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        if (!theme.requiresRoot) return error(HttpStatus.BAD_REQUEST, "This listing does not request root capability review.")
        if (theme.moderationStatus != ModerationStatus.UNDER_REVIEW.name) return error(HttpStatus.CONFLICT, "Theme is not awaiting root review.")
        if (decision.note.trim().length > 2_000) return error(HttpStatus.BAD_REQUEST, "Review note is too long.")
        if (decision.approve) {
            val latest = versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id).firstOrNull()
                ?: return error(HttpStatus.CONFLICT, "A signed package version is required for approval.")
            if (latest.malwareScanStatus != MalwareScanStatus.CLEAN.name) {
                return error(HttpStatus.CONFLICT, "A clean malware scan is required before root package review approval.")
            }
            val bytes = storage.getPackageBytes(latest.storageObjectKey)
                ?: return error(HttpStatus.CONFLICT, "The package archive is missing from storage.")
            val key = latest.signingKeyId?.let { keys.findById(it).orElse(null) }
                ?: return error(HttpStatus.CONFLICT, "A registered signing key is required for approval.")
            val evaluated = trust.verifyPackageTrust(
                packageSha256Hex = latest.packageSha256,
                archiveBytes = bytes,
                signatureBase64 = latest.signatureBase64,
                signingKey = key,
                requiresRoot = true,
            )
            if (!evaluated.sha256IntegrityValid || !evaluated.publisherSignatureValid || !evaluated.rootTrustSatisfied || key.revoked) {
                return error(HttpStatus.CONFLICT, "Package integrity or trusted publisher signature no longer passes verification.")
            }
            theme.rootReviewApproved = true
            theme.moderationStatus = ModerationStatus.PUBLISHED.name
        } else {
            theme.rootReviewApproved = false
            theme.moderationStatus = ModerationStatus.WITHDRAWN.name
        }
        theme.updatedAt = java.time.Instant.now()
        themes.save(theme)
        auditLog.save(
            ModerationAuditEntity(
                actorUserId = adminId,
                actionType = if (decision.approve) "ROOT_PACKAGE_APPROVED" else "ROOT_PACKAGE_REJECTED",
                targetId = theme.id,
                resolutionNote = decision.note.trim(),
            ),
        )
        return ResponseEntity.ok(mapOf(
            "themeId" to theme.id.toString(),
            "moderationStatus" to theme.moderationStatus,
            "rootReviewApproved" to theme.rootReviewApproved,
            "reviewNote" to decision.note.trim(),
        ))
    }

    @PatchMapping("/reports/{reportId}")
    @Transactional
    fun resolveReport(
        @PathVariable reportId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody decision: ModerationReportDecision,
    ): ResponseEntity<Any> {
        val adminId = adminUserId(authorization) ?: return error(HttpStatus.FORBIDDEN, "Administrator authentication is required.")
        val report = reports.findById(reportId).orElse(null) ?: return error(HttpStatus.NOT_FOUND, "Report not found.")
        if (report.status != "OPEN") return error(HttpStatus.CONFLICT, "This report was already handled.")
        val status = decision.status.trim().uppercase()
        if (status !in setOf("RESOLVED", "REJECTED") || decision.resolutionNote.isBlank() || decision.resolutionNote.length > 2_000) {
            return error(HttpStatus.BAD_REQUEST, "Choose RESOLVED or REJECTED and provide a resolution note of at most 2,000 characters.")
        }
        val themeAction = decision.themeAction?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "NONE" }
        if (themeAction != null && (status != "RESOLVED" || themeAction !in THEME_ACTIONS)) {
            return error(HttpStatus.BAD_REQUEST, "A listing action must be HOLD, REVOKE_SECURITY or RESTORE, and it only applies when resolving a report.")
        }
        val reportedTheme = if (themeAction == null) null else {
            themes.findById(report.themeId).orElse(null)
                ?: return error(HttpStatus.NOT_FOUND, "The reported theme no longer exists.")
        }
        if (reportedTheme != null && themeAction != null) {
            val nextStatus = when (themeAction) {
                "HOLD" -> {
                    if (reportedTheme.moderationStatus in setOf(ModerationStatus.WITHDRAWN.name, ModerationStatus.REVOKED_SECURITY.name)) {
                        return error(HttpStatus.CONFLICT, "This listing is already withdrawn or revoked, so it cannot be put on hold.")
                    }
                    ModerationStatus.UNDER_REVIEW
                }
                "REVOKE_SECURITY" -> ModerationStatus.REVOKED_SECURITY
                else -> {
                    if (reportedTheme.moderationStatus == ModerationStatus.WITHDRAWN.name) {
                        return error(HttpStatus.CONFLICT, "The creator withdrew this listing, so a report decision cannot restore it.")
                    }
                    if (reportedTheme.requiresRoot && !reportedTheme.rootReviewApproved) {
                        return error(HttpStatus.CONFLICT, "Root-capable listings need root review approval before they can be restored.")
                    }
                    ModerationStatus.PUBLISHED
                }
            }
            reportedTheme.moderationStatus = nextStatus.name
            reportedTheme.updatedAt = java.time.Instant.now()
            themes.save(reportedTheme)
            auditLog.save(
                ModerationAuditEntity(
                    actorUserId = adminId,
                    actionType = "THEME_$themeAction",
                    targetId = reportedTheme.id,
                    resolutionNote = decision.resolutionNote.trim(),
                ),
            )
        }
        report.status = status
        report.resolutionNote = decision.resolutionNote.trim()
        reports.save(report)
        auditLog.save(
            ModerationAuditEntity(
                actorUserId = adminId,
                actionType = "ABUSE_REPORT_${status}",
                targetId = report.id,
                resolutionNote = report.resolutionNote.orEmpty(),
            ),
        )
        return ResponseEntity.ok(reportDto(report) + mapOf("themeModerationStatus" to reportedTheme?.moderationStatus))
    }

    private fun adminUserId(authorization: String?): UUID? = jwt.parseUserId(authorization)
        ?.takeIf { users.findById(it).orElse(null)?.role == "ADMIN" }

    private fun reportDto(report: ModerationReportEntity): Map<String, Any?> = mapOf(
        "reportId" to report.id.toString(),
        "themeId" to report.themeId.toString(),
        "reportType" to report.reportType,
        "status" to report.status,
        "resolutionNote" to report.resolutionNote,
    )

    private fun submissionDto(submission: CompatibilityTestSubmissionEntity): Map<String, Any?> = mapOf(
        "submissionId" to submission.id.toString(),
        "themeId" to submission.themeId.toString(),
        "reporterUserId" to submission.reporterUserId.toString(),
        "manufacturer" to submission.manufacturer,
        "model" to submission.deviceModel,
        "androidVersion" to submission.androidVersion,
        "oemFamily" to submission.oemFamily,
        "buildFingerprint" to submission.firmwareFingerprint,
        "androidApi" to submission.androidApi,
        "rootEnvironment" to submission.rootEnvironment,
        "outcome" to submission.testResult,
        "testedFeatures" to runCatching { objectMapper.readValue(submission.testedFeaturesJson, List::class.java) }.getOrDefault(emptyList<Any>()),
        "notes" to submission.notes,
        "evidenceSha256" to submission.evidenceSha256,
        "signingKeyId" to submission.signingKeyId,
        "signatureBase64" to submission.signatureBase64,
        "status" to submission.status,
        "deviceTested" to (submission.status == "VERIFIED_DEVICE_TEST"),
        "reviewNote" to submission.reviewNote,
        "createdAt" to submission.createdAt.toString(),
    )

    private fun compatibilityCanonicalPayload(submission: CompatibilityTestSubmissionEntity, features: List<String>): ByteArray =
        objectMapper.writeValueAsBytes(
            listOf(
                "lamina-compatibility-report-v1",
                submission.themeId.toString(),
                submission.manufacturer,
                submission.deviceModel,
                submission.androidVersion,
                submission.oemFamily,
                submission.firmwareFingerprint,
                submission.androidApi.toString(),
                submission.rootEnvironment,
                submission.testResult,
                objectMapper.writeValueAsString(features),
                submission.notes,
            ),
        )

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun error(status: HttpStatus, message: String): ResponseEntity<Any> =
        ResponseEntity.status(status).body(mapOf("error" to message))
}


