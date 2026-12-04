package org.lamina.backend.controller

import org.lamina.backend.model.MarketplaceCategory
import org.lamina.backend.model.ModerationStatus
import org.lamina.backend.model.ThemeFavoriteEntity
import org.lamina.backend.model.ThemeFavoriteId
import org.lamina.backend.model.ThemeRatingEntity
import org.lamina.backend.model.ThemeRatingId
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.ThemeFavoriteRepository
import org.lamina.backend.repository.ThemeRatingRepository
import org.lamina.backend.security.JwtTokenService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class ThemeRatingRequest(val rating: Int)
data class MarketplaceListingPatch(val name: String? = null, val description: String? = null, val categorySlug: String? = null)

@RestController
@RequestMapping("/api/v1/themes/{themeId}")
class MarketplaceCreatorActionsController(
    private val jwt: JwtTokenService,
    private val themes: MarketplaceThemeRepository,
    private val favorites: ThemeFavoriteRepository,
    private val ratings: ThemeRatingRepository,
) {
    @PostMapping("/favorite")
    @Transactional
    fun toggleFavorite(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
    ): ResponseEntity<Any> {
        val userId = jwt.parseUserId(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        if (!isPublicTheme(themeId)) return error(HttpStatus.NOT_FOUND, "Theme not found.")
        val key = ThemeFavoriteId(themeId = themeId, userId = userId)
        if (favorites.existsById(key)) favorites.deleteById(key) else favorites.save(ThemeFavoriteEntity(id = key))
        return ResponseEntity.ok(mapOf("favoriteThemeIds" to favorites.findThemeIdsByUserId(userId).map(UUID::toString)))
    }

    @PostMapping("/rate")
    @Transactional
    fun rateTheme(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody request: ThemeRatingRequest,
    ): ResponseEntity<Any> {
        val userId = jwt.parseUserId(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val theme = themes.findById(themeId).orElse(null)
            ?.takeIf { it.moderationStatus == ModerationStatus.PUBLISHED.name && (!it.requiresRoot || it.rootReviewApproved) }
            ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        if (request.rating !in 1..5) return error(HttpStatus.BAD_REQUEST, "Rating must be between 1 and 5.")
        ratings.save(ThemeRatingEntity(id = ThemeRatingId(themeId, userId), stars = request.rating))
        val allRatings = ratings.findAllByIdThemeId(themeId)
        theme.ratingCount = allRatings.size
        theme.ratingAvg = allRatings.map { it.stars }.average()
        themes.save(theme)
        return ResponseEntity.ok(mapOf("averageRating" to theme.ratingAvg, "ratingCount" to theme.ratingCount))
    }

    @PatchMapping
    @Transactional
    fun updateListing(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
        @RequestBody patch: MarketplaceListingPatch,
    ): ResponseEntity<Any> {
        val userId = jwt.parseUserId(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val theme = themes.findById(themeId).orElse(null) ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        if (theme.creatorId != userId) return error(HttpStatus.FORBIDDEN, "Only the listing creator can change it.")
        patch.name?.trim()?.let { if (it.length !in 2..120) return error(HttpStatus.BAD_REQUEST, "Theme name must be between 2 and 120 characters.") else theme.name = it }
        patch.description?.trim()?.let { if (it.length > 4_000) return error(HttpStatus.BAD_REQUEST, "Theme description is too long.") else theme.description = it }
        patch.categorySlug?.let { raw ->
            val normalized = raw.replace('-', '_')
            val category = MarketplaceCategory.entries.firstOrNull { it.name.equals(normalized, true) || it.label.equals(raw, true) }
                ?: return error(HttpStatus.BAD_REQUEST, "Unsupported marketplace category.")
            theme.category = category.label
        }
        theme.updatedAt = java.time.Instant.now()
        themes.save(theme)
        return ResponseEntity.ok(mapOf("themeId" to theme.id.toString(), "name" to theme.name, "description" to theme.description, "category" to theme.category))
    }

    @DeleteMapping
    @Transactional
    fun withdrawListing(
        @PathVariable themeId: UUID,
        @RequestHeader("Authorization", required = false) authorization: String?,
    ): ResponseEntity<Any> {
        val userId = jwt.parseUserId(authorization) ?: return error(HttpStatus.UNAUTHORIZED, "Authentication required.")
        val theme = themes.findById(themeId).orElse(null) ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        if (theme.creatorId != userId) return error(HttpStatus.FORBIDDEN, "Only the listing creator can withdraw it.")
        if (theme.moderationStatus == ModerationStatus.REVOKED_SECURITY.name) {
            return error(HttpStatus.CONFLICT, "This listing was revoked for security reasons and cannot be withdrawn.")
        }
        theme.moderationStatus = ModerationStatus.WITHDRAWN.name
        theme.updatedAt = java.time.Instant.now()
        themes.save(theme)
        return ResponseEntity.ok(mapOf("themeId" to theme.id.toString(), "moderationStatus" to theme.moderationStatus))
    }

    private fun isPublicTheme(themeId: UUID): Boolean = themes.findById(themeId).orElse(null)
        ?.let { it.moderationStatus == ModerationStatus.PUBLISHED.name && (!it.requiresRoot || it.rootReviewApproved) } == true

    private fun error(status: HttpStatus, message: String): ResponseEntity<Any> =
        ResponseEntity.status(status).body(mapOf("error" to message))
}
