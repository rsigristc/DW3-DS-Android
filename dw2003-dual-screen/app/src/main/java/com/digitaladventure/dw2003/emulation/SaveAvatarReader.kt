package com.digitaladventure.dw2003.emulation

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Reads a small sprite from the selected PAL disc. Nothing is written to the disc or card. */
object SaveAvatarReader {
    fun read(resolver: ContentResolver, uri: Uri, ivy: Boolean, harmonyTag: String?, fishing: Boolean = false): Bitmap? {
        require(!fishing || ivy)
        if (ivy && harmonyTag !in setOf("harmony-beta2.5", "harmony-beta2.6", "harmony-beta2.7")) return null
        return resolver.openFileDescriptor(uri, "r")?.let { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                val disc = input.channel
                val raw = readAt(disc, 16L * 2352 + 25, 5).contentEquals("CD001".toByteArray())
                val stride = if (raw) 2352 else 2048
                val header = if (raw) 24 else 0
                if (!readAt(disc, 16L * stride + header + 1, 5).contentEquals("CD001".toByteArray())) return null
                fun blocks(first: Int, count: Int): ByteArray {
                    require(first > 0 && count in 1..64)
                    val data = ByteArray(2048 * count)
                    repeat(count) { i ->
                        readAt(disc, (first.toLong() + i) * stride + header, 2048).copyInto(data, i * 2048)
                    }
                    return data
                }
                // The dual-avatar discs share the relocated P002PLAY and P002PLYF banks.
                val archive = if (ivy) {
                    if (fishing) blocks(303348, 17) else blocks(303282, 19)
                } else {
                    val volume = blocks(16, 1)
                    val root = blocks(volume.le32(158), 1)
                    val executable = findPalExe(root) ?: return null
                    require(blocks(executable, 1).copyOf(8).contentEquals("PS-X EXE".toByteArray()))
                    val lbaOffset = 0x3576c + 391 * 4
                    val sizeOffset = 0x37ca4 + 391 * 2
                    val lba = blocks(executable + lbaOffset / 2048, 1).le32(lbaOffset % 2048)
                    val count = blocks(executable + sizeOffset / 2048, 1).u16(sizeOffset % 2048)
                    blocks(lba, count)
                }
                val frame = when {
                    fishing -> 68 // Waiting with the rod, facing forward.
                    ivy -> 0
                    else -> 4
                }
                decode(archive, frame)
            }
        }
    }

    private fun readAt(disc: FileChannel, offset: Long, length: Int): ByteArray {
        val result = ByteBuffer.allocate(length)
        while (result.hasRemaining()) {
            require(disc.read(result, offset + result.position()) > 0)
        }
        return result.array()
    }

    private fun findPalExe(root: ByteArray): Int? {
        var i = 0
        while (i < root.size) {
            val length = root.u8(i)
            if (length < 34 || i + length > root.size) break
            val size = root.u8(i + 32)
            if (size > length - 33) break
            val name = String(root, i + 33, size, Charsets.US_ASCII)
            if (name.substringBefore(';') == "SLES_039.36") return root.le32(i + 2)
            i += length
        }
        return null
    }

    private fun decode(archive: ByteArray, frame: Int): Bitmap? {
        val tim = archive.le32(frame * 4)
        if (tim !in 32 until archive.size - 64 || archive.le32(tim) != 0x10 ||
            archive.le32(tim + 4) != 8 || archive.le32(tim + 8) != 44) return null
        val pixelHeader = tim + 52
        val width = archive.u16(pixelHeader + 8) * 4
        val height = archive.u16(pixelHeader + 10)
        val pixels = pixelHeader + 12
        if (width !in 4..128 || height !in 1..128 || pixels + width * height / 2 > archive.size) return null
        val palette = IntArray(16) { color ->
            val rgb = archive.u16(tim + 20 + color * 2)
            if (rgb == 0) 0 else 0xff000000.toInt() or (((rgb and 31) * 255 / 31) shl 16) or
                ((((rgb shr 5) and 31) * 255 / 31) shl 8) or (((rgb shr 10) and 31) * 255 / 31)
        }
        val colors = IntArray(width * height) { i ->
            palette[(archive.u8(pixels + i / 2) shr ((i and 1) * 4)) and 15]
        }
        return Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
    }
}
