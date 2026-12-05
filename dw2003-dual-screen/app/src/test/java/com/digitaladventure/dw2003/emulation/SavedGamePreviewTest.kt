package com.digitaladventure.dw2003.emulation

import com.digitaladventure.dw2003.data.DwTextDecoder
import com.digitaladventure.dw2003.model.PartyPreviewMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.zip.CRC32

class SavedGamePreviewTest {
    @Test
    fun readsMostRecentlySavedHarmonySlotAcrossNoncontiguousBlocks() {
        val card = card(harmony = true)
        val team = listOf(PartyPreviewMember(5, 33), PartyPreviewMember(8, 17), PartyPreviewMember(7, 42))
        assertEquals(SavedGamePreview("Ivy", 0x202, true, 3, team, 45), SavedGamePreview.latest(card, HARMONY))
    }

    @Test
    fun fallsBackToAnIntactSlotIfTheLatestEntryHasBadCrc() {
        val card = card(harmony = true).apply { this[6 * 8192 + 0x100] = 1 }
        val team = listOf(PartyPreviewMember(3, 14), PartyPreviewMember(7, 42))
        assertEquals(SavedGamePreview("Junior", 0x200, false, 1, team, 4), SavedGamePreview.latest(card, HARMONY))
    }

    @Test
    fun loadsStandardThirdSlotAndRejectsBrokenCardChains() {
        val card = card(harmony = false)
        val team = listOf(PartyPreviewMember(5, 33), PartyPreviewMember(7, 42))
        assertEquals(SavedGamePreview("Ivy", 0x202, false, 3, team, 45), SavedGamePreview.latest(card, PAL))
        assertNull(SavedGamePreview.latest(card, HARMONY))
        card[9 * 128 + 8] = 3
        assertNull(SavedGamePreview.latest(card, PAL))
    }

    private fun card(harmony: Boolean): ByteArray {
        val card = ByteArray(0x20000)
        "MC".toByteArray().copyInto(card)
        val chain = if (harmony) listOf(4, 9, 2, 14, 6) else listOf(4, 9, 2, 14)
        val content = ByteArray(chain.size * 8192)
        "SC".toByteArray().copyInto(content)
        content[2] = 0x13
        content[0x201] = 2
        "DMW3".toByteArray().copyInto(content, 0x204)
        writeSlot(content, harmony, 0, "Junior", listOf(3, 7, -1))
        writeSlot(content, harmony, 2, "Ivy", listOf(5, if (harmony) 8 else -1, 7))
        chain.forEachIndexed { index, block ->
            val entry = block * 128
            card[entry] = when (index) { 0 -> 0x51; chain.lastIndex -> 0x53; else -> 0x52 }
            val next = chain.getOrNull(index + 1)?.minus(1) ?: 0xFFFF
            card.put(entry + 8, next, 2)
            content.copyInto(card, block * 8192, index * 8192, (index + 1) * 8192)
        }
        card.put(chain[0] * 128 + 4, content.size)
        (if (harmony) HARMONY else PAL).toByteArray().copyInto(card, chain[0] * 128 + 10)
        return card
    }

    private fun writeSlot(content: ByteArray, harmony: Boolean, index: Int, name: String, formation: List<Int>) {
        DwTextDecoder.encode(name).copyInto(content, 0x208 + index * 0x44)
        val stride = if (harmony) 0x2b00 else 0x2700
        val slot = 0x300 + index * stride
        content[slot + 2] = if (harmony) 5 else 4
        content.put(slot + 0x34, 0x200 + index, 2)
        content.put(slot + 0x263c, if (index == 2) 45 else 4)
        if (index == 2) content.put(slot + 0x75a, 0x4b41, 2)
        formation.forEachIndexed { position, profile -> content.put(slot + 0x70 + position * 4, profile) }
        content.put(slot + 0x1318, 14, 2) // Agumon
        content.put(slot + 0x1ad0, 33, 2) // Guilmon
        content.put(slot + 0x2288, 42, 2) // Patamon
        content[slot] = (slot + 4 until slot + 0x26c4).fold(0) { sum, i -> sum xor content.u8(i) }.toByte()
        if (harmony) {
            val extension = slot + 0x26c4
            "H9PT".toByteArray().copyInto(content, extension)
            content.put(extension + 4, 1)
            content.put(extension + 8, 0x3dc)
            content.put(extension + 12, index)
            if (8 in formation) {
                content.put(extension + 0x24, 11)
                content.put(slot + 0x270c, 17, 2) // Terriermon
            }
            val crc = CRC32().apply { update(content, slot, stride) }.value
            content.put(extension + 16, crc.toInt())
        }
    }

    private fun ByteArray.put(offset: Int, value: Int, size: Int = 4) {
        repeat(size) { byte -> this[offset + byte] = (value ushr (8 * byte)).toByte() }
    }

    companion object {
        private const val HARMONY = "BESLES-03936H9PT-EUR"
        private const val PAL = "BESLES-03936DMW3-EUR"
    }
}
