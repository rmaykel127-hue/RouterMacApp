package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class ProtocolPacketParserTest {
    @Test
    fun acceptsWellFormedSsdpResponseRegardlessOfHeaderCase() {
        assertTrue(
            ProtocolPacketParser.isSsdpResponse(
                "HTTP/1.1 200 OK\r\nsT: upnp:rootdevice\r\nLocation: http://192.168.1.2/device.xml\r\n\r\n",
            ),
        )
        assertFalse(ProtocolPacketParser.isSsdpResponse("not an SSDP response"))
    }

    @Test
    fun extractsInstanceLabelFromMdnsPtrAnswer() {
        assertEquals("Office Printer", ProtocolPacketParser.parseMdnsPtrName(mdnsPtrResponse()))
    }

    @Test
    fun ignoresTruncatedOrNonResponseMdnsPackets() {
        assertEquals(null, ProtocolPacketParser.parseMdnsPtrName(byteArrayOf(1, 2, 3)))
        assertEquals(null, ProtocolPacketParser.parseMdnsPtrName(ByteArray(12)))
    }

    private fun mdnsPtrResponse(): ByteArray {
        val bytes = ByteArrayOutputStream()
        bytes.write(byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0))
        writeName(bytes, "_ipp._tcp.local")
        bytes.write(byteArrayOf(0, 12, 0, 1, 0, 0, 0, 120))
        val target = encodeName("Office Printer._ipp._tcp.local")
        bytes.write(byteArrayOf((target.size shr 8).toByte(), target.size.toByte()))
        bytes.write(target)
        return bytes.toByteArray()
    }

    private fun writeName(output: ByteArrayOutputStream, name: String) {
        output.write(encodeName(name))
    }

    private fun encodeName(name: String): ByteArray {
        val output = ByteArrayOutputStream()
        name.split('.').forEach { label ->
            val content = label.toByteArray(StandardCharsets.UTF_8)
            output.write(content.size)
            output.write(content)
        }
        output.write(0)
        return output.toByteArray()
    }
}
