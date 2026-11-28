package org.lamina.backend.repository

import org.lamina.backend.model.CreatorProfileEntity
import org.lamina.backend.model.CompatibilityReportEntity
import org.lamina.backend.model.CompatibilityTestSubmissionEntity
import org.lamina.backend.model.MarketplaceThemeEntity
import org.lamina.backend.model.ModerationReportEntity
import org.lamina.backend.model.ModerationAuditEntity
import org.lamina.backend.model.PasswordResetTokenEntity
import org.lamina.backend.model.PublisherSigningKeyEntity
import org.lamina.backend.model.ThemeFavoriteEntity
import org.lamina.backend.model.ThemeFavoriteId
import org.lamina.backend.model.ThemeRatingEntity
import org.lamina.backend.model.ThemeRatingId
import org.lamina.backend.model.ThemeVersionEntity
import org.lamina.backend.model.UserEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.repository.query.Param
import jakarta.persistence.LockModeType
import java.util.UUID

interface UserRepository : JpaRepository<UserEntity, UUID> {
    fun findByEmailIgnoreCase(email: String): UserEntity?
    fun existsByEmailIgnoreCase(email: String): Boolean
}

interface CreatorProfileRepository : JpaRepository<CreatorProfileEntity, UUID> {
    fun findByHandleIgnoreCase(handle: String): CreatorProfileEntity?
    fun existsByHandleIgnoreCase(handle: String): Boolean
}

interface PublisherSigningKeyRepository : JpaRepository<PublisherSigningKeyEntity, String> {
    fun findAllByOwnerUserIdOrderByKeyVersionDesc(ownerUserId: UUID): List<PublisherSigningKeyEntity>
}

interface MarketplaceThemeRepository : JpaRepository<MarketplaceThemeEntity, UUID> {
    fun findByPackageId(packageId: String): MarketplaceThemeEntity?
    fun findAllByCreatorIdOrderByUpdatedAtDesc(creatorId: UUID): List<MarketplaceThemeEntity>
    fun findAllByModerationStatusOrderByUpdatedAtDesc(moderationStatus: String): List<MarketplaceThemeEntity>
}

interface ThemeVersionRepository : JpaRepository<ThemeVersionEntity, UUID> {
    fun existsByThemeIdAndVersion(themeId: UUID, version: String): Boolean
    fun findFirstByThemeIdOrderByPublishedAtDesc(themeId: UUID): ThemeVersionEntity?
    fun findAllByMalwareScanStatusNotOrderByPublishedAtAsc(malwareScanStatus: String): List<ThemeVersionEntity>
    fun findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(themeId: UUID): List<ThemeVersionEntity>
    fun findByThemeIdAndVersionAndRevokedFalse(themeId: UUID, version: String): ThemeVersionEntity?
}

interface CompatibilityReportRepository : JpaRepository<CompatibilityReportEntity, UUID> {
    fun findAllByThemeIdOrderByCreatedAtDesc(themeId: UUID): List<CompatibilityReportEntity>
    fun countByThemeIdAndIsDeviceTestedTrue(themeId: UUID): Long
}

interface CompatibilityTestSubmissionRepository : JpaRepository<CompatibilityTestSubmissionEntity, UUID> {
    fun findAllByStatusOrderByCreatedAtDesc(status: String): List<CompatibilityTestSubmissionEntity>
}

interface ModerationReportRepository : JpaRepository<ModerationReportEntity, UUID> {
    fun existsByThemeIdAndReporterUserIdAndStatus(themeId: UUID, reporterUserId: UUID, status: String): Boolean
    fun findAllByStatusOrderByCreatedAtDesc(status: String): List<ModerationReportEntity>
}

interface ModerationAuditRepository : JpaRepository<ModerationAuditEntity, UUID>

interface ThemeFavoriteRepository : JpaRepository<ThemeFavoriteEntity, ThemeFavoriteId> {
    @Query("select favorite.id.themeId from ThemeFavoriteEntity favorite where favorite.id.userId = :userId")
    fun findThemeIdsByUserId(@Param("userId") userId: UUID): List<UUID>
}

interface ThemeRatingRepository : JpaRepository<ThemeRatingEntity, ThemeRatingId> {
    fun findAllByIdThemeId(themeId: UUID): List<ThemeRatingEntity>
}

interface PasswordResetTokenRepository : JpaRepository<PasswordResetTokenEntity, UUID> {
    fun findByTokenSha256(tokenSha256: String): PasswordResetTokenEntity?
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from PasswordResetTokenEntity token where token.tokenSha256 = :tokenSha256")
    fun findByTokenSha256ForUpdate(@Param("tokenSha256") tokenSha256: String): PasswordResetTokenEntity?
    fun deleteAllByUserId(userId: UUID)
}
