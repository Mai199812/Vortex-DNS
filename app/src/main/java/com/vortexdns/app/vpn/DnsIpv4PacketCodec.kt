package com.vortexdns.app.vpn

internal object DnsIpv4PacketCodec {
    data class Query(
        val sourceAddress: ByteArray,
        val destinationAddress: ByteArray,
        val sourcePort: Int,
        val destinationPort: Int,
        val identification: Int,
        val dnsPayload: ByteArray
    )

    fun parseQuery(packet: ByteArray, length: Int): Query? {
        if (length < 28 || ((packet[0].toInt() ushr 4) and 0x0F) != 4) return null

        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || length < ipHeaderLength + 8) return null
        if ((packet[9].toInt() and 0xFF) != IP_PROTOCOL_UDP) return null

        val totalLength = readUnsignedShort(packet, 2)
        if (totalLength > length || totalLength < ipHeaderLength + 8) return null

        val fragmentField = readUnsignedShort(packet, 6)
        if ((fragmentField and (IP_FLAG_MORE_FRAGMENTS or IP_FRAGMENT_OFFSET_MASK)) != 0) return null

        val udpOffset = ipHeaderLength
        val udpLength = readUnsignedShort(packet, udpOffset + 4)
        if (udpLength <= 8 || udpLength > totalLength - ipHeaderLength) return null

        val sourcePort = readUnsignedShort(packet, udpOffset)
        val destinationPort = readUnsignedShort(packet, udpOffset + 2)
        if (destinationPort != DNS_PORT) return null

        return Query(
            sourceAddress = packet.copyOfRange(12, 16),
            destinationAddress = packet.copyOfRange(16, 20),
            sourcePort = sourcePort,
            destinationPort = destinationPort,
            identification = readUnsignedShort(packet, 4),
            dnsPayload = packet.copyOfRange(udpOffset + 8, udpOffset + udpLength)
        )
    }

    fun responsePackets(query: Query, dnsPayload: ByteArray, mtu: Int = DEFAULT_MTU): List<ByteArray> {
        require(mtu >= 28) { "MTU debe ser al menos 28 bytes" }
        require(dnsPayload.size <= 65507) { "Respuesta DNS demasiado grande para UDP/IPv4" }

        val udpLength = dnsPayload.size + 8
        val udpPacket = ByteArray(udpLength)
        writeUnsignedShort(udpPacket, 0, query.destinationPort)
        writeUnsignedShort(udpPacket, 2, query.sourcePort)
        writeUnsignedShort(udpPacket, 4, udpLength)
        dnsPayload.copyInto(udpPacket, destinationOffset = 8)

        val maxFragmentPayload = ((mtu - IPV4_HEADER_LENGTH) / 8) * 8
        require(maxFragmentPayload >= 8) { "MTU insuficiente para fragmentar respuesta DNS" }

        val packets = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < udpPacket.size) {
            val remaining = udpPacket.size - offset
            val fragmentLength = if (remaining > maxFragmentPayload) {
                maxFragmentPayload
            } else {
                remaining
            }
            val hasMoreFragments = offset + fragmentLength < udpPacket.size
            val packet = ByteArray(IPV4_HEADER_LENGTH + fragmentLength)
            packet[0] = 0x45
            writeUnsignedShort(packet, 2, packet.size)
            writeUnsignedShort(
                packet,
                4,
                query.identification
            )
            writeUnsignedShort(
                packet,
                6,
                (if (hasMoreFragments) IP_FLAG_MORE_FRAGMENTS else 0) or (offset / 8)
            )
            packet[8] = DEFAULT_TTL.toByte()
            packet[9] = IP_PROTOCOL_UDP.toByte()
            query.destinationAddress.copyInto(packet, 12)
            query.sourceAddress.copyInto(packet, 16)
            udpPacket.copyInto(packet, IPV4_HEADER_LENGTH, offset, offset + fragmentLength)
            writeUnsignedShort(packet, 10, checksum(packet, 0, IPV4_HEADER_LENGTH))
            packets += packet
            offset += fragmentLength
        }
        return packets
    }

    private fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += ((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)
            index += 2
        }
        if (index < end) sum += (data[index].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readUnsignedShort(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun writeUnsignedShort(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte()
        data[offset + 1] = value.toByte()
    }

    private const val DNS_PORT = 53
    private const val IP_PROTOCOL_UDP = 17
    private const val IPV4_HEADER_LENGTH = 20
    private const val DEFAULT_MTU = 1500
    private const val DEFAULT_TTL = 64
    private const val IP_FLAG_MORE_FRAGMENTS = 0x2000
    private const val IP_FRAGMENT_OFFSET_MASK = 0x1FFF
}
