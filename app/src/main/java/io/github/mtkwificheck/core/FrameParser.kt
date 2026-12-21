package io.github.mtkwificheck.core

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale

data class RawInformationElement(
    val id: Int,
    val bytes: ByteArray,
)

data class RsnInfo(
    val akms: List<String>,
    val pmf: PmfState?,
)

class IeAccumulator(
    var ssid: String,
    var channel: Int?,
    var akms: List<String>,
    var pmf: PmfState?,
    var wps: Boolean,
    var driverVendor: DriverVendor?,
    val observedElementIds: MutableSet<Int>,
) {
    fun toNetwork(
        bssid: String,
        frequencyMhz: Int?,
        rssiDbm: Int?,
        privacy: Boolean,
    ): WifiNetwork = WifiNetwork(
        bssid = bssid.lowercase(Locale.ROOT),
        ssid = ssid,
        channel = channel ?: frequencyMhz?.let(WifiChannelMap::frequencyToChannel),
        frequencyMhz = frequencyMhz,
        rssiDbm = rssiDbm,
        akms = akms,
        pmf = pmf,
        privacy = privacy,
        wps = wps,
        driverVendor = driverVendor,
        observedElementIds = observedElementIds.sorted(),
    )

    companion object {
        fun empty(): IeAccumulator = IeAccumulator(
            ssid = "",
            channel = null,
            akms = emptyList(),
            pmf = null,
            wps = false,
            driverVendor = null,
            observedElementIds = linkedSetOf(),
        )
    }
}

object FrameParser {
    const val TAG_SSID = 0
    const val TAG_DS_PARAM_SET = 3
    const val TAG_RSN = 48
    const val TAG_HT_OPERATION = 61
    const val TAG_VENDOR_SPECIFIC = 221

    private const val SUBTYPE_BEACON = 0x80
    private const val SUBTYPE_PROBE_RESPONSE = 0x50
    private const val BEACON_FIXED_HEADER_SIZE = 36
    private const val CAPABILITY_PRIVACY_BIT = 0x10

    private const val RADIOTAP_MIN_SIZE = 8
    private const val RADIOTAP_EXT_BIT = 0x80000000L
    private const val RADIOTAP_TSFT_BIT = 0x1L
    private const val RADIOTAP_FLAGS_BIT = 0x2L
    private const val RADIOTAP_FLAG_FCS = 0x10
    private const val RADIOTAP_FLAG_BAD_FCS = 0x40

    private const val RSN_PMF_REQUIRED_BIT = 0x40
    private const val RSN_PMF_CAPABLE_BIT = 0x80

    private val RSN_OUI = byteArrayOf(0x00, 0x0f, 0xac.toByte())
    private val WPS_OUI_TYPE = byteArrayOf(0x00, 0x50, 0xf2.toByte(), 0x04)
    private val RALINK_OUI = byteArrayOf(0x00, 0x0c, 0x43)
    private val MEDIATEK_OUI = byteArrayOf(0x00, 0x0c, 0xe7.toByte())

    private val AKM_NAMES = mapOf(
        1 to "802.1X",
        2 to "PSK",
        4 to "FT-PSK",
        6 to "PSK-SHA256",
        8 to "SAE",
        9 to "FT-SAE",
        18 to "OWE",
        24 to "SAE-EXT",
    )

    fun stripRadiotap(packet: ByteArray): ByteArray? {
        if (packet.size < RADIOTAP_MIN_SIZE) return null
        val headerLength = readU16Le(packet, 2)
        if (headerLength < RADIOTAP_MIN_SIZE || headerLength > packet.size) return null

        val present = readU32Le(packet, 4)
        var offset = 8
        var word = present
        while ((word and RADIOTAP_EXT_BIT) != 0L) {
            if (offset + 4 > headerLength) return null
            word = readU32Le(packet, offset)
            offset += 4
        }

        if ((present and RADIOTAP_TSFT_BIT) != 0L) {
            offset = ((offset + 7) and 7.inv()) + 8
        }

        var hasFcs = false
        if ((present and RADIOTAP_FLAGS_BIT) != 0L && offset < headerLength) {
            val flags = readU8(packet, offset)
            if ((flags and RADIOTAP_FLAG_BAD_FCS) != 0) return null
            hasFcs = (flags and RADIOTAP_FLAG_FCS) != 0
        }

        val payloadSize = packet.size - headerLength
        val endOffset = if (hasFcs && payloadSize > 4) packet.size - 4 else packet.size
        return packet.copyOfRange(headerLength, endOffset)
    }

    fun parseRsn(body: ByteArray): RsnInfo {
        var pos = 2 + 4
        if (pos + 2 > body.size) return RsnInfo(emptyList(), null)

        val pairwiseCount = readU16Le(body, pos)
        pos += 2 + 4 * pairwiseCount
        if (pos + 2 > body.size) return RsnInfo(emptyList(), null)

        val akmCount = readU16Le(body, pos)
        pos += 2
        val akms = mutableListOf<String>()
        for (i in 0 until akmCount) {
            if (pos + 4 > body.size) return RsnInfo(emptyList(), null)
            if (hasPrefix(body, pos, RSN_OUI)) {
                val akmType = readU8(body, pos + 3)
                akms.add(AKM_NAMES[akmType] ?: "AKM-$akmType")
            }
            pos += 4
        }

        val caps = if (pos + 2 <= body.size) readU16Le(body, pos) else 0
        val pmf = when {
            (caps and RSN_PMF_REQUIRED_BIT) != 0 -> PmfState.REQUIRED
            (caps and RSN_PMF_CAPABLE_BIT) != 0 -> PmfState.OPTIONAL
            else -> PmfState.OFF
        }
        return RsnInfo(akms, pmf)
    }

    fun applyInformationElement(
        element: RawInformationElement,
        accumulator: IeAccumulator,
    ) {
        val body = element.bytes
        accumulator.observedElementIds.add(element.id)
        when (element.id) {
            TAG_SSID -> accumulator.ssid = decodeUtf8Lossy(body)
            TAG_DS_PARAM_SET -> if (body.size == 1) accumulator.channel = readU8(body, 0)
            TAG_HT_OPERATION -> if (body.isNotEmpty() && accumulator.channel == null) {
                accumulator.channel = readU8(body, 0)
            }
            TAG_RSN -> {
                val rsn = parseRsn(body)
                accumulator.akms = rsn.akms
                accumulator.pmf = rsn.pmf
            }
            TAG_VENDOR_SPECIFIC -> applyVendorElement(body, accumulator)
        }
    }

    fun parseBeaconFrame(frame: ByteArray): WifiNetwork? {
        if (frame.size < BEACON_FIXED_HEADER_SIZE) return null
        val frameControl = readU8(frame, 0)
        if (frameControl != SUBTYPE_BEACON && frameControl != SUBTYPE_PROBE_RESPONSE) return null

        val bssid = formatMac(frame, 16)
        val privacy = (readU16Le(frame, 34) and CAPABILITY_PRIVACY_BIT) != 0
        val accumulator = IeAccumulator.empty()

        var pos = BEACON_FIXED_HEADER_SIZE
        while (pos + 2 <= frame.size) {
            val tag = readU8(frame, pos)
            val size = readU8(frame, pos + 1)
            val bodyStart = pos + 2
            val bodyEnd = bodyStart + size
            if (bodyEnd > frame.size) break
            applyInformationElement(
                element = RawInformationElement(id = tag, bytes = frame.copyOfRange(bodyStart, bodyEnd)),
                accumulator = accumulator,
            )
            pos = bodyEnd
        }

        return accumulator.toNetwork(
            bssid = bssid,
            frequencyMhz = null,
            rssiDbm = null,
            privacy = privacy,
        )
    }

    fun sortNetworks(networks: Collection<WifiNetwork>): List<WifiNetwork> =
        networks.sortedWith(
            compareBy<WifiNetwork> { !it.isCandidate }
                .thenBy { it.ssid.lowercase(Locale.ROOT) }
                .thenBy { it.bssid },
        )

    fun mergeNetwork(previous: WifiNetwork, current: WifiNetwork): WifiNetwork =
        current.copy(
            wps = current.wps || previous.wps,
            driverVendor = current.driverVendor ?: previous.driverVendor,
            ssid = current.ssid.ifEmpty { previous.ssid },
            observedElementIds = (previous.observedElementIds + current.observedElementIds).distinct().sorted(),
        )

    fun decodeUtf8Lossy(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }

    private fun applyVendorElement(body: ByteArray, accumulator: IeAccumulator) {
        when {
            hasPrefix(body, 0, WPS_OUI_TYPE) -> accumulator.wps = true
            hasPrefix(body, 0, RALINK_OUI) -> accumulator.driverVendor = DriverVendor.RALINK
            hasPrefix(body, 0, MEDIATEK_OUI) -> accumulator.driverVendor = DriverVendor.MEDIATEK
        }
    }

    private fun formatMac(bytes: ByteArray, offset: Int): String =
        (0 until 6).joinToString(":") { index ->
            String.format(Locale.ROOT, "%02x", readU8(bytes, offset + index))
        }

    private fun hasPrefix(bytes: ByteArray, offset: Int, prefix: ByteArray): Boolean {
        if (offset + prefix.size > bytes.size) return false
        for (i in prefix.indices) {
            if (bytes[offset + i] != prefix[i]) return false
        }
        return true
    }

    internal fun readU8(bytes: ByteArray, offset: Int): Int = bytes[offset].toInt() and 0xFF

    internal fun readU16Le(bytes: ByteArray, offset: Int): Int =
        readU8(bytes, offset) or (readU8(bytes, offset + 1) shl 8)

    internal fun readU32Le(bytes: ByteArray, offset: Int): Long =
        readU8(bytes, offset).toLong() or
            (readU8(bytes, offset + 1).toLong() shl 8) or
            (readU8(bytes, offset + 2).toLong() shl 16) or
            (readU8(bytes, offset + 3).toLong() shl 24)

    internal fun readU32Be(bytes: ByteArray, offset: Int): Long =
        (readU8(bytes, offset).toLong() shl 24) or
            (readU8(bytes, offset + 1).toLong() shl 16) or
            (readU8(bytes, offset + 2).toLong() shl 8) or
            readU8(bytes, offset + 3).toLong()
}
