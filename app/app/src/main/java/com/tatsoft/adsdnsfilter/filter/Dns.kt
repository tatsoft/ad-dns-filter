package com.tatsoft.adsdnsfilter.filter

/** Minimal DNS wire-format reader/writer: only the pieces a blocking resolver needs. */
object Dns {
    private const val TYPE_A = 1
    private const val TYPE_AAAA = 28

    data class Query(
        val id: Int,
        val flags: Int,
        val qname: String,
        val qtype: Int,
        val qclass: Int,
        val questionEnd: Int,
        val raw: ByteArray
    )

    fun parse(data: ByteArray): Query? {
        if (data.size < 12) return null
        val qd = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
        if (qd != 1) return null
        val name = readName(data, 12) ?: return null
        var offset = name.second
        if (offset + 4 > data.size) return null
        val qtype = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
        val qclass = ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)
        if (qclass != 1) return null
        return Query(
            id = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF),
            flags = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF),
            qname = name.first,
            qtype = qtype,
            qclass = qclass,
            questionEnd = offset + 4,
            raw = data
        )
    }

    /** Returns the dotted name and the offset right after the question. */
    fun readName(data: ByteArray, offset: Int): Pair<String, Int>? {
        val labels = ArrayList<String>()
        var pos = offset
        var next = -1
        var jumps = 0
        while (true) {
            if (pos >= data.size) return null
            val len = data[pos].toInt() and 0xFF
            if (len == 0) {
                if (next == -1) next = pos + 1
                break
            }
            if (len and 0xC0 == 0xC0) {
                if (pos + 1 >= data.size) return null
                if (next == -1) next = pos + 2
                val pointer = ((len and 0x3F) shl 8) or (data[pos + 1].toInt() and 0xFF)
                pos = pointer
                if (++jumps > 32) return null
                continue
            }
            if (len > 63) return null
            if (pos + 1 + len > data.size) return null
            labels.add(String(data, pos + 1, len, Charsets.US_ASCII))
            pos += 1 + len
        }
        return labels.joinToString(".") to next
    }

    fun buildBlocked(query: Query): ByteArray {
        val isAaaa = query.qtype == TYPE_AAAA
        val withAnswer = query.qtype == TYPE_A || query.qtype == TYPE_AAAA
        val questionLength = query.questionEnd - 12

        val answer = ByteArray(if (withAnswer) 16 else 0)
        var o = 0
        if (withAnswer) {
            answer[o++] = 0xC0.toByte()
            answer[o++] = 0x0C // pointer to the question name
            answer[o++] = 0
            answer[o++] = (if (isAaaa) TYPE_AAAA else TYPE_A).toByte()
            answer[o++] = 0
            answer[o++] = 1
            answer[o++] = 0
            answer[o++] = 0
            answer[o++] = 0
            answer[o++] = 60
            answer[o++] = 0
            answer[o++] = (if (isAaaa) 16 else 4).toByte()
            if (isAaaa) {
                repeat(16) { answer[o++] = 0 }
            } else {
                repeat(4) { answer[o++] = 0 }
            }
        }

        val out = ByteArray(12 + questionLength + answer.size)
        out[0] = query.raw[0]
        out[1] = query.raw[1]
        out[2] = 0x81.toByte() // QR + RD
        out[3] = 0x80.toByte() // RA
        out[4] = query.raw[4]
        out[5] = query.raw[5]
        out[6] = 0
        out[7] = 1 // QDCOUNT
        out[8] = 0
        out[9] = if (withAnswer) 1.toByte() else 0.toByte()
        out[10] = 0
        out[11] = 0
        System.arraycopy(query.raw, 12, out, 12, questionLength)
        if (answer.isNotEmpty()) {
            System.arraycopy(answer, 0, out, 12 + questionLength, answer.size)
        }
        return out
    }
}
