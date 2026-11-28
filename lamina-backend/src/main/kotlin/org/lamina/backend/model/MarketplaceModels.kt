package org.lamina.backend.model

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class MarketplaceCategory(val label: String) {
    IOS_INSPIRED("iOS-inspired"),
    MACOS_INSPIRED("macOS-inspired"),
    MINIMAL("Minimal"),
    DARK("Dark"),
    GLASS("Glass"),
    MATERIAL_INSPIRED("Material-inspired"),
    FUTURISTIC("Futuristic"),
    NATURE("Nature"),
    PRODUCTIVITY("Productivity"),
    CUSTOM_COLLECTIONS("Custom collections"),
}

enum class ModerationStatus { PUBLISHED, UNDER_REVIEW, WITHDRAWN, REVOKED_SECURITY }
enum class MonetizationTier { FREE, PREMIUM, SUBSCRIPTION_INCLUDED }

@Entity
@Table(name = "users")
class UserEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(nullable = false, unique = true, length = 255) val email: String = "",
    @Column(name = "password_hash", nullable = false, length = 255) var passwordHash: String = "",
    @Column(name = "display_name", nullable = false, length = 120) var displayName: String = "",
    @Column(nullable = false, length = 32) var role: String = "CREATOR",
    @Column(name = "avatar_url", columnDefinition = "TEXT") var avatarUrl: String? = null,
    @Column(name = "preferences_json", nullable = false, columnDefinition = "TEXT") var preferencesJson: String = "{}",
    @Column(name = "suspicious_flagged", nullable = false) var suspiciousFlagged: Boolean = false,
    @Column(name = "auth_token_version", nullable = false) var authTokenVersion: Int = 0,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Entity
@Table(name = "creator_profiles")
class CreatorProfileEntity(
    @Id @Column(name = "user_id") val userId: UUID = UUID.randomUUID(),
    @Column(nullable = false, unique = true, length = 64) val handle: String = "",
    @Column(nullable = false, columnDefinition = "TEXT") var bio: String = "",
    @Column(name = "portfolio_url", columnDefinition = "TEXT") var portfolioUrl: String? = null,
    @Column(name = "verified_creator", nullable = false) var verifiedCreator: Boolean = false,
    @Column(name = "total_downloads", nullable = false) var totalDownloads: Long = 0L,
)

@Entity
@Table(name = "publisher_signing_keys")
class PublisherSigningKeyEntity(
    @Id @Column(name = "key_id", length = 80) val keyId: String = "",
    @Column(name = "owner_user_id", nullable = false) val ownerUserId: UUID = UUID.randomUUID(),
    @Column(nullable = false, length = 40) val algorithm: String = "SHA256withECDSA",
    @Column(name = "public_key_spki_base64", nullable = false, columnDefinition = "TEXT") val publicKeySpkiBase64: String = "",
    @Column(name = "key_version", nullable = false) val keyVersion: Int = 1,
    @Column(nullable = false) var revoked: Boolean = false,
    @Column(name = "revocation_reason", columnDefinition = "TEXT") var revocationReason: String? = null,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
    @Column(name = "rotated_from_key_id") val rotatedFromKeyId: String? = null,
)

@Entity
@Table(name = "marketplace_themes")
class MarketplaceThemeEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "package_id", nullable = false, unique = true, length = 120) val packageId: String = "",
    @Column(name = "creator_id", nullable = false) val creatorId: UUID = UUID.randomUUID(),
    @Column(nullable = false, length = 80) var name: String = "",
    @Column(nullable = false, columnDefinition = "TEXT") var description: String = "",
    @Column(nullable = false, length = 48) var category: String = MarketplaceCategory.IOS_INSPIRED.label,
    @Column(nullable = false) var featured: Boolean = false,
    @Column(name = "featured_placement_tier", nullable = false, length = 32) var featuredPlacementTier: String = "ORGANIC",
    @Column(name = "monetization_tier", nullable = false, length = 24) var monetizationTier: String = MonetizationTier.FREE.name,
    @Column(name = "price_cents", nullable = false) var priceCents: Int = 0,
    @Column(name = "requires_root", nullable = false) var requiresRoot: Boolean = false,
    @Column(name = "root_review_approved", nullable = false) var rootReviewApproved: Boolean = false,
    @Column(name = "moderation_status", nullable = false, length = 32) var moderationStatus: String = ModerationStatus.PUBLISHED.name,
    @Column(name = "download_count", nullable = false) var downloadCount: Long = 0L,
    @Column(name = "rating_avg", nullable = false) var ratingAvg: Double = 0.0,
    @Column(name = "rating_count", nullable = false) var ratingCount: Int = 0,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
    @Column(name = "updated_at", nullable = false) var updatedAt: Instant = Instant.now(),
)

@Entity
@Table(name = "theme_versions")
class ThemeVersionEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "theme_id", nullable = false) val themeId: UUID = UUID.randomUUID(),
    @Column(nullable = false, length = 32) val version: String = "1.0.0",
    @Column(name = "schema_version", nullable = false) val schemaVersion: Int = 2,
    @Column(name = "package_sha256", nullable = false, columnDefinition = "CHAR(64)") val packageSha256: String = "",
    @Column(name = "signature_base64", nullable = false, columnDefinition = "TEXT") val signatureBase64: String = "",
    @Column(name = "signature_version", nullable = false) val signatureVersion: Int = 1,
    @Column(name = "signing_key_id") val signingKeyId: String? = null,
    @Column(name = "signature_verified", nullable = false) val signatureVerified: Boolean = false,
    @Column(name = "storage_object_key", nullable = false, columnDefinition = "TEXT") val storageObjectKey: String = "",
    @Column(name = "byte_size", nullable = false) val byteSize: Long = 0L,
    @Column(name = "declared_compatibility_json", nullable = false, columnDefinition = "TEXT") val declaredCompatibilityJson: String = "{}",
    @Column(nullable = false, columnDefinition = "TEXT") val changelog: String = "",
    @Column(name = "malware_scan_status", nullable = false, length = 32) var malwareScanStatus: String = "UNSCANNED",
    @Column(name = "malware_scan_summary", nullable = false, columnDefinition = "TEXT") var malwareScanSummary: String = "",
    @Column(nullable = false) var revoked: Boolean = false,
    @Column(name = "published_at", nullable = false) val publishedAt: Instant = Instant.now(),
)

@Entity
@Table(name = "theme_compatibility_reports")
class CompatibilityReportEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "theme_id", nullable = false) val themeId: UUID = UUID.randomUUID(),
    @Column(nullable = false, length = 120) val manufacturer: String = "",
    @Column(name = "device_model", nullable = false, length = 120) val deviceModel: String = "",
    @Column(name = "android_version", nullable = false, length = 32) val androidVersion: String = "",
    @Column(name = "oem_family", nullable = false, length = 120) val oemFamily: String = "",
    @Column(name = "firmware_fingerprint", nullable = false, columnDefinition = "TEXT") val firmwareFingerprint: String = "",
    @Column(name = "android_api", nullable = false) val androidApi: Int = 35,
    @Column(name = "root_environment", nullable = false, length = 40) val rootEnvironment: String = "NONE",
    @Column(name = "test_result", nullable = false, length = 32) val testResult: String = "PASSED",
    @Column(name = "known_limitations", nullable = false, columnDefinition = "TEXT") val knownLimitations: String = "",
    @Column(name = "is_device_tested", nullable = false) val isDeviceTested: Boolean = true,
    @Column(name = "reporter_handle", nullable = false, length = 64) val reporterHandle: String = "",
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Entity
@Table(name = "compatibility_test_submissions")
class CompatibilityTestSubmissionEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "theme_id", nullable = false) val themeId: UUID = UUID.randomUUID(),
    @Column(name = "reporter_user_id", nullable = false) val reporterUserId: UUID = UUID.randomUUID(),
    @Column(nullable = false, length = 120) val manufacturer: String = "",
    @Column(name = "device_model", nullable = false, length = 120) val deviceModel: String = "",
    @Column(name = "android_version", nullable = false, length = 32) val androidVersion: String = "",
    @Column(name = "oem_family", nullable = false, length = 120) val oemFamily: String = "",
    @Column(name = "firmware_fingerprint", nullable = false, columnDefinition = "TEXT") val firmwareFingerprint: String = "",
    @Column(name = "android_api", nullable = false) val androidApi: Int = 0,
    @Column(name = "root_environment", nullable = false, length = 40) val rootEnvironment: String = "NONE",
    @Column(name = "test_result", nullable = false, length = 32) val testResult: String = "PARTIAL",
    @Column(name = "tested_features_json", nullable = false, columnDefinition = "TEXT") val testedFeaturesJson: String = "[]",
    @Column(nullable = false, columnDefinition = "TEXT") val notes: String = "",
    @Column(name = "evidence_sha256", nullable = false, columnDefinition = "CHAR(64)") val evidenceSha256: String = "",
    @Column(name = "signing_key_id", nullable = false, length = 80) val signingKeyId: String = "",
    @Column(name = "signature_base64", nullable = false, columnDefinition = "TEXT") val signatureBase64: String = "",
    @Column(nullable = false, length = 32) var status: String = "PENDING_REVIEW",
    @Column(name = "review_note", columnDefinition = "TEXT") var reviewNote: String? = null,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Entity
@Table(name = "moderation_reports")
class ModerationReportEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "theme_id", nullable = false) val themeId: UUID = UUID.randomUUID(),
    @Column(name = "reporter_user_id", nullable = false) val reporterUserId: UUID = UUID.randomUUID(),
    @Column(name = "report_type", nullable = false, length = 40) val reportType: String = "MALWARE_SUSPECT",
    @Column(nullable = false, columnDefinition = "TEXT") val details: String = "",
    @Column(nullable = false, length = 32) var status: String = "OPEN",
    @Column(name = "resolution_note", columnDefinition = "TEXT") var resolutionNote: String? = null,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Entity
@Table(name = "moderation_audit_log")
class ModerationAuditEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "actor_user_id", nullable = false) val actorUserId: UUID = UUID.randomUUID(),
    @Column(name = "action_type", nullable = false, length = 64) val actionType: String = "REPORT_RESOLUTION",
    @Column(name = "target_id", nullable = false) val targetId: UUID = UUID.randomUUID(),
    @Column(name = "resolution_note", nullable = false, columnDefinition = "TEXT") val resolutionNote: String = "",
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Embeddable
data class ThemeFavoriteId(
    @Column(name = "theme_id") val themeId: UUID = UUID(0, 0),
    @Column(name = "user_id") val userId: UUID = UUID(0, 0),
)

@Entity
@Table(name = "theme_favorites")
class ThemeFavoriteEntity(
    @EmbeddedId val id: ThemeFavoriteId = ThemeFavoriteId(),
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Embeddable
data class ThemeRatingId(
    @Column(name = "theme_id") val themeId: UUID = UUID(0, 0),
    @Column(name = "user_id") val userId: UUID = UUID(0, 0),
)

@Entity
@Table(name = "theme_ratings")
class ThemeRatingEntity(
    @EmbeddedId val id: ThemeRatingId = ThemeRatingId(),
    @Column(nullable = false) var stars: Int = 5,
    @Column(name = "review_text", nullable = false, columnDefinition = "TEXT") var reviewText: String = "",
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)

@Entity
@Table(name = "password_reset_tokens")
class PasswordResetTokenEntity(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(name = "user_id", nullable = false) val userId: UUID = UUID.randomUUID(),
    @Column(name = "token_sha256", nullable = false, unique = true, columnDefinition = "CHAR(64)") val tokenSha256: String = "",
    @Column(name = "expires_at", nullable = false) val expiresAt: Instant = Instant.now(),
    @Column(name = "used_at") var usedAt: Instant? = null,
    @Column(name = "created_at", nullable = false) val createdAt: Instant = Instant.now(),
)
