package com.ark.keyremapper

import android.content.Context
import android.os.Build
import android.provider.Settings
import java.util.Locale

enum class OemFamily {
    NOTHING,
    SAMSUNG,
    GOOGLE_PIXEL,
    XIAOMI,
    ONEPLUS_OPPO_REALME,
    VIVO_IQOO,
    MOTOROLA,
    OTHER
}

object DeviceModelHelper {

    fun oemFamily(): OemFamily {
        val mfg = Build.MANUFACTURER.orEmpty().lowercase(Locale.US)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.US)
        val combined = "$mfg $brand"
        return when {
            combined.contains("nothing") || combined.contains("cmf") -> OemFamily.NOTHING
            combined.contains("samsung") -> OemFamily.SAMSUNG
            combined.contains("google") -> OemFamily.GOOGLE_PIXEL
            combined.contains("xiaomi") || combined.contains("redmi") || combined.contains("poco") -> OemFamily.XIAOMI
            combined.contains("oneplus") || combined.contains("oppo") || combined.contains("realme") -> OemFamily.ONEPLUS_OPPO_REALME
            combined.contains("vivo") || combined.contains("iqoo") -> OemFamily.VIVO_IQOO
            combined.contains("motorola") || combined.contains("moto") -> OemFamily.MOTOROLA
            else -> OemFamily.OTHER
        }
    }

    fun isNothingOrCmfDevice(): Boolean = oemFamily() == OemFamily.NOTHING

    fun detectDeviceDisplayName(context: Context): String {
        val brandDeviceName = getSystemProperty("ro.product.brand_device_name")
        if (!brandDeviceName.isNullOrBlank()) {
            return formatModelName(brandDeviceName)
        }

        val marketName = getSystemProperty("ro.product.marketname")
        if (!marketName.isNullOrBlank()) {
            return formatModelName(marketName)
        }

        try {
            val globalName = Settings.Global.getString(context.contentResolver, "device_name")
            if (!globalName.isNullOrBlank()) {
                return formatModelName(globalName)
            }
        } catch (_: Exception) {
            // Ignore read restrictions
        }

        val brand = Build.BRAND.orEmpty().trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(brand, ignoreCase = true)) {
            model
        } else {
            "$brand $model".trim().ifEmpty { "Android Device" }
        }
    }

    fun formatModelName(raw: String): String {
        var clean = raw.trim()
        clean = clean.replace(Regex("\\(([^)]+)\\)"), "$1").trim()
        return clean.ifEmpty { raw.trim() }
    }

    /**
     * Returns a concise OS tag for the picker footer across any Android 14+ OEM.
     */
    fun detectOsBadge(): String {
        return when (oemFamily()) {
            OemFamily.NOTHING -> {
                val nos = detectNothingOsVersionOrNull()
                if (nos != null) "N-OS $nos" else "ANDROID ${Build.VERSION.RELEASE}"
            }
            OemFamily.SAMSUNG -> "ONE UI · A${Build.VERSION.RELEASE}"
            OemFamily.XIAOMI -> {
                val miui = getSystemProperty("ro.miui.ui.version.name")
                if (!miui.isNullOrBlank()) "HYPEROS · A${Build.VERSION.RELEASE}" else "ANDROID ${Build.VERSION.RELEASE}"
            }
            OemFamily.ONEPLUS_OPPO_REALME -> "A${Build.VERSION.RELEASE} · OPLUS"
            OemFamily.VIVO_IQOO -> "A${Build.VERSION.RELEASE} · VIVO"
            OemFamily.GOOGLE_PIXEL -> "PIXEL · ANDROID ${Build.VERSION.RELEASE}"
            else -> "ANDROID ${Build.VERSION.RELEASE}"
        }
    }

    fun getOemBackgroundGuidance(): String {
        return when (oemFamily()) {
            OemFamily.XIAOMI ->
                "Xiaomi / Redmi / POCO (HyperOS/MIUI): Open App Info → Battery saver → set 'No restrictions' and enable 'Autostart' so the service stays alive."
            OemFamily.SAMSUNG ->
                "Samsung (One UI): Open App Info → Battery → select 'Unrestricted', and ensure ARK is not placed in 'Sleeping apps'."
            OemFamily.ONEPLUS_OPPO_REALME ->
                "OnePlus / OPPO / Realme: Open App Info → Battery usage → enable 'Allow background activity' and 'Allow auto-launch'."
            OemFamily.VIVO_IQOO ->
                "Vivo / iQOO: Open App Info → Battery → set 'Unrestricted' / 'High background power consumption'."
            OemFamily.NOTHING ->
                "Nothing / CMF OS: Set ARK battery usage to 'Unrestricted'. Nothing Essential Space packages are pre-excluded on scanCode 250."
            else ->
                "Set ARK battery usage to 'Unrestricted' in App Info so Android does not pause accessibility interception in the background."
        }
    }

    private fun detectNothingOsVersionOrNull(): String? {
        val versionId = getSystemProperty("ro.nothing.version.id")
        if (!versionId.isNullOrBlank()) {
            return formatNosVersion(versionId)
        }
        val nosVersion = getSystemProperty("ro.build.nothing.version")
        if (!nosVersion.isNullOrBlank()) {
            return formatNosVersion(nosVersion)
        }
        val displayId = getSystemProperty("ro.build.display.id")
        if (!displayId.isNullOrBlank()) {
            val match = Regex("""(?:NOS|C|V)?(\d+\.\d+)""", RegexOption.IGNORE_CASE).find(displayId)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    private fun formatNosVersion(raw: String): String {
        var clean = raw.trim()
        clean = clean.replace(Regex("""Nothing\s+OS\s*""", RegexOption.IGNORE_CASE), "")
        clean = clean.replace(Regex("""\(([^)]+)\)"""), "$1").trim()
        if (clean.matches(Regex("""^\d+$"""))) {
            clean = "$clean.0"
        }
        return clean.ifEmpty { Build.VERSION.RELEASE }
    }

    private fun getSystemProperty(key: String): String? {
        return try {
            val systemPropertiesClass = Class.forName("android.os.SystemProperties")
            val getMethod = systemPropertiesClass.getMethod("get", String::class.java)
            val value = getMethod.invoke(null, key) as? String
            value?.trim()?.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }
}
