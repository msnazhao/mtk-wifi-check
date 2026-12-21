package io.github.mtkwificheck.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameParserIntegrationTest {
    @Test
    fun parsesBeaconAndMergesProbeResponseVendorMarkersFromPcap() {
        val bssid = byteArrayOf(0x94.toByte(), 0x83.toByte(), 0xc4.toByte(), 0x00, 0x00, 0x01)
        val otherBssid = byteArrayOf(0xac.toByte(), 0x84.toByte(), 0xc6.toByte(), 0x00, 0x00, 0x02)

        val beacon = buildManagementFrame(
            frameControl = 0x80,
            bssid = bssid,
            privacy = true,
            elements = listOf(
                ie(0, "HomeWifi".toByteArray(Charsets.UTF_8)),
                ie(3, byteArrayOf(6)),
                ie(48, buildRsnBody(akmTypes = listOf(8), pmfCapabilities = 0x40)),
            ),
        )
        val probeResp = buildManagementFrame(
            frameControl = 0x50,
            bssid = bssid,
            privacy = true,
            elements = listOf(
                ie(0, ByteArray(0)),
                ie(3, byteArrayOf(6)),
                ie(48, buildRsnBody(akmTypes = listOf(8), pmfCapabilities = 0x40)),
                ie(221, byteArrayOf(0x00, 0x50, 0xf2.toByte(), 0x04, 0x10, 0x4a)),
                ie(221, byteArrayOf(0x00, 0x0c, 0xe7.toByte(), 0x08, 0x00)),
            ),
        )
        val cafeBeacon = buildManagementFrame(
            frameControl = 0x80,
            bssid = otherBssid,
            privacy = true,
            elements = listOf(
                ie(0, "Cafe".toByteArray(Charsets.UTF_8)),
                ie(3, byteArrayOf(11)),
                ie(48, buildRsnBody(akmTypes = listOf(2), pmfCapabilities = 0x00)),
            ),
        )

        val pcap = buildPcap(
            linktype = PcapReader.LINKTYPE_RADIOTAP,
            packets = listOf(
                wrapRadiotap(cafeBeacon, includeFcs = false, badFcs = false),
                wrapRadiotap(beacon, includeFcs = true, badFcs = false),
                wrapRadiotap(probeResp, includeFcs = false, badFcs = false),
                wrapRadiotap(cafeBeacon, includeFcs = true, badFcs = true),
            ),
        )

        val networks = PcapReader.readNetworks(ByteArrayInputStream(pcap))
        assertEquals(2, networks.size)

        val home = networks[0]
        assertEquals("HomeWifi", home.ssid)
        assertEquals("94:83:c4:00:00:01", home.bssid)
        assertEquals(6, home.channel)
        assertEquals("SAE", home.securityLabel)
        assertEquals(PmfState.REQUIRED, home.pmf)
        assertTrue(home.wps)
        assertEquals(DriverVendor.MEDIATEK, home.driverVendor)
        assertEquals("candidate", home.resultLabel)

        val cafe = networks[1]
        assertEquals("Cafe", cafe.ssid)
        assertEquals(11, cafe.channel)
        assertEquals("PSK", cafe.securityLabel)
        assertEquals(PmfState.OFF, cafe.pmf)
        assertFalse(cafe.wps)
        assertNull(cafe.driverVendor)
        assertEquals("no mark", cafe.resultLabel)
    }

    @Test
    fun parsesRalinkVendorElementAndHtOperationFallbackChannel() {
        val bssid = byteArrayOf(0x00, 0x0c, 0x43, 0x11, 0x22, 0x33)
        val frame = buildManagementFrame(
            frameControl = 0x80,
            bssid = bssid,
            privacy = true,
            elements = listOf(
                ie(0, "Lab5G".toByteArray(Charsets.UTF_8)),
                ie(61, byteArrayOf(36, 0x00, 0x00)),
                ie(48, buildRsnBody(akmTypes = listOf(2, 8), pmfCapabilities = 0x80)),
                ie(221, byteArrayOf(0x00, 0x0c, 0x43, 0x01)),
            ),
        )
        val pcap = buildPcap(
            linktype = PcapReader.LINKTYPE_80211,
            packets = listOf(frame),
        )

        val networks = PcapReader.readNetworks(ByteArrayInputStream(pcap))
        assertEquals(1, networks.size)
        val net = networks[0]
        assertEquals(36, net.channel)
        assertEquals("PSK/SAE", net.securityLabel)
        assertEquals(PmfState.OPTIONAL, net.pmf)
        assertEquals(DriverVendor.RALINK, net.driverVendor)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPcapNgHeader() {
        val header = ByteArray(24)
        header[0] = 0x0a
        header[1] = 0x0d
        header[2] = 0x0d
        header[3] = 0x0a
        PcapReader.readNetworks(ByteArrayInputStream(header))
    }

    @Test
    fun convertsFrequenciesAcrossBands() {
        assertEquals(1, WifiChannelMap.frequencyToChannel(2412))
        assertEquals(14, WifiChannelMap.frequencyToChannel(2484))
        assertEquals(36, WifiChannelMap.frequencyToChannel(5180))
        assertEquals(149, WifiChannelMap.frequencyToChannel(5745))
        assertEquals(1, WifiChannelMap.frequencyToChannel(5955))
        assertEquals(2, WifiChannelMap.frequencyToChannel(5935))
        assertNull(WifiChannelMap.frequencyToChannel(1234))
    }

    private fun ie(tag: Int, body: ByteArray): ByteArray =
        byteArrayOf(tag.toByte(), body.size.toByte()) + body

    private fun buildRsnBody(akmTypes: List<Int>, pmfCapabilities: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x01, 0x00))
        out.write(byteArrayOf(0x00, 0x0f, 0xac.toByte(), 0x04))
        out.write(byteArrayOf(0x01, 0x00))
        out.write(byteArrayOf(0x00, 0x0f, 0xac.toByte(), 0x04))
        out.write(byteArrayOf(akmTypes.size.toByte(), 0x00))
        for (type in akmTypes) {
            out.write(byteArrayOf(0x00, 0x0f, 0xac.toByte(), type.toByte()))
        }
        out.write(byteArrayOf((pmfCapabilities and 0xFF).toByte(), ((pmfCapabilities shr 8) and 0xFF).toByte()))
        return out.toByteArray()
    }

    private fun buildManagementFrame(
        frameControl: Int,
        bssid: ByteArray,
        privacy: Boolean,
        elements: List<ByteArray>,
    ): ByteArray {
        val frame = ByteArrayOutputStream()
        frame.write(byteArrayOf(frameControl.toByte(), 0x00))
        frame.write(ByteArray(2))
        frame.write(ByteArray(6) { 0xff.toByte() })
        frame.write(bssid)
        frame.write(bssid)
        frame.write(ByteArray(2))
        frame.write(ByteArray(8))
        frame.write(byteArrayOf(0x64, 0x00))
        val cap = if (privacy) 0x0011 else 0x0001
        frame.write(byteArrayOf((cap and 0xFF).toByte(), ((cap shr 8) and 0xFF).toByte()))
        for (element in elements) {
            frame.write(element)
        }
        return frame.toByteArray()
    }

    private fun wrapRadiotap(frame: ByteArray, includeFcs: Boolean, badFcs: Boolean): ByteArray {
        val header = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN)
        header.put(0)
        header.put(0)
        header.putShort(18)
        header.putInt(0x00000003)
        header.putLong(0L)
        var flags = 0
        if (includeFcs) flags = flags or 0x10
        if (badFcs) flags = flags or 0x40
        header.put(flags.toByte())
        header.put(0)
        val out = ByteArrayOutputStream()
        out.write(header.array())
        out.write(frame)
        if (includeFcs) {
            out.write(byteArrayOf(0xde.toByte(), 0xad.toByte(), 0xbe.toByte(), 0xef.toByte()))
        }
        return out.toByteArray()
    }

    private fun buildPcap(linktype: Int, packets: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val global = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        global.putInt(0xa1b2c3d4.toInt())
        global.putShort(2)
        global.putShort(4)
        global.putInt(0)
        global.putInt(0)
        global.putInt(65535)
        global.putInt(linktype)
        out.write(global.array())

        for (pkt in packets) {
            val rec = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            rec.putInt(0)
            rec.putInt(0)
            rec.putInt(pkt.size)
            rec.putInt(pkt.size)
            out.write(rec.array())
            out.write(pkt)
        }
        return out.toByteArray()
    }
}
