package org.lamina.android.core.compatibility

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import dagger.hilt.android.qualifiers.ApplicationContext
import org.lamina.android.core.model.DeviceHardwareInfo
import org.lamina.android.core.model.DisplayCharacteristics
import org.lamina.android.core.model.ExpandedDeviceProfile
import org.lamina.android.core.model.OemFamily
import org.lamina.android.core.model.RootEnvironmentType
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

interface DeviceInfoProvider {
    fun readDeviceInfo(): DeviceHardwareInfo
    fun inspectRootEnvironmentReadOnly(): RootEnvironmentType
}

interface ExpandedDeviceInfoProvider : DeviceInfoProvider {
    fun readExpandedDeviceProfile(): ExpandedDeviceProfile
}

@Singleton
class AndroidDeviceInspector @Inject constructor(
    @ApplicationContext private val context: Context?,
) : ExpandedDeviceInfoProvider {

    constructor() : this(null)

    override fun readDeviceInfo(): DeviceHardwareInfo = DeviceHardwareInfo(
        manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: "Unknown",
        model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Unknown",
        androidVersionRelease = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "Unknown",
        apiLevel = Build.VERSION.SDK_INT,
        buildFingerprint = Build.FINGERPRINT?.takeIf { it.isNotBlank() } ?: "Unknown",
        securityPatch = Build.VERSION.SECURITY_PATCH?.takeIf { it.isNotBlank() } ?: "Unknown",
        isRealDeviceData = true,
    )

    /**
     * Collects non-personal hardware, build, feature, and display metadata
     * strictly using legitimate Android APIs. Never reads IMEI, serial, or phone identifiers.
     */
    override fun readExpandedDeviceProfile(): ExpandedDeviceProfile {
        val base = readDeviceInfo()
        val brand = Build.BRAND?.takeIf { it.isNotBlank() } ?: base.manufacturer
        val deviceName = Build.DEVICE?.takeIf { it.isNotBlank() } ?: "Unknown"
        val buildId = Build.ID?.takeIf { it.isNotBlank() } ?: "Unknown"

        val oemFamily = classifyOemFamily(
            manufacturer = base.manufacturer,
            brand = brand,
            fingerprint = base.buildFingerprint,
        )

        val features = readHardwareFeatures()
        val display = readDisplayCharacteristics()
        val oemVersion = readOemSoftwareVersionHint(oemFamily, base.androidVersionRelease)

        return ExpandedDeviceProfile(
            manufacturer = base.manufacturer,
            brand = brand,
            model = base.model,
            deviceName = deviceName,
            buildFingerprint = base.buildFingerprint,
            buildId = buildId,
            androidRelease = base.androidVersionRelease,
            apiLevel = base.apiLevel,
            securityPatch = base.securityPatch,
            oemFamily = oemFamily,
            oemSoftwareVersion = oemVersion,
            hardwareFeatures = features,
            display = display,
        )
    }

    private fun readHardwareFeatures(): List<String> = runCatching {
        context?.packageManager?.systemAvailableFeatures
            ?.mapNotNull { it.name?.takeIf(String::isNotBlank) }
            ?.distinct()
            ?.sorted()
            ?: emptyList()
    }.getOrDefault(emptyList())

    private fun readDisplayCharacteristics(): DisplayCharacteristics = runCatching {
        val ctx = context ?: return@runCatching DisplayCharacteristics()
        val resMetrics = ctx.resources.displayMetrics
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.currentWindowMetrics.bounds
            @Suppress("DEPRECATION")
            val refresh = ctx.display?.refreshRate ?: 60f
            DisplayCharacteristics(
                widthPx = bounds.width().coerceAtLeast(1),
                heightPx = bounds.height().coerceAtLeast(1),
                densityDpi = resMetrics.densityDpi,
                refreshRateHz = refresh,
            )
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(dm)
            @Suppress("DEPRECATION")
            val refresh = wm?.defaultDisplay?.refreshRate ?: 60f
            DisplayCharacteristics(
                widthPx = if (dm.widthPixels > 0) dm.widthPixels else resMetrics.widthPixels,
                heightPx = if (dm.heightPixels > 0) dm.heightPixels else resMetrics.heightPixels,
                densityDpi = resMetrics.densityDpi,
                refreshRateHz = refresh,
            )
        }
    }.getOrDefault(DisplayCharacteristics())

    /**
     * Read-only inspection only: never executes `su` or modifies any system state,
     * and never infers root availability from device manufacturer or model.
     */
    override fun inspectRootEnvironmentReadOnly(): RootEnvironmentType {
        val hasMagiskMarker = File("/data/adb/magisk").exists() || File("/sbin/magisk").exists()
        val hasKernelSuMarker = File("/data/adb/ksu").exists() || File("/data/adb/ksud").exists()
        val hasAPatchMarker = File("/data/adb/ap").exists() || File("/data/adb/apd").exists()

        return when {
            hasMagiskMarker -> RootEnvironmentType.MAGISK
            hasKernelSuMarker -> RootEnvironmentType.KERNEL_SU
            hasAPatchMarker -> RootEnvironmentType.APATCH
            else -> {
                val standardSuPaths = listOf(
                    "/system/bin/su",
                    "/system/xbin/su",
                    "/sbin/su",
                    "/vendor/bin/su",
                )
                if (standardSuPaths.any { File(it).exists() }) {
                    RootEnvironmentType.UNKNOWN_SU
                } else {
                    RootEnvironmentType.NONE
                }
            }
        }
    }

    companion object {
        fun classifyOemFamily(
            manufacturer: String,
            brand: String,
            fingerprint: String,
        ): OemFamily {
            val m = manufacturer.trim().lowercase()
            val b = brand.trim().lowercase()
            val f = fingerprint.trim().lowercase()
            return when {
                m.contains("google") || b.contains("google") -> OemFamily.GOOGLE_PIXEL_AOSP
                m.contains("samsung") || b.contains("samsung") -> OemFamily.SAMSUNG_ONE_UI
                m.contains("xiaomi") || b.contains("redmi") || b.contains("poco") || f.contains("hyperos") ->
                    OemFamily.XIAOMI_HYPER_OS
                m.contains("oneplus") || b.contains("oneplus") -> OemFamily.ONEPLUS_OXYGEN_OS
                b.contains("realme") || m.contains("realme") -> OemFamily.REALME_UI
                m.contains("oppo") || b.contains("oppo") -> OemFamily.OPPO_COLOR_OS
                m.contains("vivo") || b.contains("vivo") || b.contains("iqoo") -> OemFamily.VIVO_FUNTOUCH_OS
                m.contains("motorola") || b.contains("motorola") -> OemFamily.MOTOROLA
                else -> OemFamily.GENERIC_ANDROID
            }
        }

        private fun readSystemPropSafe(key: String): String? = runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()

        fun readOemSoftwareVersionHint(oemFamily: OemFamily, androidRelease: String): String = when (oemFamily) {
            OemFamily.GOOGLE_PIXEL_AOSP -> "Pixel / AOSP Android $androidRelease"
            OemFamily.SAMSUNG_ONE_UI ->
                readSystemPropSafe("ro.build.version.oneui")?.let { "One UI ($it)" } ?: "One UI (Android $androidRelease)"
            OemFamily.XIAOMI_HYPER_OS ->
                readSystemPropSafe("ro.mi.os.version.name")
                    ?: readSystemPropSafe("ro.miui.ui.version.name")
                    ?: "HyperOS (Android $androidRelease)"
            OemFamily.ONEPLUS_OXYGEN_OS ->
                readSystemPropSafe("ro.oxygen.version")
                    ?: readSystemPropSafe("ro.build.version.oplusrom")
                    ?: "OxygenOS (Android $androidRelease)"
            OemFamily.OPPO_COLOR_OS ->
                readSystemPropSafe("ro.build.version.oplusrom") ?: "ColorOS (Android $androidRelease)"
            OemFamily.VIVO_FUNTOUCH_OS ->
                readSystemPropSafe("ro.vivo.os.version") ?: "Funtouch OS (Android $androidRelease)"
            OemFamily.REALME_UI ->
                readSystemPropSafe("ro.build.version.realmeui") ?: "Realme UI (Android $androidRelease)"
            OemFamily.MOTOROLA -> "Hello UI / MyUX (Android $androidRelease)"
            OemFamily.GENERIC_ANDROID -> "AOSP / Vendor Android $androidRelease"
        }
    }
}
