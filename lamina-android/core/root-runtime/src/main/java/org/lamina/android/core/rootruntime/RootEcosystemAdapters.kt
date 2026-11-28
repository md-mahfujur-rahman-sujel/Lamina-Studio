package org.lamina.android.core.rootruntime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lamina.android.core.model.RootAdapterCompatibilityReport
import org.lamina.android.core.model.RootAuthorizationState
import org.lamina.android.core.model.RootCommandRequest
import org.lamina.android.core.model.RootCommandResult
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SeLinuxMode
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class RootAdapterProbeResult(
    val environment: RootEnvironmentType,
    val detected: Boolean,
    val binaryPath: String?,
    val moduleDirExists: Boolean,
    val versionHint: String? = null,
)

data class RootAuthorizationResult(
    val environment: RootEnvironmentType,
    val state: RootAuthorizationState,
    val uidOutput: String = "",
    val message: String,
)

/**
 * Abstracts process/filesystem execution so Phase 4A/4B unit tests run deterministically
 * against mock transports without ever invoking `su` or mutating the host system.
 */
interface RootShellTransport {
    fun fileExists(path: String): Boolean
    fun isDirectory(path: String): Boolean
    fun readSmallTextFile(path: String): String?
    suspend fun executeCommand(
        suBinary: String?,
        commandTokens: List<String>,
        timeoutMs: Long,
    ): RootCommandResult
}

/**
 * Safety policy enforced on every root command before it ever reaches a process transport.
 * Blocks SELinux tampering, Verified Boot tampering, keyguard/biometric tampering,
 * persistence hiding, and unallowlisted shell invocations.
 */
object RootCommandSafetyGuard {
    private val ALLOWLISTED_EXECUTABLES = setOf(
        "id",
        "magisk",
        "ksud",
        "apd",
        "getenforce",
        "cmd",
        "settings",
        "mkdir",
        "cp",
        "rm",
        "chmod",
        "touch",
        "sha256sum",
        "ls",
        "stat",
    )

    private val FORBIDDEN_TOKENS = listOf(
        "setenforce",
        "avbctl",
        "vbmeta",
        "dm-verity",
        "locksettings",
        "gatekeeper",
        "keystore",
        "keystore2",
        "biometric",
        "fingerprint",
        "magiskhide",
        "denylist",
        "shamiko",
        "zygisk",
        "/dev/block",
        "dd ",
        "fastboot",
        "curl ",
        "wget ",
        "nc ",
        "chmod 777",
    )

    private val SHELL_METACHAR_REGEX = Regex("[;|&`\$><\\n\\r]")

    fun validateRequest(request: RootCommandRequest): Pair<Boolean, String?> {
        val exe = request.executable.trim()
        if (exe.isEmpty() || exe !in ALLOWLISTED_EXECUTABLES) {
            return false to "Blocked unallowlisted root executable \"$exe\"."
        }
        if (request.timeoutMs !in 500L..60_000L) {
            return false to "Root command timeout (${request.timeoutMs}ms) must be within 500..60000ms."
        }
        val joined = (listOf(exe) + request.arguments).joinToString(" ")
        if (request.arguments.any { SHELL_METACHAR_REGEX.containsMatchIn(it) }) {
            return false to "Blocked command containing shell chaining or redirection metacharacters."
        }
        val lower = joined.lowercase()
        val forbidden = FORBIDDEN_TOKENS.firstOrNull { lower.contains(it) }
        if (forbidden != null) {
            return false to "Blocked security-restricted root token \"$forbidden\"."
        }
        return true to null
    }

    fun escapeSingleQuotedPosix(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"
}

@Singleton
class AndroidRootShellTransport @Inject constructor() : RootShellTransport {

    override fun fileExists(path: String): Boolean = runCatching { File(path).exists() }.getOrDefault(false)

    override fun isDirectory(path: String): Boolean = runCatching { File(path).isDirectory }.getOrDefault(false)

    override fun readSmallTextFile(path: String): String? = runCatching {
        val f = File(path)
        if (f.exists() && f.canRead() && f.length() <= 4096L) f.readText().trim() else null
    }.getOrNull()

    override suspend fun executeCommand(
        suBinary: String?,
        commandTokens: List<String>,
        timeoutMs: Long,
    ): RootCommandResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (commandTokens.isEmpty()) {
            return@withContext RootCommandResult(
                operationTag = "empty",
                exitCode = -1,
                stderr = "Empty command token list.",
            )
        }
        val tag = commandTokens.first()
        val safeCommand = commandTokens.joinToString(" ") { RootCommandSafetyGuard.escapeSingleQuotedPosix(it) }
        val processArgs = if (suBinary != null) {
            listOf(suBinary, "-c", safeCommand)
        } else {
            commandTokens
        }

        val process = runCatching {
            ProcessBuilder(processArgs)
                .redirectErrorStream(false)
                .start()
        }.getOrElse { ex ->
            return@withContext RootCommandResult(
                operationTag = tag,
                exitCode = -1,
                stderr = ex.message ?: "Failed to start root process.",
                durationMs = System.currentTimeMillis() - start,
            )
        }

        val finished = runCatching {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)

        if (!finished) {
            process.destroyForcibly()
            return@withContext RootCommandResult(
                operationTag = tag,
                exitCode = 124,
                stderr = "Root operation timed out after ${timeoutMs}ms.",
                timedOut = true,
                durationMs = System.currentTimeMillis() - start,
            )
        }

        val stdout = runCatching { process.inputStream.bufferedReader().use { it.readText().take(16_384) } }.getOrDefault("")
        val stderr = runCatching { process.errorStream.bufferedReader().use { it.readText().take(8_192) } }.getOrDefault("")
        RootCommandResult(
            operationTag = tag,
            exitCode = process.exitValue(),
            stdout = stdout.trim(),
            stderr = stderr.trim(),
            timedOut = false,
            durationMs = System.currentTimeMillis() - start,
        )
    }
}

interface RootEcosystemAdapter {
    val environment: RootEnvironmentType
    val adapterName: String
    val moduleRootDir: String

    fun detectReadOnly(): RootAdapterProbeResult
    suspend fun inspectCompatibility(): RootAdapterCompatibilityReport
    suspend fun requestAuthorization(): RootAuthorizationResult
    suspend fun execute(request: RootCommandRequest): RootCommandResult
    fun buildModuleControlPlan(moduleId: String, enable: Boolean): List<RootCommandRequest>
}

abstract class BaseSystemlessRootAdapter(
    protected val transport: RootShellTransport,
) : RootEcosystemAdapter {

    protected abstract val markerPaths: List<String>
    protected abstract val suCandidatePaths: List<String>

    override fun detectReadOnly(): RootAdapterProbeResult {
        val markerHit = markerPaths.any { transport.fileExists(it) }
        val bin = suCandidatePaths.firstOrNull { transport.fileExists(it) }
        val modDir = transport.isDirectory(moduleRootDir)
        return RootAdapterProbeResult(
            environment = environment,
            detected = markerHit || bin != null,
            binaryPath = bin,
            moduleDirExists = modDir,
        )
    }

    override suspend fun requestAuthorization(): RootAuthorizationResult {
        val probe = detectReadOnly()
        val suBin = probe.binaryPath ?: findFallbackSuBinary()
        if (suBin == null) {
            return RootAuthorizationResult(
                environment = environment,
                state = if (probe.detected) RootAuthorizationState.MANAGER_REMOVED else RootAuthorizationState.BINARY_UNAVAILABLE,
                message = "No executable su interface found for $adapterName.",
            )
        }
        val res = transport.executeCommand(suBin, listOf("id"), timeoutMs = 8_000L)
        return when {
            res.timedOut -> RootAuthorizationResult(
                environment = environment,
                state = RootAuthorizationState.DENIED,
                message = "Root authorization prompt timed out.",
            )
            res.exitCode == 0 && res.stdout.contains("uid=0") -> RootAuthorizationResult(
                environment = environment,
                state = RootAuthorizationState.GRANTED,
                uidOutput = res.stdout,
                message = "Explicit root authorization granted via $adapterName (${res.stdout}).",
            )
            else -> RootAuthorizationResult(
                environment = environment,
                state = RootAuthorizationState.DENIED,
                uidOutput = res.stdout,
                message = res.stderr.ifBlank { "User or root manager denied root permission." },
            )
        }
    }

    override suspend fun execute(request: RootCommandRequest): RootCommandResult {
        val (safe, reason) = RootCommandSafetyGuard.validateRequest(request)
        if (!safe) {
            return RootCommandResult(
                operationTag = request.operationTag,
                exitCode = 403,
                stderr = reason ?: "Blocked by RootCommandSafetyGuard.",
                executedDryRun = request.dryRun,
            )
        }
        if (request.dryRun) {
            return RootCommandResult(
                operationTag = request.operationTag,
                exitCode = 0,
                stdout = "[DRY-RUN] ${request.executable} ${request.arguments.joinToString(" ")}".trim(),
                executedDryRun = true,
            )
        }
        val suBin = detectReadOnly().binaryPath ?: findFallbackSuBinary()
            ?: return RootCommandResult(
                operationTag = request.operationTag,
                exitCode = 127,
                stderr = "Root binary unavailable for $adapterName.",
            )
        val tokens = listOf(request.executable) + request.arguments
        return transport.executeCommand(suBin, tokens, request.timeoutMs)
    }

    override fun buildModuleControlPlan(moduleId: String, enable: Boolean): List<RootCommandRequest> {
        val disableFlag = "$moduleRootDir/$moduleId/disable"
        return if (enable) {
            listOf(
                RootCommandRequest(
                    operationTag = "enable_module",
                    executable = "rm",
                    arguments = listOf("-f", disableFlag),
                ),
            )
        } else {
            listOf(
                RootCommandRequest(
                    operationTag = "disable_module",
                    executable = "touch",
                    arguments = listOf(disableFlag),
                ),
            )
        }
    }

    protected fun findFallbackSuBinary(): String? =
        listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/vendor/bin/su", "/debug_ramdisk/su")
            .firstOrNull { transport.fileExists(it) }
}

@Singleton
class MagiskRootAdapter @Inject constructor(
    transport: RootShellTransport,
) : BaseSystemlessRootAdapter(transport) {

    override val environment = RootEnvironmentType.MAGISK
    override val adapterName = "Magisk Adapter"
    override val moduleRootDir = "/data/adb/modules"

    override val markerPaths = listOf(
        "/data/adb/magisk",
        "/data/adb/magisk.db",
        "/sbin/magisk",
        "/debug_ramdisk/magisk",
    )

    override val suCandidatePaths = listOf(
        "/sbin/su",
        "/debug_ramdisk/su",
        "/system/bin/su",
        "/system/xbin/su",
    )

    override suspend fun inspectCompatibility(): RootAdapterCompatibilityReport {
        val probe = detectReadOnly()
        return RootAdapterCompatibilityReport(
            environment = environment,
            adapterName = adapterName,
            detected = probe.detected,
            versionLabel = if (probe.detected) "Magisk Systemless Interface" else null,
            moduleBasePath = moduleRootDir,
            supportsSystemlessModules = probe.detected && (probe.moduleDirExists || transport.isDirectory("/data/adb")),
            supportsOverlayInjection = probe.detected,
            supportsSeLinuxReporting = true,
            authorizationMechanism = "Magisk Manager per-UID su policy database (interactive prompt)",
            compatibilitySummary = if (probe.detected) {
                "Magisk markers present; supports /data/adb/modules/<id> systemless bind-mounts with disable/remove flags."
            } else {
                "Magisk markers not detected on this device."
            },
        )
    }
}

@Singleton
class KernelSuRootAdapter @Inject constructor(
    transport: RootShellTransport,
) : BaseSystemlessRootAdapter(transport) {

    override val environment = RootEnvironmentType.KERNEL_SU
    override val adapterName = "KernelSU Adapter"
    override val moduleRootDir = "/data/adb/modules"

    override val markerPaths = listOf(
        "/data/adb/ksu",
        "/data/adb/ksud",
        "/data/adb/ksu/modules.img",
    )

    override val suCandidatePaths = listOf(
        "/data/adb/ksu/bin/su",
        "/system/bin/su",
        "/vendor/bin/su",
    )

    override suspend fun inspectCompatibility(): RootAdapterCompatibilityReport {
        val probe = detectReadOnly()
        return RootAdapterCompatibilityReport(
            environment = environment,
            adapterName = adapterName,
            detected = probe.detected,
            versionLabel = if (probe.detected) "KernelSU ksud / Kernel Allowlist" else null,
            moduleBasePath = moduleRootDir,
            supportsSystemlessModules = probe.detected && (probe.moduleDirExists || transport.isDirectory("/data/adb/ksu")),
            supportsOverlayInjection = probe.detected,
            supportsSeLinuxReporting = true,
            authorizationMechanism = "KernelSU Manager kernel-space UID allowlist (no silent su escalation)",
            compatibilitySummary = if (probe.detected) {
                "KernelSU detected; modules mount via ksud/overlayfs or metamodule under /data/adb/modules."
            } else {
                "KernelSU markers not detected on this device."
            },
        )
    }
}

@Singleton
class APatchRootAdapter @Inject constructor(
    transport: RootShellTransport,
) : BaseSystemlessRootAdapter(transport) {

    override val environment = RootEnvironmentType.APATCH
    override val adapterName = "APatch Adapter"
    override val moduleRootDir = "/data/adb/modules"

    override val markerPaths = listOf(
        "/data/adb/ap",
        "/data/adb/apd",
        "/data/adb/ap/package_config",
    )

    override val suCandidatePaths = listOf(
        "/data/adb/ap/bin/su",
        "/system/bin/su",
        "/vendor/bin/su",
    )

    override suspend fun inspectCompatibility(): RootAdapterCompatibilityReport {
        val probe = detectReadOnly()
        return RootAdapterCompatibilityReport(
            environment = environment,
            adapterName = adapterName,
            detected = probe.detected,
            versionLabel = if (probe.detected) "APatch apd / KernelPatch Interface" else null,
            moduleBasePath = moduleRootDir,
            supportsSystemlessModules = probe.detected && (probe.moduleDirExists || transport.isDirectory("/data/adb/ap")),
            supportsOverlayInjection = probe.detected,
            supportsSeLinuxReporting = true,
            authorizationMechanism = "APatch Manager explicit app allowlist (SuperKey stays user-owned)",
            compatibilitySummary = if (probe.detected) {
                "APatch detected; systemless modules use apd / MetaModule under /data/adb/modules."
            } else {
                "APatch markers not detected on this device."
            },
        )
    }
}

object SeLinuxStatusReader {
    fun readReportingOnly(transport: RootShellTransport): SeLinuxMode {
        val enforceVal = transport.readSmallTextFile("/sys/fs/selinux/enforce")
        return when (enforceVal) {
            "1" -> SeLinuxMode.ENFORCING
            "0" -> SeLinuxMode.PERMISSIVE
            else -> if (transport.fileExists("/sys/fs/selinux")) SeLinuxMode.ENFORCING else SeLinuxMode.UNKNOWN
        }
    }
}
