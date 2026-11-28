package org.lamina.backend.controller

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.lamina.backend.model.CreatorProfileEntity
import org.lamina.backend.model.MarketplaceCategory
import org.lamina.backend.model.MarketplaceThemeEntity
import org.lamina.backend.model.PublisherSigningKeyEntity
import org.lamina.backend.model.UserEntity
import org.lamina.backend.repository.CreatorProfileRepository
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.repository.ThemeFavoriteRepository
import org.lamina.backend.repository.ThemeVersionRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.security.JwtTokenService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.time.Instant
import java.util.UUID

data class CreatorRegistrationRequest(
    @field:Email @field:NotBlank val email: String,
    @field:Size(min = 8, max = 128) val password: String,
    @field:Size(min = 2, max = 120) val displayName: String,
    @field:Size(min = 3, max = 64) val handle: String,
    @field:Size(max = 280) val bio: String = "",
    @field:Size(max = 200) val portfolioUrl: String = "",
)

data class CreatorLoginRequest(
    @field:Email @field:NotBlank val email: String,
    @field:NotBlank val password: String,
)

data class CreatorProfilePatch(
    val displayName: String? = null,
    val bio: String? = null,
    val portfolioUrl: String? = null,
)

@RestController
@RequestMapping("/api/v1/auth")
class CreatorAuthController(
    private val users: UserRepository,
    private val profiles: CreatorProfileRepository,
    private val keys: PublisherSigningKeyRepository,
    private val themes: MarketplaceThemeRepository,
    private val versions: ThemeVersionRepository,
    private val favorites: ThemeFavoriteRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwt: JwtTokenService,
    private val objectMapper: ObjectMapper,
) {
    @PostMapping("/register")
    @Transactional
    fun register(@Valid @RequestBody request: CreatorRegistrationRequest): ResponseEntity<Any> {
        val email = request.email.trim().lowercase()
        val handle = normalizeHandle(request.handle)
        if (!HANDLE_REGEX.matches(handle)) {
            return error(HttpStatus.BAD_REQUEST, "Creator handle must contain 3–64 letters, numbers, or underscores.")
        }
        if (users.existsByEmailIgnoreCase(email)) {
            return error(HttpStatus.CONFLICT, "An account with this email exists.")
        }
        if (profiles.existsByHandleIgnoreCase(handle)) {
            return error(HttpStatus.CONFLICT, "This creator handle is already taken.")
        }
        val portfolio = validatePortfolioUrl(request.portfolioUrl)
            ?: if (request.portfolioUrl.isBlank()) "" else return error(HttpStatus.BAD_REQUEST, "Portfolio URL must use http or https.")

        val user = users.saveAndFlush(
            UserEntity(
                email = email,
                passwordHash = passwordEncoder.encode(request.password),
                displayName = request.displayName.trim(),
            ),
        )
        val profile = profiles.save(
            CreatorProfileEntity(
                userId = user.id,
                handle = handle,
                bio = request.bio.trim(),
                portfolioUrl = portfolio.ifBlank { null },
            ),
        )
        return ResponseEntity.status(HttpStatus.CREATED).body(
            mapOf(
                "token" to jwt.issueToken(user.id, user.email, user.role, user.authTokenVersion),
                "user" to userDto(user, profile),
            ),
        )
    }

    @PostMapping("/login")
    @Transactional(readOnly = true)
    fun login(@Valid @RequestBody request: CreatorLoginRequest): ResponseEntity<Any> {
        val user = users.findByEmailIgnoreCase(request.email.trim())
        if (user == null || !passwordEncoder.matches(request.password, user.passwordHash)) {
            return error(HttpStatus.UNAUTHORIZED, "Invalid email or password.")
        }
        val profile = profiles.findById(user.id).orElse(null)
            ?: return error(HttpStatus.UNAUTHORIZED, "Creator profile is unavailable.")
        return ResponseEntity.ok(
            mapOf(
                "token" to jwt.issueToken(user.id, user.email, user.role, user.authTokenVersion),
                "user" to userDto(user, profile),
            ),
        )
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    fun getMe(@RequestHeader("Authorization", required = false) authorization: String?): ResponseEntity<Any> {
        val user = authenticatedUser(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val profile = profiles.findById(user.id).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Creator profile not found.")
        return ResponseEntity.ok(
            mapOf(
                "user" to userDto(user, profile),
                "themes" to themes.findAllByCreatorIdOrderByUpdatedAtDesc(user.id).map { themeSummary(it, profile, user) },
                "keys" to keys.findAllByOwnerUserIdOrderByKeyVersionDesc(user.id).map(::keyDto),
            ),
        )
    }

    @PatchMapping("/me")
    @Transactional
    fun updateMe(
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody patch: CreatorProfilePatch,
    ): ResponseEntity<Any> {
        val user = authenticatedUser(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val profile = profiles.findById(user.id).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Creator profile not found.")
        patch.displayName?.trim()?.takeIf { it.length >= 2 }?.let { user.displayName = it.take(120) }
        patch.bio?.let { profile.bio = it.trim().take(280) }
        patch.portfolioUrl?.let {
            val validated = validatePortfolioUrl(it)
                ?: if (it.isBlank()) "" else return error(HttpStatus.BAD_REQUEST, "Portfolio URL must use http or https.")
            profile.portfolioUrl = validated.ifBlank { null }
        }
        users.save(user)
        profiles.save(profile)
        return ResponseEntity.ok(mapOf("user" to userDto(user, profile)))
    }

    private fun authenticatedUser(authorization: String?): UserEntity? =
        jwt.parseUserId(authorization)?.let { users.findById(it).orElse(null) }

    private fun userDto(user: UserEntity, profile: CreatorProfileEntity): Map<String, Any?> = mapOf(
        "id" to user.id.toString(),
        "email" to user.email,
        "role" to user.role,
        "displayName" to user.displayName,
        "handle" to profile.handle,
        "bio" to profile.bio,
        "portfolioUrl" to (profile.portfolioUrl ?: ""),
        "verifiedCreator" to profile.verifiedCreator,
        "suspiciousFlagged" to user.suspiciousFlagged,
        "totalDownloads" to profile.totalDownloads,
        "favoriteThemeIds" to favorites.findThemeIdsByUserId(user.id).map(UUID::toString),
    )

    private fun keyDto(key: PublisherSigningKeyEntity): Map<String, Any?> = mapOf(
        "keyId" to key.keyId,
        "ownerUserId" to key.ownerUserId.toString(),
        "algorithm" to key.algorithm,
        "publicKeySpkiBase64" to key.publicKeySpkiBase64,
        "keyVersion" to key.keyVersion,
        "revoked" to key.revoked,
        "revokedReason" to key.revocationReason,
        "createdAtIso" to key.createdAt.toString(),
        "rotatedFromKeyId" to key.rotatedFromKeyId,
    )

    private fun themeSummary(theme: MarketplaceThemeEntity, creator: CreatorProfileEntity, owner: UserEntity): Map<String, Any?> {
        val version = versions.findFirstByThemeIdOrderByPublishedAtDesc(theme.id)
        val compatibility = runCatching { objectMapper.readTree(version?.declaredCompatibilityJson ?: "{}") }.getOrNull()
        val categorySlug = MarketplaceCategory.entries.firstOrNull { it.label.equals(theme.category, true) }
            ?.name?.lowercase()?.replace('_', '-') ?: "ios-inspired"
        return mapOf(
            "themeId" to theme.id.toString(),
            "packageId" to theme.packageId,
            "name" to theme.name,
            "summary" to theme.description,
            "categorySlug" to categorySlug,
            "creatorHandle" to creator.handle,
            "creatorDisplayName" to owner.displayName,
            "latestVersion" to (version?.version ?: "0.0.0"),
            "downloadCount" to theme.downloadCount,
            "averageRating" to theme.ratingAvg,
            "ratingCount" to theme.ratingCount,
            "monetizationTier" to theme.monetizationTier,
            "priceCents" to theme.priceCents,
            "featuredPlacementTier" to theme.featuredPlacementTier,
            "featured" to theme.featured,
            "requiresRoot" to theme.requiresRoot,
            "rootReviewApproved" to theme.rootReviewApproved,
            "publisherSignaturePresent" to !version?.signatureBase64.isNullOrBlank(),
            "signingKeyRevoked" to (version?.signingKeyId?.let { keys.findById(it).orElse(null)?.revoked } ?: false),
            "accentHex" to "#007AFF",
            "declaredCompatibility" to mapOf(
                "minAndroidApi" to compatibility?.path("minAndroidApi")?.asInt(26),
                "targetOemFamilies" to compatibility?.path("targetOemFamilies")?.takeIf { it.isArray }?.map { it.asText() }.orEmpty(),
                "targetFormFactors" to compatibility?.path("targetFormFactors")?.takeIf { it.isArray }?.map { it.asText() }.orEmpty(),
                "requiresRoot" to theme.requiresRoot,
                "note" to (compatibility?.path("note")?.asText().orEmpty()),
            ),
            "deviceTestedReportCount" to 0,
            "moderationStatus" to theme.moderationStatus,
            "updatedAtIso" to theme.updatedAt.toString().ifBlank { Instant.EPOCH.toString() },
        )
    }

    private fun error(status: HttpStatus, message: String) =
        ResponseEntity.status(status).body(mapOf("error" to message) as Any)

    private fun validatePortfolioUrl(raw: String): String? {
        if (raw.isBlank()) return ""
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        return raw.trim().takeIf { uri.scheme.equals("https", true) || uri.scheme.equals("http", true) }
    }

    private fun normalizeHandle(raw: String): String = raw.trim().lowercase().replace(Regex("[^a-z0-9_]"), "_")

    companion object {
        private val HANDLE_REGEX = Regex("^[a-z0-9_]{3,64}$")
    }
}
