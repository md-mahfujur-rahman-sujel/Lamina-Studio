package org.lamina.backend

import com.fasterxml.jackson.databind.ObjectMapper
import org.lamina.backend.model.CompatibilityReportEntity
import org.lamina.backend.model.CreatorProfileEntity
import org.lamina.backend.model.MarketplaceThemeEntity
import org.lamina.backend.model.ThemeVersionEntity
import org.lamina.backend.model.UserEntity
import org.lamina.backend.model.PublisherSigningKeyEntity
import org.lamina.backend.model.PasswordResetTokenEntity
import org.lamina.backend.repository.ModerationReportRepository
import org.lamina.backend.repository.ModerationAuditRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.repository.CompatibilityTestSubmissionRepository
import org.lamina.backend.repository.PasswordResetTokenRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lamina.backend.repository.CreatorProfileRepository
import org.lamina.backend.repository.CompatibilityReportRepository
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.ThemeVersionRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.service.ObjectStorageService
import org.lamina.backend.service.PackageMalwareScanner
import org.lamina.backend.service.MalwareScanResult
import org.lamina.backend.service.MalwareScanStatus
import org.lamina.backend.security.JwtTokenService
import org.lamina.backend.security.SharedRateLimitStore
import org.lamina.backend.security.RateLimitDecision
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@SpringBootTest(
    properties = [
        "spring.datasource.url=jdbc:h2:mem:lamina-auth;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "lamina.security.jwt-secret=integration-test-secret-with-at-least-32-bytes",
        "lamina.storage.root-dir=build/test-storage",
    ],
)
@AutoConfigureMockMvc
@Transactional
@Import(MarketplaceIntegrationTestConfiguration::class)
class CreatorAuthIntegrationTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    private val users: UserRepository,
    private val profiles: CreatorProfileRepository,
    private val themes: MarketplaceThemeRepository,
    private val versions: ThemeVersionRepository,
    private val compatibilityReports: CompatibilityReportRepository,
    private val storage: ObjectStorageService,
    private val passwordEncoder: PasswordEncoder,
    private val moderationReports: ModerationReportRepository,
    private val jwt: JwtTokenService,
    private val moderationAudit: ModerationAuditRepository,
    private val publisherKeys: PublisherSigningKeyRepository,
    private val compatibilitySubmissions: CompatibilityTestSubmissionRepository,
    private val passwordResetTokens: PasswordResetTokenRepository,
    private val testMalwareScanner: DeterministicTestMalwareScanner,
    private val testRateLimitStore: DeterministicTestRateLimitStore,
) {
    @Test
    fun `registration persists a hashed credential and profile and token supports account reads and updates`() {
        val body = registrationBody()
        val registerResult = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.token").isNotEmpty)
            .andExpect(jsonPath("$.user.email").value("creator@example.com"))
            .andExpect(jsonPath("$.user.handle").value("lamina_creator"))
            .andExpect(jsonPath("$.user.role").value("CREATOR"))
            .andReturn()

        val response = objectMapper.readTree(registerResult.response.contentAsString)
        val userId = java.util.UUID.fromString(response.path("user").path("id").asText())
        val token = response.path("token").asText()
        val storedUser = users.findById(userId).orElseThrow()
        assertTrue(storedUser.passwordHash.startsWith("$2"))
        assertTrue(passwordEncoder.matches("a-long-test-password", storedUser.passwordHash))
        assertFalse(storedUser.passwordHash.contains("a-long-test-password"))
        assertEquals("lamina_creator", profiles.findById(userId).orElseThrow().handle)

        mockMvc.perform(
            get("/api/v1/auth/me").header("Authorization", "Bearer $token"),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.user.id").value(userId.toString()))
            .andExpect(jsonPath("$.themes").isArray)
            .andExpect(jsonPath("$.keys").isArray)

        mockMvc.perform(
            patch("/api/v1/auth/me")
                .header("Authorization", "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"displayName":"Updated Creator","bio":"Theme creator","portfolioUrl":"https://example.com/portfolio"}"""),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.user.displayName").value("Updated Creator"))
            .andExpect(jsonPath("$.user.bio").value("Theme creator"))

        mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "CREATOR@example.com", "password" to "a-long-test-password"))),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.user.displayName").value("Updated Creator"))
    }

    @Test
    fun `registration rejects duplicate emails and handles without storing plaintext passwords`() {
        val first = registrationBody()
        mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(first)),
        ).andExpect(status().isCreated)

        val duplicateEmail = first.toMutableMap().apply { put("handle", "another_creator") }
        mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(duplicateEmail)),
        ).andExpect(status().isConflict)

        val duplicateHandle = first.toMutableMap().apply { put("email", "second@example.com") }
        mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(duplicateHandle)),
        ).andExpect(status().isConflict)

        assertEquals(1, users.count())
        assertEquals(1, profiles.count())
    }

    @Test
    fun `account endpoints reject invalid credentials and invalid bearer tokens`() {
        mockMvc.perform(
            get("/api/v1/auth/me").header("Authorization", "Bearer invalid-token"),
        ).andExpect(status().isUnauthorized)

        mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "nobody@example.com", "password" to "wrong-password"))),
        ).andExpect(status().isUnauthorized)

        mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registrationBody().toMutableMap().apply { put("password", "short") })),
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `password reset changes the password consumes its token and invalidates existing sessions`() {
        val oldToken = registerCreatorAndGetToken()
        val creator = users.findByEmailIgnoreCase("creator@example.com")!!
        val rawResetToken = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it + 1).toByte() })
        val resetHash = MessageDigest.getInstance("SHA-256")
            .digest(rawResetToken.toByteArray(StandardCharsets.US_ASCII))
            .joinToString("") { "%02x".format(it) }
        passwordResetTokens.save(
            PasswordResetTokenEntity(
                userId = creator.id,
                tokenSha256 = resetHash,
                expiresAt = java.time.Instant.now().plusSeconds(1_800),
            ),
        )

        mockMvc.perform(
            post("/api/v1/auth/password-reset/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("token" to rawResetToken, "newPassword" to "new-secure-password"))),
        ).andExpect(status().isOk)

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer $oldToken"))
            .andExpect(status().isUnauthorized)
        mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to creator.email, "password" to "new-secure-password"))),
        ).andExpect(status().isOk)
        mockMvc.perform(
            post("/api/v1/auth/password-reset/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("token" to rawResetToken, "newPassword" to "other-secure-password"))),
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `password reset request returns the same generic response for known and unknown addresses`() {
        registerCreatorAndGetToken()
        fun request(email: String): String = mockMvc.perform(
            post("/api/v1/auth/password-reset/request")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email))),
        ).andExpect(status().isAccepted)
            .andReturn().response.contentAsString

        assertEquals(request("creator@example.com"), request("missing@example.com"))
    }

    @Test
    fun `API rate limiter returns retry guidance and fails closed when shared store is unavailable`() {
        try {
            testRateLimitStore.unavailable = false
            testRateLimitStore.blockRequests = true
            mockMvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"email":"anyone@example.com","password":"long-test-password"}"""),
            ).andExpect(status().isTooManyRequests)
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Retry-After", "5"))

            testRateLimitStore.unavailable = true
            mockMvc.perform(
                get("/api/v1/themes"),
            ).andExpect(status().isServiceUnavailable)
        } finally {
            testRateLimitStore.blockRequests = false
            testRateLimitStore.unavailable = false
        }
    }

    @Test
    fun `catalog filters published themes and returns Studio compatible detail and verified archive bytes`() {
        val (theme, archiveBytes, objectKey) = createTheme()
        compatibilityReports.save(
            CompatibilityReportEntity(
                themeId = theme.id,
                manufacturer = "Google",
                deviceModel = "Pixel Test",
                androidVersion = "Android 15",
                oemFamily = "Google Pixel / AOSP",
                firmwareFingerprint = "google/test/test:15/test/build:user/release-keys",
                androidApi = 35,
                testResult = "PASSED",
                reporterHandle = "device_tester",
                isDeviceTested = true,
            ),
        )

        mockMvc.perform(
            get("/api/v1/themes").param("q", "integration").param("category", "ios-inspired").param("sort", "title"),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.themes.length()").value(1))
            .andExpect(jsonPath("$.themes[0].themeId").value(theme.id.toString()))
            .andExpect(jsonPath("$.themes[0].categorySlug").value("ios-inspired"))
            .andExpect(jsonPath("$.themes[0].deviceTestedReportCount").value(1))

        mockMvc.perform(get("/api/v1/themes/${theme.id}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.summary.packageId").value(theme.packageId))
            .andExpect(jsonPath("$.publisherKey").isEmpty)
            .andExpect(jsonPath("$.versions[0].archiveUrl").value("/api/v1/themes/${theme.id}/download?version=1.0.0"))
            .andExpect(jsonPath("$.deviceTestedReports[0].manufacturer").value("Google"))
            .andExpect(jsonPath("$.monetizationReadiness.paymentProcessingEnabled").value(false))

        val response = mockMvc.perform(get("/api/v1/themes/${theme.id}/download").param("version", "1.0.0"))
            .andExpect(status().isOk)
            .andReturn()
        assertEquals("application/zip", response.response.contentType)
        assertTrue(response.response.contentAsByteArray.contentEquals(archiveBytes))
        assertEquals(objectKey, versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id).single().storageObjectKey)
    }

    @Test
    fun `catalog blocks unreviewed root packages and refuses archive bytes with a mismatched digest`() {
        val (rootTheme) = createTheme(requiresRoot = true)
        mockMvc.perform(get("/api/v1/themes/${rootTheme.id}"))
            .andExpect(status().isNotFound)
        mockMvc.perform(get("/api/v1/themes/${rootTheme.id}/download"))
            .andExpect(status().isNotFound)

        val (visualTheme, _, objectKey) = createTheme()
        storage.putPackageBytes(objectKey, "corrupted replacement bytes".toByteArray())
        mockMvc.perform(get("/api/v1/themes/${visualTheme.id}/download"))
            .andExpect(status().isGone)
    }

    @Test
    fun `creator publishes a hash verified v2 theme which becomes browsable and downloadable`() {
        val auth = registerCreatorAndGetToken()
        val packageId = "org.lamina.theme.publish_test"
        val archive = buildStudioStylePackage(packageId, "Published Test", "1.0.0", rootRequired = false)
        val publishRequest = mapOf(
            "packageId" to packageId,
            "name" to "Published Test",
            "description" to "A package published through the Spring API",
            "categorySlug" to "glass",
            "version" to "1.0.0",
            "changelog" to "Initial version",
            "requiresRoot" to false,
            "monetizationTier" to "FREE",
            "declaredCompatibility" to mapOf(
                "minAndroidApi" to 26,
                "targetOemFamilies" to listOf("Google Pixel / AOSP"),
                "targetFormFactors" to listOf("phone"),
                "requiresRoot" to false,
                "note" to "Creator-declared package target",
            ),
            "archiveBase64" to Base64.getEncoder().encodeToString(archive),
        )

        val published = mockMvc.perform(
            post("/api/v1/themes/publish")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(publishRequest)),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.detail.summary.packageId").value(packageId))
            .andExpect(jsonPath("$.detail.summary.publisherSignaturePresent").value(false))
            .andExpect(jsonPath("$.detail.versions[0].version").value("1.0.0"))
            .andReturn()
        val themeId = objectMapper.readTree(published.response.contentAsString).path("detail").path("summary").path("themeId").asText()

        mockMvc.perform(get("/api/v1/themes").param("q", "publish_test"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.themes.length()").value(1))
            .andExpect(jsonPath("$.themes[0].packageId").value(packageId))

        val downloaded = mockMvc.perform(get("/api/v1/themes/$themeId/download").param("version", "1.0.0"))
            .andExpect(status().isOk)
            .andReturn()
        assertTrue(downloaded.response.contentAsByteArray.contentEquals(archive))

        mockMvc.perform(
            post("/api/v1/themes/publish")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(publishRequest)),
        ).andExpect(status().isConflict)
    }

    @Test
    fun `publisher rejects infected or unscanned archives and only stores clean scanner results`() {
        val auth = registerCreatorAndGetToken()
        val packageId = "org.lamina.theme.scan_gate_test"
        val archive = buildStudioStylePackage(packageId, "Scan Gate Test", "1.0.0", rootRequired = false)
        val request = mapOf(
            "packageId" to packageId,
            "name" to "Scan Gate Test",
            "description" to "Scanner fail-closed integration test",
            "categorySlug" to "glass",
            "version" to "1.0.0",
            "archiveBase64" to Base64.getEncoder().encodeToString(archive),
        )
        try {
            testMalwareScanner.result = MalwareScanResult(MalwareScanStatus.INFECTED, "Test detection")
            mockMvc.perform(
                post("/api/v1/themes/publish").header("Authorization", "Bearer $auth")
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isUnprocessableEntity)
            assertEquals(null, themes.findByPackageId(packageId))

            testMalwareScanner.result = MalwareScanResult(MalwareScanStatus.UNAVAILABLE, "Test daemon unavailable")
            mockMvc.perform(
                post("/api/v1/themes/publish").header("Authorization", "Bearer $auth")
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isServiceUnavailable)
            assertEquals(null, themes.findByPackageId(packageId))

            testMalwareScanner.result = MalwareScanResult(MalwareScanStatus.CLEAN, "Test clean result")
            val response = mockMvc.perform(
                post("/api/v1/themes/publish").header("Authorization", "Bearer $auth")
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isCreated).andReturn()
            val themeId = UUID.fromString(objectMapper.readTree(response.response.contentAsString).path("detail").path("summary").path("themeId").asText())
            val version = versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(themeId).single()
            assertEquals("CLEAN", version.malwareScanStatus)
            assertEquals("Test clean result", version.malwareScanSummary)
        } finally {
            testMalwareScanner.result = MalwareScanResult(MalwareScanStatus.CLEAN, "Deterministic integration-test scanner result.")
        }
    }

    @Test
    fun `publishes and downloads the shared real Studio Cupertino Frost v2 ZIP`() {
        val auth = registerCreatorAndGetToken()
        val archive = javaClass.getResourceAsStream("/studio_cupertino_frost_v2.zip")!!.use { it.readBytes() }
        val request = mapOf(
            "packageId" to "org.lamina.theme.cupertino-frost",
            "name" to "Cupertino Frost",
            "description" to "Studio generated Standard Theme Package v2",
            "categorySlug" to "ios-inspired",
            "version" to "1.0.0",
            "changelog" to "Integration fixture",
            "requiresRoot" to false,
            "archiveBase64" to Base64.getEncoder().encodeToString(archive),
        )
        val publishResult = mockMvc.perform(
            post("/api/v1/themes/publish")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.detail.summary.packageId").value("org.lamina.theme.cupertino-frost"))
            .andExpect(jsonPath("$.detail.summary.publisherSignaturePresent").value(false))
            .andReturn()
        val themeId = objectMapper.readTree(publishResult.response.contentAsString).path("detail").path("summary").path("themeId").asText()
        mockMvc.perform(get("/api/v1/themes").param("q", "Cupertino Frost"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.themes[0].name").value("Cupertino Frost"))
        val download = mockMvc.perform(get("/api/v1/themes/$themeId/download").param("version", "1.0.0"))
            .andExpect(status().isOk)
            .andReturn()
        assertTrue(download.response.contentAsByteArray.contentEquals(archive))
    }

    @Test
    fun `root-capable theme publish requires a registered publisher signature`() {
        val auth = registerCreatorAndGetToken()
        val packageId = "org.lamina.theme.root_publish_test"
        val archive = buildStudioStylePackage(packageId, "Root Test", "1.0.0", rootRequired = true)
        val request = mapOf(
            "packageId" to packageId,
            "name" to "Root Test",
            "description" to "Declarative root package",
            "categorySlug" to "minimal",
            "version" to "1.0.0",
            "requiresRoot" to true,
            "archiveBase64" to Base64.getEncoder().encodeToString(archive),
        )
        mockMvc.perform(
            post("/api/v1/themes/publish")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)),
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("Root-capable packages require a trusted publisher signature."))
        assertEquals(0, themes.count())
    }

    @Test
    fun `publisher keys are registered and root package signatures are verified before moderation`() {
        val auth = registerCreatorAndGetToken()
        val keyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val registered = mockMvc.perform(
            post("/api/v1/keys")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf(
                    "algorithm" to "SHA256withECDSA",
                    "publicKeySpkiBase64" to Base64.getEncoder().encodeToString(keyPair.public.encoded),
                ))),
        ).andExpect(status().isCreated).andReturn()
        val keyId = objectMapper.readTree(registered.response.contentAsString).path("keyId").asText()
        val packageId = "org.lamina.theme.root_signed_test"
        val archive = buildStudioStylePackage(packageId, "Signed Root Test", "1.0.0", rootRequired = true)
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(keyPair.private)
            update(archive)
            Base64.getEncoder().encodeToString(sign())
        }
        val request = mapOf(
            "packageId" to packageId,
            "name" to "Signed Root Test",
            "description" to "Signed declarative root package",
            "categorySlug" to "minimal",
            "version" to "1.0.0",
            "requiresRoot" to true,
            "archiveBase64" to Base64.getEncoder().encodeToString(archive),
            "publisherSignatureBase64" to signature,
            "signingKeyId" to keyId,
        )
        mockMvc.perform(
            post("/api/v1/themes/publish")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)),
        ).andExpect(status().isAccepted)
            .andExpect(jsonPath("$.detail.summary.moderationStatus").value("UNDER_REVIEW"))
        mockMvc.perform(get("/api/v1/themes").param("q", "root_signed_test"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.themes.length()").value(0))
    }

    @Test
    fun `theme abuse reports are authenticated persisted and duplicate open reports are rejected`() {
        val auth = registerCreatorAndGetToken()
        val (theme) = createTheme()
        val body = """{"reportType":"BROKEN_PACKAGE","details":"Archive fails to import on API 35"}"""
        mockMvc.perform(
            post("/api/v1/themes/${theme.id}/report")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body),
        ).andExpect(status().isAccepted)
            .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
            .andExpect(jsonPath("$.moderationStatus").value("PUBLISHED"))
        assertEquals(1, moderationReports.count())
        mockMvc.perform(
            post("/api/v1/themes/${theme.id}/report")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body),
        ).andExpect(status().isConflict)
        val admin = users.save(
            UserEntity(email = "report-moderator@example.com", passwordHash = passwordEncoder.encode("test-password"), displayName = "Report Moderator", role = "ADMIN"),
        )
        val adminToken = jwt.issueToken(admin.id, admin.email, admin.role)
        val reportId = moderationReports.findAll().single().id
        mockMvc.perform(
            patch("/api/v1/admin/reports/$reportId")
                .header("Authorization", "Bearer $adminToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"status":"RESOLVED","resolutionNote":"Verified package validation failure and notified creator."}"""),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("RESOLVED"))
        assertEquals(1, moderationAudit.count())
    }

    @Test
    fun `resolving a report with a listing action revokes the theme and creators cannot undo it`() {
        val reporterToken = registerCreatorAndGetToken()
        val (theme) = createTheme()
        mockMvc.perform(
            post("/api/v1/themes/${theme.id}/report")
                .header("Authorization", "Bearer $reporterToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"reportType":"SUSPICIOUS_CREATOR","details":"Package behaves differently from its listing"}"""),
        ).andExpect(status().isAccepted)
        val admin = users.save(
            UserEntity(email = "takedown-moderator@example.com", passwordHash = passwordEncoder.encode("test-password"), displayName = "Takedown Moderator", role = "ADMIN"),
        )
        val adminToken = jwt.issueToken(admin.id, admin.email, admin.role)
        val reportId = moderationReports.findAll().single().id

        mockMvc.perform(
            patch("/api/v1/admin/reports/$reportId")
                .header("Authorization", "Bearer $adminToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"status":"REJECTED","resolutionNote":"No action needed.","themeAction":"HOLD"}"""),
        ).andExpect(status().isBadRequest)
        assertEquals("PUBLISHED", themes.findById(theme.id).orElseThrow().moderationStatus)

        mockMvc.perform(
            patch("/api/v1/admin/reports/$reportId")
                .header("Authorization", "Bearer $adminToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"status":"RESOLVED","resolutionNote":"Confirmed unsafe payload.","themeAction":"REVOKE_SECURITY"}"""),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.themeModerationStatus").value("REVOKED_SECURITY"))
        assertEquals("REVOKED_SECURITY", themes.findById(theme.id).orElseThrow().moderationStatus)
        assertEquals(2, moderationAudit.count())

        val owner = users.findById(theme.creatorId).orElseThrow()
        val ownerToken = jwt.issueToken(owner.id, owner.email, owner.role)
        mockMvc.perform(
            delete("/api/v1/themes/${theme.id}").header("Authorization", "Bearer $ownerToken"),
        ).andExpect(status().isConflict)
        assertEquals("REVOKED_SECURITY", themes.findById(theme.id).orElseThrow().moderationStatus)
    }

    @Test
    fun `root package approval is admin-only and requires current trusted archive verification`() {
        val (rootTheme) = createTheme(requiresRoot = true)
        rootTheme.moderationStatus = "UNDER_REVIEW"
        themes.save(rootTheme)
        val creatorToken = registerCreatorAndGetToken()
        mockMvc.perform(
            patch("/api/v1/admin/themes/${rootTheme.id}/root-review")
                .header("Authorization", "Bearer $creatorToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"approve":true,"note":"Reviewed"}"""),
        ).andExpect(status().isForbidden)

        val admin = users.save(
            UserEntity(email = "moderator@example.com", passwordHash = passwordEncoder.encode("test-password"), displayName = "Moderator", role = "ADMIN"),
        )
        val adminToken = jwt.issueToken(admin.id, admin.email, admin.role)
        mockMvc.perform(
            patch("/api/v1/admin/themes/${rootTheme.id}/root-review")
                .header("Authorization", "Bearer $adminToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"approve":true,"note":"Reviewed"}"""),
        ).andExpect(status().isConflict)
        assertEquals("UNDER_REVIEW", themes.findById(rootTheme.id).orElseThrow().moderationStatus)
    }

    @Test
    fun `compatibility evidence stays unverified until admin review and is signature checked`() {
        val auth = registerCreatorAndGetToken()
        val reporter = users.findByEmailIgnoreCase("creator@example.com")!!
        val profile = profiles.findById(reporter.id).orElseThrow()
        val (theme) = createTheme()
        val keyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val keyId = "test-compatibility-key"
        publisherKeys.save(
            PublisherSigningKeyEntity(
                keyId = keyId,
                ownerUserId = reporter.id,
                publicKeySpkiBase64 = Base64.getEncoder().encodeToString(keyPair.public.encoded),
            ),
        )
        val fields = listOf(
            theme.id.toString(), "Google", "Pixel 9 Pro", "Android 15", "Google Pixel / AOSP",
            "google/caiman/caiman:15/AP3A.241105.008/12485168:user/release-keys", "35", "NONE", "PASSED",
            objectMapper.writeValueAsString(listOf("launcher", "wallpaper")), "Imported and launched the package successfully.",
        )
        val canonical = objectMapper.writeValueAsBytes(listOf("lamina-compatibility-report-v1") + fields)
        val evidenceSha = MessageDigest.getInstance("SHA-256").digest(canonical).joinToString("") { "%02x".format(it) }
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(keyPair.private)
            update(canonical)
            Base64.getEncoder().encodeToString(sign())
        }
        val body = mapOf(
            "manufacturer" to "Google",
            "model" to "Pixel 9 Pro",
            "androidVersion" to "Android 15",
            "oemFamily" to "Google Pixel / AOSP",
            "buildFingerprint" to "google/caiman/caiman:15/AP3A.241105.008/12485168:user/release-keys",
            "androidApi" to 35,
            "rootEnvironment" to "NONE",
            "outcome" to "PASSED",
            "testedFeatures" to listOf("launcher", "wallpaper"),
            "notes" to "Imported and launched the package successfully.",
            "evidenceSha256" to evidenceSha,
            "signingKeyId" to keyId,
            "signatureBase64" to signature,
        )
        val submission = mockMvc.perform(
            post("/api/v1/themes/${theme.id}/compatibility-reports")
                .header("Authorization", "Bearer $auth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)),
        ).andExpect(status().isAccepted)
            .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
            .andExpect(jsonPath("$.deviceTested").value(false))
            .andReturn()
        assertEquals(0, compatibilityReports.countByThemeIdAndIsDeviceTestedTrue(theme.id))
        val submissionId = objectMapper.readTree(submission.response.contentAsString).path("submissionId").asText()

        val admin = users.save(
            UserEntity(email = "compatibility-moderator@example.com", passwordHash = passwordEncoder.encode("test-password"), displayName = "Compatibility Moderator", role = "ADMIN"),
        )
        val adminToken = jwt.issueToken(admin.id, admin.email, admin.role)
        mockMvc.perform(get("/api/v1/admin/compatibility-review-queue").header("Authorization", "Bearer $adminToken"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.submissions.length()").value(1))
        mockMvc.perform(
            patch("/api/v1/admin/compatibility-submissions/$submissionId")
                .header("Authorization", "Bearer $adminToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"approve":true,"note":"Verified report and device test evidence."}"""),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("VERIFIED_DEVICE_TEST"))
            .andExpect(jsonPath("$.deviceTested").value(true))
        assertEquals(1, compatibilityReports.countByThemeIdAndIsDeviceTestedTrue(theme.id))
        mockMvc.perform(get("/api/v1/themes/${theme.id}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.deviceTestedReports[0].testerHandle").value(profile.handle))
        assertEquals(1, moderationAudit.count())
    }

    private fun createTheme(requiresRoot: Boolean = false): Triple<MarketplaceThemeEntity, ByteArray, String> {
        val suffix = UUID.randomUUID().toString().take(8)
        val user = users.saveAndFlush(
            UserEntity(
                email = "marketplace-$suffix@example.com",
                passwordHash = passwordEncoder.encode("irrelevant-test-password"),
                displayName = "Integration Creator",
            ),
        )
        profiles.save(CreatorProfileEntity(userId = user.id, handle = "creator_$suffix"))
        val theme = themes.save(
            MarketplaceThemeEntity(
                packageId = "org.lamina.theme.integration_$suffix",
                creatorId = user.id,
                name = "Integration Theme $suffix",
                description = "A theme for catalog integration testing",
                category = "iOS-inspired",
                requiresRoot = requiresRoot,
                rootReviewApproved = false,
            ),
        )
        val manifest = """{"schemaVersion":2,"packageType":"standard-theme","id":"${theme.packageId}","name":"${theme.name}","version":"1.0.0"}"""
        val bytes = ByteArrayOutputStream().use { buffer ->
            ZipOutputStream(buffer).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toByteArray())
                zip.closeEntry()
            }
            buffer.toByteArray()
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val key = "themes/${theme.id}/1.0.0.zip"
        storage.putPackageBytes(key, bytes)
        versions.save(
            ThemeVersionEntity(
                themeId = theme.id,
                version = "1.0.0",
                schemaVersion = 2,
                packageSha256 = sha,
                storageObjectKey = key,
                byteSize = bytes.size.toLong(),
                malwareScanStatus = "CLEAN",
                malwareScanSummary = "Test fixture marked clean by the injected deterministic test scanner.",
                declaredCompatibilityJson = """{"minAndroidApi":26,"targetOemFamilies":["Google Pixel / AOSP"],"targetFormFactors":["phone"],"requiresRoot":false,"note":"Creator-declared"}""",
            ),
        )
        return Triple(theme, bytes, key)
    }

    private fun registerCreatorAndGetToken(): String {
        val result = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registrationBody())),
        ).andExpect(status().isCreated).andReturn()
        return objectMapper.readTree(result.response.contentAsString).path("token").asText()
    }

    private fun buildStudioStylePackage(packageId: String, name: String, version: String, rootRequired: Boolean): ByteArray {
        val assetPath = "assets/wallpapers/home.svg"
        val asset = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\" fill=\"#007AFF\"/></svg>".toByteArray(StandardCharsets.UTF_8)
        val assetSha = MessageDigest.getInstance("SHA-256").digest(asset).joinToString("") { "%02x".format(it) }
        val manifest = objectMapper.createObjectNode().apply {
            put("schemaVersion", if (rootRequired) 3 else 2)
            put("format", "lamina-theme-package")
            put("packageType", "standard-theme")
            put("id", packageId)
            put("name", name)
            put("version", version)
            put("category", "Glass")
            putObject("requirements").put("rootRequired", rootRequired)
            putObject("components").putArray("wallpapers").add(assetPath)
            putObject("integrity").put("algorithm", "SHA-256").putObject("assets").put(assetPath, assetSha)
            putObject("compatibility").put("verificationTier", "declared").put("isHardwareScan", false)
        }.toString().toByteArray(StandardCharsets.UTF_8)
        return ByteArrayOutputStream().use { buffer ->
            ZipOutputStream(buffer).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(assetPath))
                zip.write(asset)
                zip.closeEntry()
            }
            buffer.toByteArray()
        }
    }

    private fun registrationBody(): Map<String, String> = mapOf(
        "email" to "creator@example.com",
        "password" to "a-long-test-password",
        "displayName" to "Lamina Creator",
        "handle" to "Lamina-Creator",
        "bio" to "",
        "portfolioUrl" to "",
    )
}

@TestConfiguration(proxyBeanMethods = false)
class MarketplaceIntegrationTestConfiguration {
    @Bean
    @Primary
    fun cleanPackageScanner() = DeterministicTestMalwareScanner()

    @Bean
    @Primary
    fun testRateLimitStore() = DeterministicTestRateLimitStore()
}

class DeterministicTestMalwareScanner : PackageMalwareScanner {
    @Volatile
    var result = MalwareScanResult(MalwareScanStatus.CLEAN, "Deterministic integration-test scanner result.")

    override fun scan(archiveBytes: ByteArray): MalwareScanResult = result
}

class DeterministicTestRateLimitStore : SharedRateLimitStore {
    @Volatile
    var blockRequests = false
    @Volatile
    var unavailable = false

    override fun consume(bucketKey: String, maximum: Int, windowMillis: Long) = when {
        unavailable -> RateLimitDecision(allowed = false, unavailable = true)
        blockRequests -> RateLimitDecision(allowed = false, limit = maximum, remaining = 0, retryAfterMillis = 5_000)
        else -> RateLimitDecision(allowed = true, limit = maximum, remaining = maximum - 1)
    }
}



