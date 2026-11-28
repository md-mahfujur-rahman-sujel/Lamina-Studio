package org.lamina.android.core.rootruntime

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lamina.android.core.compatibility.DeviceInfoProvider
import org.lamina.android.core.model.FilesystemCapabilityReport
import org.lamina.android.core.model.RootAdapterCompatibilityReport
import org.lamina.android.core.model.RootAuthorizationState
import org.lamina.android.core.model.RootCapabilityReport
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SystemModificationCategory
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

interface RootStorageStatsProvider {
    fun freeBytes(): Long
}

@Singleton
class AndroidRootStorageStatsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : RootStorageStatsProvider {
    override fun freeBytes(): Long = runCatching { context.filesDir.usableSpace }.getOrDefault(0L)
}

interface OverlayToolingProbe {
    fun isOverlayCommandPresent(): Boolean
    fun isAapt2Present(): Boolean
    fun resolveAapt2Path(): String? = null
    fun resolveFrameworkResPath(): String? = null
    fun resolveApkSignerPath(): String? = null
}

@Singleton
class AndroidOverlayToolingProbe @Inject constructor(
    @ApplicationContext private val context: Context,
) : OverlayToolingProbe {
    override fun isOverlayCommandPresent(): Boolean =
        File("/system/bin/cmd").exists() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O

    override fun isAapt2Present(): Boolean = resolveAapt2Path() != null

    override fun resolveAapt2Path(): String? {
        val bundled = File(context.applicationInfo.nativeLibraryDir, "libaapt2.so")
        if (bundled.exists() && bundled.canExecute()) return bundled.absolutePath
        val localTmp = File("/data/local/tmp/aapt2")
        if (localTmp.exists() && localTmp.canExecute()) return localTmp.absolutePath
        val filesBin = File(context.filesDir, "root_runtime/bin/aapt2")
        if (filesBin.exists() && filesBin.canExecute()) return filesBin.absolutePath
        return null
    }

    override fun resolveFrameworkResPath(): String? =
        listOf("/system/framework/framework-res.apk", "/system/framework/framework-res/framework-res.apk")
            .firstOrNull { File(it).isFile }

    override fun resolveApkSignerPath(): String? =
        listOf(
            File(context.applicationInfo.nativeLibraryDir, "libapksigner.so").absolutePath,
            File(context.filesDir, "root_runtime/bin/apksigner").absolutePath,
            "/data/local/tmp/apksigner",
        ).firstOrNull { File(it).let { f -> f.exists() && f.canExecute() } }
}

@Singleton
class RootCapabilityDetector @Inject constructor(
    private val deviceInfoProvider: DeviceInfoProvider,
    private val transport: RootShellTransport,
    private val magiskAdapter: MagiskRootAdapter,
    private val kernelSuAdapter: KernelSuRootAdapter,
    private val aPatchAdapter: APatchRootAdapter,
    private val storageStats: RootStorageStatsProvider,
    private val overlayProbe: OverlayToolingProbe,
) {
    private val adapters: List<RootEcosystemAdapter> = listOf(
        magiskAdapter,
        kernelSuAdapter,
        aPatchAdapter,
    )

    private val _authorizationState = MutableStateFlow(RootAuthorizationState.UNCHECKED)
    val authorizationState: StateFlow<RootAuthorizationState> = _authorizationState.asStateFlow()

    private val _authorizedEnvironment = MutableStateFlow<RootEnvironmentType?>(null)
    val authorizedEnvironment: StateFlow<RootEnvironmentType?> = _authorizedEnvironment.asStateFlow()

    /**
     * Pure read-only capability detection.
     * Never executes `su` or infers root access from device manufacturer/model.
     */
    suspend fun inspectCapabilitiesReadOnly(): RootCapabilityReport {
        val deviceInfo = deviceInfoProvider.readDeviceInfo()
        val adapterReports = mutableListOf<RootAdapterCompatibilityReport>()
        val detectedManagers = mutableListOf<RootEnvironmentType>()
        var binaryPath: String? = null

        for (adapter in adapters) {
            val probe = adapter.detectReadOnly()
            if (probe.detected) {
                detectedManagers.add(adapter.environment)
                if (binaryPath == null) binaryPath = probe.binaryPath
            }
            adapterReports.add(adapter.inspectCompatibility())
        }

        val fallbackSuPath = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/debug_ramdisk/su",
        ).firstOrNull { transport.fileExists(it) }

        val effectiveBinaryPath = binaryPath ?: fallbackSuPath
        val binaryAvailable = effectiveBinaryPath != null

        if (detectedManagers.isEmpty() && binaryAvailable) {
            detectedManagers.add(RootEnvironmentType.UNKNOWN_SU)
        }

        val primaryManager = detectedManagers.firstOrNull() ?: RootEnvironmentType.NONE

        // Detect root manager removal if the user previously authorized a manager that is no longer present.
        val prevEnv = _authorizedEnvironment.value
        if (prevEnv != null && prevEnv !in detectedManagers && _authorizationState.value == RootAuthorizationState.GRANTED) {
            _authorizationState.value = RootAuthorizationState.MANAGER_REMOVED
            _authorizedEnvironment.value = null
        } else if (!binaryAvailable && _authorizationState.value == RootAuthorizationState.GRANTED) {
            _authorizationState.value = RootAuthorizationState.BINARY_UNAVAILABLE
            _authorizedEnvironment.value = null
        }

        val currentAuth = when {
            primaryManager == RootEnvironmentType.NONE && !binaryAvailable ->
                if (_authorizationState.value == RootAuthorizationState.MANAGER_REMOVED) {
                    RootAuthorizationState.MANAGER_REMOVED
                } else {
                    RootAuthorizationState.BINARY_UNAVAILABLE
                }
            _authorizationState.value == RootAuthorizationState.UNCHECKED ->
                RootAuthorizationState.NOT_REQUESTED
            else -> _authorizationState.value
        }

        val fsCaps = FilesystemCapabilityReport(
            dataAdbWritable = transport.isDirectory("/data/adb"),
            magiskModulesDirPresent = transport.isDirectory("/data/adb/modules") && RootEnvironmentType.MAGISK in detectedManagers,
            ksuModulesDirPresent = transport.isDirectory("/data/adb/modules") && RootEnvironmentType.KERNEL_SU in detectedManagers,
            apatchModulesDirPresent = transport.isDirectory("/data/adb/modules") && RootEnvironmentType.APATCH in detectedManagers,
            overlayCmdAvailable = overlayProbe.isOverlayCommandPresent(),
            aapt2Available = overlayProbe.isAapt2Present(),
            systemlessModuleSupported = adapterReports.any { it.detected && it.supportsSystemlessModules },
            freeAppStorageBytes = storageStats.freeBytes(),
        )

        val seLinuxMode = SeLinuxStatusReader.readReportingOnly(transport)

        val (supported, blocked) = evaluateCategorySupport(
            primaryManager = primaryManager,
            authState = currentAuth,
            apiLevel = deviceInfo.apiLevel,
            fsCaps = fsCaps,
        )

        return RootCapabilityReport(
            rootBinaryAvailable = binaryAvailable,
            rootBinaryPath = effectiveBinaryPath,
            detectedManagers = detectedManagers,
            primaryManager = primaryManager,
            managerVersion = adapterReports.firstOrNull { it.environment == primaryManager }?.versionLabel,
            authorizationState = currentAuth,
            seLinuxMode = seLinuxMode,
            deviceManufacturer = deviceInfo.manufacturer,
            deviceModel = deviceInfo.model,
            androidVersionRelease = deviceInfo.androidVersionRelease,
            apiLevel = deviceInfo.apiLevel,
            buildFingerprint = deviceInfo.buildFingerprint,
            securityPatch = deviceInfo.securityPatch,
            filesystemCapabilities = fsCaps,
            supportedCategories = supported,
            blockedCategories = blocked,
            adapterReports = adapterReports,
            checkedAtEpochMs = System.currentTimeMillis(),
        )
    }

    /**
     * Must be invoked ONLY from an explicit user action.
     */
    suspend fun requestExplicitAuthorization(
        preferredEnvironment: RootEnvironmentType? = null,
    ): RootAuthorizationResult {
        val preReport = inspectCapabilitiesReadOnly()
        val targetEnv = preferredEnvironment ?: preReport.primaryManager
        val adapter = adapterFor(targetEnv)
            ?: return RootAuthorizationResult(
                environment = targetEnv,
                state = RootAuthorizationState.BINARY_UNAVAILABLE,
                message = if (targetEnv == RootEnvironmentType.UNKNOWN_SU) {
                    "Unknown unverified su binary cannot use Lamina systemless adapters."
                } else {
                    "No supported root manager (Magisk, KernelSU, or APatch) detected."
                },
            ).also {
                _authorizationState.value = it.state
                _authorizedEnvironment.value = null
            }

        val result = adapter.requestAuthorization()
        _authorizationState.value = result.state
        _authorizedEnvironment.value = if (result.state == RootAuthorizationState.GRANTED) adapter.environment else null
        return result
    }

    /**
     * Verifies previously granted authorization is still live (handles external revocation/removal).
     */
    suspend fun reverifyLiveAuthorization(): RootAuthorizationState {
        val currentEnv = _authorizedEnvironment.value
        val currentState = _authorizationState.value
        if (currentState != RootAuthorizationState.GRANTED || currentEnv == null) {
            return currentState
        }
        val adapter = adapterFor(currentEnv) ?: run {
            _authorizationState.value = RootAuthorizationState.MANAGER_REMOVED
            _authorizedEnvironment.value = null
            return RootAuthorizationState.MANAGER_REMOVED
        }
        val probe = adapter.detectReadOnly()
        if (!probe.detected) {
            _authorizationState.value = RootAuthorizationState.MANAGER_REMOVED
            _authorizedEnvironment.value = null
            return RootAuthorizationState.MANAGER_REMOVED
        }
        val check = adapter.requestAuthorization()
        val resolved = when (check.state) {
            RootAuthorizationState.GRANTED -> RootAuthorizationState.GRANTED
            RootAuthorizationState.BINARY_UNAVAILABLE -> RootAuthorizationState.BINARY_UNAVAILABLE
            RootAuthorizationState.MANAGER_REMOVED -> RootAuthorizationState.MANAGER_REMOVED
            else -> RootAuthorizationState.REVOKED
        }
        _authorizationState.value = resolved
        if (resolved != RootAuthorizationState.GRANTED) {
            _authorizedEnvironment.value = null
        }
        return resolved
    }

    fun revokeInAppAuthorization() {
        _authorizationState.value = RootAuthorizationState.REVOKED
        _authorizedEnvironment.value = null
    }

    fun adapterFor(environment: RootEnvironmentType): RootEcosystemAdapter? =
        adapters.firstOrNull { it.environment == environment }

    private fun evaluateCategorySupport(
        primaryManager: RootEnvironmentType,
        authState: RootAuthorizationState,
        apiLevel: Int,
        fsCaps: FilesystemCapabilityReport,
    ): Pair<List<SystemModificationCategory>, Map<SystemModificationCategory, String>> {
        val supported = mutableListOf<SystemModificationCategory>()
        val blocked = linkedMapOf<SystemModificationCategory, String>()

        if (primaryManager == RootEnvironmentType.NONE || primaryManager == RootEnvironmentType.UNKNOWN_SU) {
            val reason = if (primaryManager == RootEnvironmentType.NONE) {
                "Requires an installed and explicitly authorized root environment (Magisk, KernelSU, or APatch)."
            } else {
                "Unknown su binary is unverified; systemless module staging requires Magisk, KernelSU, or APatch."
            }
            SystemModificationCategory.entries.forEach { blocked[it] = reason }
            return supported to blocked
        }

        if (authState != RootAuthorizationState.GRANTED) {
            val reason = "Root authorization state is ${authState.label}; explicit user authorization required."
            SystemModificationCategory.entries.forEach { blocked[it] = reason }
            return supported to blocked
        }

        if (fsCaps.systemlessModuleSupported) {
            supported.add(SystemModificationCategory.SYSTEM_FONT)
            supported.add(SystemModificationCategory.BOOT_ANIMATION)
        } else {
            blocked[SystemModificationCategory.SYSTEM_FONT] = "Systemless module mount directory (/data/adb/modules) unavailable."
            blocked[SystemModificationCategory.BOOT_ANIMATION] = "Systemless module mount directory unavailable for safe bootanimation.zip staging."
        }

        supported.add(SystemModificationCategory.SYSTEM_ANIMATION)

        if (fsCaps.overlayCmdAvailable && fsCaps.aapt2Available && apiLevel >= 29) {
            supported.add(SystemModificationCategory.RESOURCE_OVERLAY)
            supported.add(SystemModificationCategory.STATUS_NAV_APPEARANCE)
            supported.add(SystemModificationCategory.SYSTEM_ICON_RESOURCES)
        } else {
            val missing = buildList {
                if (!fsCaps.overlayCmdAvailable) add("cmd overlay unavailable")
                if (!fsCaps.aapt2Available) add("aapt2 compiler binary unavailable")
                if (apiLevel < 29) add("Android API < 29")
            }.joinToString(", ")
            blocked[SystemModificationCategory.RESOURCE_OVERLAY] = "RRO compilation/activation blocked ($missing)."
            blocked[SystemModificationCategory.STATUS_NAV_APPEARANCE] = "Status/navigation RRO requires $missing."
            blocked[SystemModificationCategory.SYSTEM_ICON_RESOURCES] = "Framework/SystemUI icon RRO requires $missing; third-party internal icons remain unsupported."
        }

        return supported to blocked
    }
}
