package org.lamina.android.core.rootruntime

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.BootAnimationModificationSpec
import org.lamina.android.core.model.RroOverlayModificationSpec
import org.lamina.android.core.model.SystemAnimationModificationSpec
import org.lamina.android.core.model.SystemFontModificationSpec
import org.lamina.android.core.model.SystemIconTargetScope
import org.lamina.android.core.runtime.PackageValidator
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.nio.file.StandardCopyOption
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class OverlayCompilationResult(
    val success: Boolean,
    val compiledApkFile: File? = null,
    val errors: List<String> = emptyList(),
)

@Serializable
data class OverlaySigningConfig(
    val keystorePath: String,
    val keystorePassword: String,
    val keyAlias: String,
    val keyPassword: String = keystorePassword,
)

interface OverlaySigningConfigProvider {
    fun getSigningConfig(): OverlaySigningConfig?
}

@Singleton
class FileOverlaySigningConfigProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : OverlaySigningConfigProvider {
    private val json = Json { ignoreUnknownKeys = true }

    override fun getSigningConfig(): OverlaySigningConfig? {
        val file = File(context.filesDir, "root_runtime/rro_signing_config.json")
        if (!file.isFile) return null
        return runCatching {
            val bytes = file.readBytes()
            val isEncrypted = bytes.size >= ENCRYPTED_CONFIG_MAGIC.size &&
                bytes.copyOfRange(0, ENCRYPTED_CONFIG_MAGIC.size).contentEquals(ENCRYPTED_CONFIG_MAGIC)
            val cfg = if (isEncrypted) {
                json.decodeFromString<OverlaySigningConfig>(decryptConfig(bytes).decodeToString())
            } else {
                // One-time migration for configs written by earlier Lamina builds.
                json.decodeFromString<OverlaySigningConfig>(bytes.decodeToString()).also { saveSigningConfig(it).getOrThrow() }
            }
            cfg.takeIf {
                it.keystorePath.isNotBlank() &&
                    File(it.keystorePath).isFile &&
                    it.keystorePassword.isNotEmpty() &&
                    it.keyAlias.isNotBlank()
            }
        }.getOrNull()
    }

    fun saveSigningConfig(config: OverlaySigningConfig): Result<Unit> = runCatching {
        require(config.keystorePath.isNotBlank() && File(config.keystorePath).isFile) {
            "Keystore file does not exist at ${config.keystorePath}."
        }
        require(config.keystorePassword.isNotEmpty() && config.keyAlias.isNotBlank()) {
            "Keystore password and key alias are required."
        }
        val file = File(context.filesDir, "root_runtime/rro_signing_config.json")
        file.parentFile?.mkdirs()
        val plaintext = json.encodeToString(OverlaySigningConfig.serializer(), config).encodeToByteArray()
        val encrypted = encryptConfig(plaintext)
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeBytes(encrypted)
        try {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun encryptConfig(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { out ->
                out.write(ENCRYPTED_CONFIG_MAGIC)
                out.writeByte(cipher.iv.size)
                out.write(cipher.iv)
                out.write(cipher.doFinal(plaintext))
            }
        }.toByteArray()
    }

    private fun decryptConfig(encrypted: ByteArray): ByteArray {
        DataInputStream(ByteArrayInputStream(encrypted)).use { input ->
            val magic = ByteArray(ENCRYPTED_CONFIG_MAGIC.size)
            input.readFully(magic)
            require(magic.contentEquals(ENCRYPTED_CONFIG_MAGIC)) { "Invalid encrypted configuration." }
            val ivSize = input.readUnsignedByte()
            require(ivSize == 12) { "Invalid encrypted configuration nonce." }
            val iv = ByteArray(ivSize).also(input::readFully)
            val payload = input.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            return cipher.doFinal(payload)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "lamina_rro_signing_config_v1"
        val ENCRYPTED_CONFIG_MAGIC = byteArrayOf(0x4C, 0x52, 0x52, 0x4F, 0x01)
    }
}

data class OverlayProcessResult(
    val exitCode: Int,
    val stdout: String = "",
    val stderr: String = "",
    val timedOut: Boolean = false,
)

interface OverlayCompilerProcessRunner {
    fun runTool(commandTokens: List<String>, timeoutMs: Long = 20_000L): OverlayProcessResult
}

@Singleton
class DefaultOverlayCompilerProcessRunner @Inject constructor() : OverlayCompilerProcessRunner {
    override fun runTool(commandTokens: List<String>, timeoutMs: Long): OverlayProcessResult {
        val process = runCatching {
            ProcessBuilder(commandTokens).redirectErrorStream(false).start()
        }.getOrElse { ex ->
            return OverlayProcessResult(-1, stderr = ex.message ?: "Failed to launch toolchain binary.")
        }
        // Keep both pipes flowing; waiting before consuming a pipe can deadlock when
        // AAPT2/apksigner emits more than the OS pipe buffer.
        val stdout = boundedDrain(process.inputStream)
        val stderr = boundedDrain(process.errorStream)
        val finished = runCatching { process.waitFor(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!finished) {
            process.destroyForcibly()
            runCatching { process.waitFor(1, TimeUnit.SECONDS) }
            return OverlayProcessResult(
                124,
                stderr = "Overlay toolchain timed out after ${timeoutMs}ms.",
                timedOut = true,
            )
        }
        return OverlayProcessResult(
            process.exitValue(),
            runCatching { stdout.get() }.getOrDefault("").trim(),
            runCatching { stderr.get() }.getOrDefault("").trim(),
        )
    }

    private fun boundedDrain(stream: java.io.InputStream): java.util.concurrent.Future<String> =
        java.util.concurrent.CompletableFuture.supplyAsync {
            stream.use { input ->
                val kept = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var count: Int
                var total = 0
                while (input.read(buffer).also { count = it } >= 0) {
                    if (total < 8192) kept.write(buffer, 0, minOf(count, 8192 - total))
                    total += count
                }
                kept.toString(Charsets.UTF_8.name())
            }
        }
}

interface OverlayCompilerBridge {
    fun compileAndSignOverlay(
        stagingDir: File,
        manifestXml: String,
        resourcesByRelativePath: Map<String, String>,
        drawableAssets: Map<String, ByteArray>,
    ): OverlayCompilationResult
}

@Singleton
class AndroidOverlayCompilerBridge @Inject constructor(
    private val overlayProbe: OverlayToolingProbe,
    private val signingConfigProvider: OverlaySigningConfigProvider,
    private val processRunner: OverlayCompilerProcessRunner,
) : OverlayCompilerBridge {
    override fun compileAndSignOverlay(
        stagingDir: File,
        manifestXml: String,
        resourcesByRelativePath: Map<String, String>,
        drawableAssets: Map<String, ByteArray>,
    ): OverlayCompilationResult {
        stagingDir.mkdirs()
        val manifestFile = File(stagingDir, "AndroidManifest.xml").apply { writeText(manifestXml) }
        val resDir = File(stagingDir, "res").apply { mkdirs() }
        for ((relPath, content) in resourcesByRelativePath) {
            val outFile = File(stagingDir, relPath)
            outFile.parentFile?.mkdirs()
            outFile.writeText(content)
        }
        for ((relPath, bytes) in drawableAssets) {
            val outFile = File(stagingDir, relPath)
            outFile.parentFile?.mkdirs()
            outFile.writeBytes(bytes)
        }

        val aapt2Path = overlayProbe.resolveAapt2Path()
            ?: return OverlayCompilationResult(
                success = false,
                errors = listOf(
                    "RRO compilation requires a verified on-device aapt2 + APK signer toolchain. " +
                        "Unsigned or uncompiled overlay staging is blocked for device safety.",
                ),
            )
        val frameworkRes = overlayProbe.resolveFrameworkResPath()
            ?: return OverlayCompilationResult(
                success = false,
                errors = listOf("Android framework-res.apk is unavailable for AAPT2 overlay linking."),
            )
        val signingConfig = signingConfigProvider.getSigningConfig()
            ?: return OverlayCompilationResult(
                success = false,
                errors = listOf("On-device AAPT2 invocation requires an explicitly configured signing keystore."),
            )
        val apkSignerPath = overlayProbe.resolveApkSignerPath()
            ?: return OverlayCompilationResult(
                success = false,
                errors = listOf("apksigner toolchain binary is unavailable for signing the compiled overlay APK."),
            )

        val compiledZip = File(stagingDir, "compiled_res.zip")
        val unsignedApk = File(stagingDir, "overlay-unsigned.apk")
        val signedApk = File(stagingDir, "overlay-signed.apk")

        val compileRes = processRunner.runTool(
            listOf(aapt2Path, "compile", "--dir", resDir.absolutePath, "-o", compiledZip.absolutePath),
        )
        if (compileRes.exitCode != 0 || !compiledZip.isFile) {
            return OverlayCompilationResult(
                success = false,
                errors = listOf("AAPT2 resource compilation failed: ${compileRes.stderr.ifBlank { "exit ${compileRes.exitCode}" }}"),
            )
        }

        val linkRes = processRunner.runTool(
            listOf(
                aapt2Path,
                "link",
                "-o",
                unsignedApk.absolutePath,
                "-I",
                frameworkRes,
                "--manifest",
                manifestFile.absolutePath,
                compiledZip.absolutePath,
            ),
        )
        if (linkRes.exitCode != 0 || !unsignedApk.isFile) {
            return OverlayCompilationResult(
                success = false,
                errors = listOf("AAPT2 overlay linking failed: ${linkRes.stderr.ifBlank { "exit ${linkRes.exitCode}" }}"),
            )
        }

        val signRes = processRunner.runTool(
            listOf(
                apkSignerPath,
                "sign",
                "--ks",
                signingConfig.keystorePath,
                "--ks-pass",
                "pass:${signingConfig.keystorePassword}",
                "--ks-key-alias",
                signingConfig.keyAlias,
                "--key-pass",
                "pass:${signingConfig.keyPassword}",
                "--out",
                signedApk.absolutePath,
                unsignedApk.absolutePath,
            ),
        )
        if (signRes.exitCode != 0 || !signedApk.isFile || signedApk.length() == 0L) {
            return OverlayCompilationResult(
                success = false,
                errors = listOf("APK signing failed (check keystore/alias): exit ${signRes.exitCode}"),
            )
        }

        return OverlayCompilationResult(
            success = true,
            compiledApkFile = signedApk,
        )
    }
}

interface TargetPackageMetadataProvider {
    fun getPackageVersionCode(packageName: String): String?
    fun isPackageInstalled(packageName: String): Boolean
}

@Singleton
class AndroidTargetPackageMetadataProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : TargetPackageMetadataProvider {
    override fun getPackageVersionCode(packageName: String): String? = runCatching {
        val info = context.packageManager.getPackageInfo(packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode.toString()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toString()
        }
    }.getOrNull()

    override fun isPackageInstalled(packageName: String): Boolean =
        getPackageVersionCode(packageName) != null
}

/**
 * Phase 4B — Engine A: System Font Validation & Systemless Module Staging.
 */
object SystemFontModificationEngine {

    private val ALLOWED_SYSTEM_FONT_TARGETS = setOf(
        "/system/fonts",
        "/system/product/fonts",
    )

    fun validateFontSpec(
        spec: SystemFontModificationSpec,
        assetBytesByPath: Map<String, ByteArray>,
    ): Pair<Boolean, List<String>> {
        val errors = mutableListOf<String>()
        if (spec.familyName.trim().length !in 2..48) {
            errors.add("Font family name must be 2–48 characters.")
        }
        if (spec.targetSystemMountPath !in ALLOWED_SYSTEM_FONT_TARGETS) {
            errors.add("Disallowed font mount target \"${spec.targetSystemMountPath}\".")
        }
        if (spec.fontFiles.isEmpty()) {
            errors.add("At least one validated .ttf or .otf font binary is required for system font customization.")
        }
        for (fontPath in spec.fontFiles) {
            val bytes = assetBytesByPath[fontPath]
            if (bytes == null) {
                errors.add("Missing font asset \"$fontPath\".")
            } else {
                val res = PackageValidator.validateFontAsset(fontPath, bytes)
                if (!res.valid || !res.renderableOnAndroidTypeface) {
                    errors.add(res.error ?: "Font \"$fontPath\" is not a valid Android SFNT (.ttf/.otf) binary.")
                }
            }
        }
        return errors.isEmpty() to errors
    }

    fun stageSystemlessFontModule(
        stagingDir: File,
        moduleId: String,
        name: String,
        version: String,
        spec: SystemFontModificationSpec,
        assetBytesByPath: Map<String, ByteArray>,
    ): File {
        require(MODULE_ID_REGEX.matches(moduleId)) { "Invalid systemless module ID." }
        val stagingRoot = stagingDir.canonicalFile
        require(stagingRoot.isDirectory || stagingRoot.mkdirs()) { "Could not create module staging directory." }
        require(!Files.isSymbolicLink(File(stagingDir, moduleId).toPath())) { "Module staging target must not be a symbolic link." }
        val modDir = File(stagingRoot, moduleId).canonicalFile
        require(modDir.parentFile == stagingRoot) { "Module staging target escaped its staging directory." }
        require(!modDir.exists()) { "Module staging target already exists; refusing to overwrite existing staged data." }
        require(modDir.mkdirs()) { "Could not create systemless module staging directory." }
        val moduleProp = buildString {
            appendLine("id=$moduleId")
            appendLine("name=$name")
            appendLine("version=$version")
            appendLine("versionCode=1")
            appendLine("author=Lamina Verified Root Engine")
            appendLine("description=Systemless font mount for ${spec.familyName} (declarative, zero author scripts)")
        }
        File(modDir, "module.prop").writeText(moduleProp)

        val relativeMount = spec.targetSystemMountPath.trimStart('/')
        val fontsDir = File(modDir, relativeMount).apply { mkdirs() }
        val primaryBytes = spec.fontFiles.firstOrNull()?.let { assetBytesByPath[it] }
        if (primaryBytes != null) {
            val robotoTargetNames = listOf(
                "Roboto-Regular.ttf",
                "RobotoStatic-Regular.ttf",
            )
            robotoTargetNames.forEach { targetName ->
                File(fontsDir, targetName).writeBytes(primaryBytes)
            }
        }
        return modDir
    }

    private val MODULE_ID_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9._-]{2,63}$")
}

/**
 * Phase 4B — Engine B, E & F: Runtime Resource Overlay (RRO) Builder & Validator.
 */
object RroOverlayEngine {
    private val PACKAGE_REGEX = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*){1,8}$")
    private val RESOURCE_NAME_REGEX = Regex("^[a-z][a-z0-9_]{1,63}$")
    private val HEX_COLOR_REGEX = Regex("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")
    private val DIMEN_REGEX = Regex("^\\d+(\\.\\d+)?(dp|sp|px|dip)$")

    private val BLOCKED_PROTECTED_PREFIXES = listOf(
        "keyguard_",
        "biometric_",
        "lockscreen_pin",
        "lockscreen_password",
        "lockscreen_pattern",
        "fingerprint_",
    )

    private val BLOCKED_TARGET_PACKAGES = setOf(
        "com.android.keyguard",
        "com.android.providers.settings",
        "android.ext.services",
    )

    fun validateOverlaySpec(
        spec: RroOverlayModificationSpec,
        targetPackageProvider: TargetPackageMetadataProvider,
        scopeCheck: SystemIconTargetScope? = null,
    ): Pair<Boolean, List<String>> {
        val errors = mutableListOf<String>()
        if (scopeCheck == SystemIconTargetScope.THIRD_PARTY_INTERNAL) {
            errors.add("Third-party application internal icon patching is permanently unsupported.")
        }
        if (!PACKAGE_REGEX.matches(spec.overlayPackageName)) {
            errors.add("Invalid overlay package name \"${spec.overlayPackageName}\".")
        }
        if (!PACKAGE_REGEX.matches(spec.targetPackage)) {
            errors.add("Invalid target package name \"${spec.targetPackage}\".")
        }
        if (spec.targetPackage in BLOCKED_TARGET_PACKAGES) {
            errors.add("Target package \"${spec.targetPackage}\" is protected by Lamina security boundaries.")
        }
        if (!targetPackageProvider.isPackageInstalled(spec.targetPackage)) {
            errors.add("Target package \"${spec.targetPackage}\" is not installed on this device.")
        }
        if (spec.isStatic) {
            errors.add("Static system overlays are disallowed; dynamic opt-in overlays only.")
        }
        if (spec.priority !in 1..99) {
            errors.add("Overlay priority (${spec.priority}) must be within 1..99.")
        }

        val allResourceNames = spec.colorResources.keys +
            spec.dimenResources.keys +
            spec.boolResources.keys +
            spec.integerResources.keys +
            spec.drawableAssetPaths.keys

        if (allResourceNames.isEmpty()) {
            errors.add("Overlay must declare at least one resource override.")
        }

        for (resName in allResourceNames) {
            if (!RESOURCE_NAME_REGEX.matches(resName)) {
                errors.add("Invalid Android resource identifier \"$resName\".")
            }
            if (BLOCKED_PROTECTED_PREFIXES.any { resName.startsWith(it, ignoreCase = true) }) {
                errors.add("Protected authentication/keyguard resource \"$resName\" cannot be modified.")
            }
        }

        for ((name, hex) in spec.colorResources) {
            if (!HEX_COLOR_REGEX.matches(hex)) {
                errors.add("Color resource \"$name\" has invalid hex value \"$hex\".")
            }
        }
        for ((name, dimen) in spec.dimenResources) {
            if (!DIMEN_REGEX.matches(dimen)) {
                errors.add("Dimension resource \"$name\" has invalid unit value \"$dimen\".")
            }
        }
        return errors.isEmpty() to errors
    }

    fun generateOverlayManifestXml(spec: RroOverlayModificationSpec): String {
        val targetNameAttr = spec.targetName?.takeIf { it.isNotBlank() }?.let {
            "\n        android:targetName=\"${escapeXml(it)}\""
        }.orEmpty()
        return """
            |<?xml version="1.0" encoding="utf-8"?>
            |<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            |    package="${escapeXml(spec.overlayPackageName)}">
            |    <application android:hasCode="false" />
            |    <overlay
            |        android:targetPackage="${escapeXml(spec.targetPackage)}"$targetNameAttr
            |        android:isStatic="false"
            |        android:priority="${spec.priority}" />
            |</manifest>
        """.trimMargin()
    }

    fun generateValuesXml(spec: RroOverlayModificationSpec): Map<String, String> {
        val out = linkedMapOf<String, String>()
        if (spec.colorResources.isNotEmpty()) {
            out["res/values/colors.xml"] = buildString {
                appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
                appendLine("<resources>")
                spec.colorResources.forEach { (k, v) ->
                    appendLine("""    <color name="${escapeXml(k)}">${escapeXml(v)}</color>""")
                }
                appendLine("</resources>")
            }
        }
        if (spec.dimenResources.isNotEmpty()) {
            out["res/values/dimens.xml"] = buildString {
                appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
                appendLine("<resources>")
                spec.dimenResources.forEach { (k, v) ->
                    appendLine("""    <dimen name="${escapeXml(k)}">${escapeXml(v)}</dimen>""")
                }
                appendLine("</resources>")
            }
        }
        if (spec.boolResources.isNotEmpty() || spec.integerResources.isNotEmpty()) {
            out["res/values/config.xml"] = buildString {
                appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
                appendLine("<resources>")
                spec.boolResources.forEach { (k, v) ->
                    appendLine("""    <bool name="${escapeXml(k)}">$v</bool>""")
                }
                spec.integerResources.forEach { (k, v) ->
                    appendLine("""    <integer name="${escapeXml(k)}">$v</integer>""")
                }
                appendLine("</resources>")
            }
        }
        return out
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

/**
 * Phase 4B — Engine C: Framework Animation Scale Customization.
 */
object SystemAnimationModificationEngine {
    val ALLOWED_GLOBAL_KEYS = listOf(
        "window_animation_scale",
        "transition_animation_scale",
        "animator_duration_scale",
    )

    fun validateAnimationSpec(spec: SystemAnimationModificationSpec): Pair<Boolean, List<String>> {
        val errors = mutableListOf<String>()
        if (spec.windowAnimationScale !in 0.0f..2.5f) {
            errors.add("window_animation_scale (${spec.windowAnimationScale}) must be within 0.0..2.5.")
        }
        if (spec.transitionAnimationScale !in 0.0f..2.5f) {
            errors.add("transition_animation_scale (${spec.transitionAnimationScale}) must be within 0.0..2.5.")
        }
        if (spec.animatorDurationScale !in 0.0f..2.5f) {
            errors.add("animator_duration_scale (${spec.animatorDurationScale}) must be within 0.0..2.5.")
        }
        return errors.isEmpty() to errors
    }

    fun buildApplyScaleSettingsRequests(spec: SystemAnimationModificationSpec): List<org.lamina.android.core.model.RootCommandRequest> = listOf(
        org.lamina.android.core.model.RootCommandRequest(
            operationTag = "set_window_animation_scale",
            executable = "settings",
            arguments = listOf("put", "global", "window_animation_scale", spec.windowAnimationScale.toString()),
        ),
        org.lamina.android.core.model.RootCommandRequest(
            operationTag = "set_transition_animation_scale",
            executable = "settings",
            arguments = listOf("put", "global", "transition_animation_scale", spec.transitionAnimationScale.toString()),
        ),
        org.lamina.android.core.model.RootCommandRequest(
            operationTag = "set_animator_duration_scale",
            executable = "settings",
            arguments = listOf("put", "global", "animator_duration_scale", spec.animatorDurationScale.toString()),
        ),
    )

    fun buildRestoreScaleSettingsRequests(previousValues: Map<String, String>): List<org.lamina.android.core.model.RootCommandRequest> =
        ALLOWED_GLOBAL_KEYS.map { key ->
            val value = previousValues[key]?.toFloatOrNull()?.coerceIn(0.0f, 2.5f)?.toString() ?: "1.0"
            org.lamina.android.core.model.RootCommandRequest(
                operationTag = "restore_$key",
                executable = "settings",
                arguments = listOf("put", "global", key, value),
            )
        }
}

/**
 * Phase 4B — Engine D: Boot Animation Package Builder & Validator.
 */
object BootAnimationEngine {

    private val ALLOWED_INSTALL_PATHS = setOf(
        "/system/product/media/bootanimation.zip",
        "/system/media/bootanimation.zip",
    )

    data class BootAnimationValidationResult(
        val valid: Boolean,
        val widthPx: Int = 0,
        val heightPx: Int = 0,
        val fps: Int = 0,
        val frameCount: Int = 0,
        val errors: List<String> = emptyList(),
    )

    fun validateBootAnimationArchive(
        archiveBytes: ByteArray,
        spec: BootAnimationModificationSpec,
    ): BootAnimationValidationResult {
        val errors = mutableListOf<String>()
        if (spec.targetInstallPath !in ALLOWED_INSTALL_PATHS) {
            errors.add("Target bootanimation path \"${spec.targetInstallPath}\" is outside allowlisted media paths.")
        }
        if (archiveBytes.isEmpty() || archiveBytes.size.toLong() > spec.maxArchiveBytes) {
            errors.add("Boot animation archive exceeds size bounds (max ${spec.maxArchiveBytes / (1024 * 1024)} MB).")
            return BootAnimationValidationResult(false, errors = errors)
        }

        var descText: String? = null
        val partFoldersDeclared = linkedSetOf<String>()
        val frameFilesByFolder = mutableMapOf<String, Int>()
        var totalFrames = 0

        runCatching {
            ZipInputStream(ByteArrayInputStream(archiveBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory) {
                        if (!PackageValidator.isSafeArchiveEntryPath(name)) {
                            errors.add("Unsafe ZIP entry path \"$name\" in bootanimation.zip.")
                        }
                        if (entry.method != ZipEntry.STORED) {
                            errors.add("Android bootanimation requires STORE (uncompressed) ZIP method for \"$name\".")
                        }
                        val entryBytes = zis.readBytes()
                        if (name == "desc.txt") {
                            descText = entryBytes.toString(Charsets.UTF_8)
                        } else if (name.contains('/')) {
                            val folder = name.substringBefore('/')
                            val lower = name.lowercase()
                            if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
                                val (imgOk, imgErr) = PackageValidator.validateWallpaperAsset(name, entryBytes)
                                if (!imgOk) {
                                    errors.add(imgErr ?: "Invalid boot animation frame \"$name\".")
                                }
                                frameFilesByFolder[folder] = (frameFilesByFolder[folder] ?: 0) + 1
                                totalFrames++
                            } else {
                                errors.add("Disallowed file \"$name\" in boot animation archive (PNG/JPG frames only).")
                            }
                        } else {
                            errors.add("Unexpected top-level entry \"$name\" in bootanimation.zip.")
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }.onFailure { ex ->
            errors.add("Unable to parse bootanimation.zip archive: ${ex.message}")
        }

        val rawDesc = descText
        var parsedWidth = 0
        var parsedHeight = 0
        var parsedFps = 0
        if (rawDesc.isNullOrBlank()) {
            errors.add("Missing required desc.txt in bootanimation.zip.")
        } else {
            val lines = rawDesc.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val headerTokens = lines.firstOrNull()?.split(Regex("\\s+")).orEmpty()
            if (headerTokens.size != 3) {
                errors.add("desc.txt header must have exact format: <width> <height> <fps>.")
            } else {
                parsedWidth = headerTokens[0].toIntOrNull() ?: 0
                parsedHeight = headerTokens[1].toIntOrNull() ?: 0
                parsedFps = headerTokens[2].toIntOrNull() ?: 0
                if (parsedWidth !in 320..4096 || parsedHeight !in 320..4096) {
                    errors.add("Boot animation resolution ${parsedWidth}x${parsedHeight} outside safe bounds (320..4096).")
                }
                if (parsedWidth != spec.expectedWidthPx || parsedHeight != spec.expectedHeightPx) {
                    errors.add("Boot animation resolution ${parsedWidth}x${parsedHeight} does not match declared ${spec.expectedWidthPx}x${spec.expectedHeightPx}.")
                }
                if (parsedFps !in 1..120) {
                    errors.add("Boot animation FPS ($parsedFps) must be between 1 and 120.")
                }
            }

            val partLines = lines.drop(1)
            if (partLines.isEmpty()) {
                errors.add("desc.txt must declare at least one animation part line.")
            }
            for (line in partLines) {
                val tokens = line.split(Regex("\\s+"))
                if (tokens.size < 4 || (tokens[0] != "p" && tokens[0] != "c")) {
                    errors.add("Malformed desc.txt part directive: \"$line\".")
                } else {
                    val count = tokens[1].toIntOrNull()
                    val pause = tokens[2].toIntOrNull()
                    val folder = tokens[3]
                    if (count == null || count < 0 || pause == null || pause < 0) {
                        errors.add("Invalid loop count or pause value in desc.txt: \"$line\".")
                    }
                    partFoldersDeclared.add(folder)
                }
            }

            for (folder in partFoldersDeclared) {
                if ((frameFilesByFolder[folder] ?: 0) == 0) {
                    errors.add("Declared boot animation part folder \"$folder\" contains zero valid image frames.")
                }
            }
        }

        if (totalFrames == 0) {
            errors.add("Boot animation archive contains zero image frames.")
        }

        return BootAnimationValidationResult(
            valid = errors.isEmpty(),
            widthPx = parsedWidth,
            heightPx = parsedHeight,
            fps = parsedFps,
            frameCount = totalFrames,
            errors = errors,
        )
    }

    /**
     * Builds a deterministic uncompressed (ZipEntry.STORED) bootanimation.zip package
     * compatible with Android's native `bootanimation` daemon.
     */
    fun buildStoredBootAnimationZip(
        widthPx: Int,
        heightPx: Int,
        fps: Int,
        parts: List<Pair<String, List<Pair<String, ByteArray>>>>,
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val desc = buildString {
                append("$widthPx $heightPx $fps\n")
                parts.forEachIndexed { idx, (partDirective, _) ->
                    append(partDirective)
                    if (idx < parts.lastIndex) append('\n')
                }
                append('\n')
            }.toByteArray(Charsets.UTF_8)
            putStoredEntry(zos, "desc.txt", desc)

            parts.forEach { (directive, frames) ->
                val folder = directive.split(Regex("\\s+")).getOrNull(3) ?: "part0"
                frames.forEach { (fileName, bytes) ->
                    putStoredEntry(zos, "$folder/$fileName", bytes)
                }
            }
        }
        return baos.toByteArray()
    }

    private fun putStoredEntry(zos: ZipOutputStream, entryName: String, data: ByteArray) {
        val crc = java.util.zip.CRC32().apply { update(data) }.value
        val entry = ZipEntry(entryName).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            this.crc = crc
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }
}
