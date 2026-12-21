package io.github.mtkwificheck.core

enum class DriverVendor(val label: String) {
    RALINK("Ralink"),
    MEDIATEK("MediaTek"),
}

enum class PmfState(val label: String) {
    REQUIRED("required"),
    OPTIONAL("optional"),
    OFF("off"),
}

enum class ScanSource {
    ANDROID_LIVE,
    ANDROID_CACHED_THROTTLED,
    PCAP_FILE,
}

data class WifiNetwork(
    val bssid: String,
    val ssid: String,
    val channel: Int?,
    val frequencyMhz: Int?,
    val rssiDbm: Int?,
    val akms: List<String>,
    val pmf: PmfState?,
    val privacy: Boolean,
    val wps: Boolean,
    val driverVendor: DriverVendor?,
    val observedElementIds: List<Int>,
) {
    val isCandidate: Boolean
        get() = driverVendor != null

    val displaySsid: String
        get() = ssid.ifEmpty { "<hidden>" }

    val securityLabel: String
        get() = when {
            akms.isNotEmpty() -> akms.joinToString("/")
            privacy -> "WEP/unknown"
            else -> "open"
        }

    val resultLabel: String
        get() = if (isCandidate) "candidate" else "no mark"
}

data class ScanReport(
    val source: ScanSource,
    val sourceLabel: String,
    val networks: List<WifiNetwork>,
    val timestampMillis: Long,
) {
    val totalCount: Int
        get() = networks.size

    val candidateCount: Int
        get() = networks.count { it.isCandidate }

    val wpsCount: Int
        get() = networks.count { it.wps }

    val pmfOffCount: Int
        get() = networks.count { it.pmf == PmfState.OFF }
}
