package io.github.mtkwificheck.core

import java.io.InputStream

object PcapReader {
    const val LINKTYPE_80211 = 105
    const val LINKTYPE_RADIOTAP = 127

    private const val GLOBAL_HEADER_SIZE = 24
    private const val RECORD_HEADER_SIZE = 16
    private const val LINKTYPE_MASK = 0x0FFFFFFFL

    private val MAGIC_LE_MICRO = byteArrayOf(0xd4.toByte(), 0xc3.toByte(), 0xb2.toByte(), 0xa1.toByte())
    private val MAGIC_LE_NANO = byteArrayOf(0x4d, 0x3c, 0xb2.toByte(), 0xa1.toByte())
    private val MAGIC_BE_MICRO = byteArrayOf(0xa1.toByte(), 0xb2.toByte(), 0xc3.toByte(), 0xd4.toByte())
    private val MAGIC_BE_NANO = byteArrayOf(0xa1.toByte(), 0xb2.toByte(), 0x3c, 0x4d)
    private val MAGIC_PCAPNG = byteArrayOf(0x0a, 0x0d, 0x0d, 0x0a)

    fun readNetworks(inputStream: InputStream): List<WifiNetwork> {
        val header = readExact(inputStream, GLOBAL_HEADER_SIZE)
            ?: throw IllegalArgumentException("无效的 pcap 文件：文件头不足 24 字节")

        val magic = header.copyOfRange(0, 4)
        val littleEndian = when {
            magic.contentEquals(MAGIC_LE_MICRO) || magic.contentEquals(MAGIC_LE_NANO) -> true
            magic.contentEquals(MAGIC_BE_MICRO) || magic.contentEquals(MAGIC_BE_NANO) -> false
            magic.contentEquals(MAGIC_PCAPNG) -> throw IllegalArgumentException(
                "不支持 pcapng 格式，请先执行: tcpdump -r in.pcapng -w out.pcap",
            )
            else -> throw IllegalArgumentException("无效的 pcap 文件：未知文件头魔数")
        }

        val linktype = (readU32(header, 20, littleEndian) and LINKTYPE_MASK).toInt()
        if (linktype != LINKTYPE_RADIOTAP && linktype != LINKTYPE_80211) {
            throw IllegalArgumentException(
                "抓包不包含 802.11 帧头（linktype=$linktype），请在监听模式下抓取",
            )
        }

        val networks = linkedMapOf<String, WifiNetwork>()
        while (true) {
            val recordHeader = readExact(inputStream, RECORD_HEADER_SIZE) ?: break
            val capLenLong = readU32(recordHeader, 8, littleEndian)
            if (capLenLong > Int.MAX_VALUE) {
                throw IllegalArgumentException("pcap 记录长度超出支持范围: $capLenLong")
            }
            val packet = readExact(inputStream, capLenLong.toInt()) ?: break
            val frame = if (linktype == LINKTYPE_RADIOTAP) {
                FrameParser.stripRadiotap(packet)
            } else {
                packet
            } ?: continue

            val parsed = FrameParser.parseBeaconFrame(frame) ?: continue
            val previous = networks[parsed.bssid]
            // Preserve markers seen in any frame; probe responses often carry extra vendor IEs.
            networks[parsed.bssid] = if (previous == null) {
                parsed
            } else {
                FrameParser.mergeNetwork(previous, parsed)
            }
        }

        return FrameParser.sortNetworks(networks.values)
    }

    private fun readU32(bytes: ByteArray, offset: Int, littleEndian: Boolean): Long =
        if (littleEndian) {
            FrameParser.readU32Le(bytes, offset)
        } else {
            FrameParser.readU32Be(bytes, offset)
        }

    private fun readExact(inputStream: InputStream, count: Int): ByteArray? {
        val buffer = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = inputStream.read(buffer, offset, count - offset)
            if (read == -1) return null
            offset += read
        }
        return buffer
    }
}
