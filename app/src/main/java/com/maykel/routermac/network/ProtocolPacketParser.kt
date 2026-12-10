package com.maykel.routermac.network

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

internal object ProtocolPacketParser {
    fun isSsdpResponse(payload: String): Boolean {
        val lines = payload.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.firstOrNull()?.startsWith("HTTP/1.1 200", ignoreCase = true) != true) return false
        val headers = lines.drop(1).mapNotNull { line ->
            val split = line.indexOf(':')
            if (split <= 0) null else line.substring(0, split).lowercase() to line.substring(split + 1).trim()
        }.toMap()
        return headers["st"]?.isNotBlank() == true || headers["location"]?.isNotBlank() == true
    }

    fun buildMdnsQuery(serviceTypes: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write(byteArrayOf((serviceTypes.size shr 8).toByte(), serviceTypes.size.toByte()))
        out.write(byteArrayOf(0, 0, 0, 0, 0, 0))
        serviceTypes.forEach { name ->
            name.split('.').filter { it.isNotEmpty() }.forEach { label ->
                val bytes = label.toByteArray(StandardCharsets.US_ASCII)
                require(bytes.size <= 63)
                out.write(bytes.size)
                out.write(bytes)
            }
            out.write(0)
            out.write(0)
            out.write(12) // PTR
            out.write(0x80)
            out.write(1) // QU: request a unicast response
        }
        return out.toByteArray()
    }

    fun parseMdnsPtrName(message: ByteArray): String? {
        if (message.size < 12 || (u16(message, 2) and 0x8000) == 0) return null
        return try {
            var offset = 12
            repeat(u16(message, 4)) {
                val question = readDnsName(message, offset) ?: return null
                offset = question.second + 4
                if (offset > message.size) return null
            }
            val records = u16(message, 6) + u16(message, 8) + u16(message, 10)
            repeat(records) {
                val record = readDnsName(message, offset) ?: return null
                val next = record.second
                if (next + 10 > message.size) return null
                val type = u16(message, next)
                val length = u16(message, next + 8)
                val dataStart = next + 10
                if (dataStart + length > message.size) return null
                if (type == 12) {
                    val target = readDnsName(message, dataStart)?.first ?: return null
                    val instance = target.substringBefore("._")
                    if (instance.isNotBlank() && !instance.startsWith("_")) return instance
                }
                offset = dataStart + length
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun readDnsName(bytes: ByteArray, start: Int): Pair<String, Int>? {
        val labels = mutableListOf<String>()
        var cursor = start
        var continuation = -1
        var hops = 0
        while (cursor < bytes.size && hops++ < MAX_DNS_NAME_HOPS) {
            val length = bytes[cursor].toInt() and 0xff
            if (length == 0) {
                if (continuation < 0) continuation = cursor + 1
                return labels.joinToString(".") to continuation
            }
            if ((length and 0xc0) == 0xc0) {
                if (cursor + 1 >= bytes.size) return null
                val pointer = ((length and 0x3f) shl 8) or (bytes[cursor + 1].toInt() and 0xff)
                if (pointer >= bytes.size) return null
                if (continuation < 0) continuation = cursor + 2
                cursor = pointer
                continue
            }
            if ((length and 0xc0) != 0 || cursor + 1 + length > bytes.size) return null
            labels += String(bytes, cursor + 1, length, StandardCharsets.UTF_8)
            cursor += length + 1
        }
        return null
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    private const val MAX_DNS_NAME_HOPS = 128
}
