package com.digitaladventure.dw2003.emulation

import com.digitaladventure.dw2003.data.DwTextDecoder
import com.digitaladventure.dw2003.data.GameStateReader
import com.digitaladventure.dw2003.model.PartyPreviewMember
import java.util.zip.CRC32

data class SavedGamePreview(
    val name: String,
    val mapId: Int,
    val ivy: Boolean,
    val slotNumber: Int,
    val party: List<PartyPreviewMember>,
    val storyStage: Int
) {
    companion object {
        fun latest(card: ByteArray, fileName: String): SavedGamePreview? {
            val content = readFile(card, fileName) ?: return null
            val extended = fileName == "BESLES-03936H9PT-EUR"
            val icons = content.u8(2) and 15
            if (icons !in 1..3) return null
            val summary = (icons + 1) * 128
            if (String(content, summary + 4, 4, Charsets.US_ASCII) != "DMW3") return null
            val lastSaved = content.u8(summary + 1)
            val candidates = listOf(lastSaved, 0, 1, 2).filter { it in 0..2 }.distinct()
            return candidates.firstNotNullOfOrNull { index -> readSlot(content, extended, summary, index) }
        }

        private fun readFile(card: ByteArray, fileName: String): ByteArray? {
            if (card.size != 0x20000 || card[0] != 'M'.code.toByte() || card[1] != 'C'.code.toByte()) return null
            var block = (1..15).firstOrNull { block ->
                val entry = block * 128
                card.u8(entry) == 0x51 && String(card, entry + 10, 20, Charsets.US_ASCII)
                    .substringBefore('\u0000') == fileName
            } ?: return null
            val size = card.le32(block * 128 + 4)
            if (size != 0x8000 && size != 0xA000) return null
            val content = ByteArray(size)
            val seen = mutableSetOf<Int>()
            val last = size / 0x2000 - 1
            for (index in 0..last) {
                if (block !in 1..15 || !seen.add(block)) return null
                val entry = block * 128
                val expected = when (index) { 0 -> 0x51; last -> 0x53; else -> 0x52 }
                if (card.u8(entry) != expected) return null
                card.copyInto(content, index * 0x2000, block * 0x2000, (block + 1) * 0x2000)
                val next = card.u16(entry + 8)
                if (index == last && next != 0xffff) return null
                block = next + 1
            }
            if (content[0] != 'S'.code.toByte() || content[1] != 'C'.code.toByte()) return null
            return content
        }

        private fun readSlot(content: ByteArray, extended: Boolean, summary: Int, index: Int): SavedGamePreview? {
            val nameOffset = summary + 8 + index * 0x44
            if (content.u8(nameOffset) == 0) return null
            val stride = if (extended) 0x2b00 else 0x2700
            val slot = 0x300 + index * stride
            if (slot + stride > content.size) return null
            val version = content.u8(slot + 2)
            if (extended != (version == 5)) return null
            val size = when (version) {
                3 -> 0x26bc
                4, 5 -> 0x26c4
                else -> return null
            }
            val checksum = (slot + 4 until slot + size).fold(0) { value, offset -> value xor content.u8(offset) }
            if (checksum != content.u8(slot)) return null
            if (extended && !validHarmonySlot(content, slot, index)) return null
            val name = DwTextDecoder.decode(content, nameOffset, maxChars = 16)
                .replace('\n', ' ').ifBlank { return null }
            val maxProfile = if (extended && content.le32(slot + 0x26e8) == 11) 8 else 7
            val party = (0..2).map { content.le32(slot + 0x70 + it * 4) }
                .filter { it in 0..maxProfile }.distinct().map { profile ->
                    // The ninth partner's record begins with the same 12-byte header as stock partners.
                    val stats = if (profile == 8) 0x26e4 + 12 else 0x768 + profile * GameStateReader.PROFILE_STRIDE
                    val level = content.u16(slot + stats + GameStateReader.PARTNER_LEVEL_OFFSET).takeIf { it in 1..99 }
                    PartyPreviewMember(profile, level)
                }
            val mapId = content.u16(slot + 0x34)
            val storyStage = content.le32(slot + 0x263c) // GAME.progress in the original save payload.
            return SavedGamePreview(name, mapId, extended && content.u16(slot + 0x75a) == 0x4b41,
                index + 1, party, storyStage)
        }

        private fun validHarmonySlot(content: ByteArray, slot: Int, index: Int): Boolean {
            val extension = slot + 0x26c4
            if (content.le32(extension) != 0x54503948 || content.le32(extension + 4) != 1 ||
                content.le32(extension + 8) != 0x3dc || content.le32(extension + 12) != index) return false
            val crcOffset = extension + 16
            val crc = CRC32().apply {
                update(content, slot, crcOffset - slot)
                update(ByteArray(4))
                update(content, crcOffset + 4, slot + 0x2b00 - crcOffset - 4)
            }
            return crc.value.toInt() == content.le32(crcOffset)
        }
    }
}

internal fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 255
internal fun ByteArray.u16(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)
internal fun ByteArray.le32(offset: Int): Int = u16(offset) or (u16(offset + 2) shl 16)
