package dev.calvarado.tvremote.protocol

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Builds one protobuf message. Only the two wire types this protocol uses: varint and length-delimited. */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Int) {
        out.writeVarint((field shl 3).toLong())
        out.writeVarint(value.toLong())
    }

    fun bytes(field: Int, value: ByteArray) {
        out.writeVarint((field shl 3 or 2).toLong())
        out.writeVarint(value.size.toLong())
        out.write(value)
    }

    fun string(field: Int, value: String) = bytes(field, value.toByteArray())

    fun message(field: Int, build: ProtoWriter.() -> Unit = {}) = bytes(field, proto(build))

    fun toByteArray(): ByteArray = out.toByteArray()
}

internal fun proto(build: ProtoWriter.() -> Unit): ByteArray = ProtoWriter().apply(build).toByteArray()

/** A decoded protobuf message, read by field number. A repeated field keeps its last value. */
internal class ProtoMessage private constructor(private val fields: Map<Int, Any>) {
    operator fun contains(field: Int) = field in fields

    fun int(field: Int): Int = (fields[field] as? Long)?.toInt() ?: 0

    fun bool(field: Int): Boolean = int(field) != 0

    fun bytes(field: Int): ByteArray = fields[field] as? ByteArray ?: ByteArray(0)

    fun string(field: Int): String = bytes(field).decodeToString()

    fun message(field: Int): ProtoMessage = parse(bytes(field))

    companion object {
        fun parse(data: ByteArray): ProtoMessage {
            val input = data.inputStream()
            val fields = mutableMapOf<Int, Any>()
            while (input.available() > 0) {
                val tag = input.readVarint().toInt()
                val field = tag ushr 3
                when (val wireType = tag and 7) {
                    0 -> fields[field] = input.readVarint()
                    1 -> input.readExactly(8)
                    2 -> fields[field] = input.readExactly(input.readVarint().toInt())
                    5 -> input.readExactly(4)
                    else -> throw IOException("Unsupported protobuf wire type $wireType")
                }
            }
            return ProtoMessage(fields)
        }
    }
}

private const val MAX_FRAME = 1 shl 20

/** Writes [message] after its length, in a single write so that it travels in one TLS record. */
internal fun OutputStream.writeFrame(message: ByteArray) {
    val frame = ByteArrayOutputStream(message.size + 5)
    frame.writeVarint(message.size.toLong())
    frame.write(message)
    write(frame.toByteArray())
    flush()
}

internal fun InputStream.readFrame(): ProtoMessage {
    val size = readVarint()
    if (size !in 0..MAX_FRAME) throw IOException("Invalid message size $size")
    return ProtoMessage.parse(readExactly(size.toInt()))
}

private fun OutputStream.writeVarint(value: Long) {
    var rest = value
    while (rest and 0x7FL.inv() != 0L) {
        write((rest and 0x7F or 0x80).toInt())
        rest = rest ushr 7
    }
    write(rest.toInt())
}

private fun InputStream.readVarint(): Long {
    var result = 0L
    for (shift in 0 until 64 step 7) {
        val byte = read()
        if (byte < 0) throw EOFException("The connection was closed")
        result = result or ((byte and 0x7F).toLong() shl shift)
        if (byte and 0x80 == 0) return result
    }
    throw IOException("Malformed varint")
}

private fun InputStream.readExactly(size: Int): ByteArray {
    if (size !in 0..MAX_FRAME) throw IOException("Invalid field size $size")
    val data = ByteArray(size)
    var offset = 0
    while (offset < size) {
        val count = read(data, offset, size - offset)
        if (count < 0) throw EOFException("The connection was closed")
        offset += count
    }
    return data
}
