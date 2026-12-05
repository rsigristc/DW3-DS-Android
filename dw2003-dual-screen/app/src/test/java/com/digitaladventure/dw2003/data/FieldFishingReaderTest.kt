package com.digitaladventure.dw2003.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FieldFishingReaderTest {
    @Test
    fun distinguishesThePlayerFishingFromOtherActorsAndFollowsRegistryChanges() {
        val reader = FieldFishingReader(CompanionRomFeatures.PAL)
        val registry = IntArray(100)
        registry[0] = 0x80130000.toInt()
        registry[2] = 0x80131000.toInt()
        var busy = 1
        var substate = 1
        fun read(offset: Int, size: Int): ByteArray = when (offset) {
            0x99DD8 -> words(busy)
            0x4B610 -> words(*registry)
            0x130000 -> words(5, 2, 1, 1, 0x48) // A partner is never the player.
            0x131000, 0x132000 -> words(5, 2, 0, 1, substate)
            else -> error("Unexpected read of $size bytes at $offset")
        }

        assertFalse(reader.isFishing(::read))
        substate = 0x48
        assertTrue(reader.isFishing(::read))
        registry[2] = 0
        registry[3] = 0x80132000.toInt()
        assertTrue(reader.isFishing(::read))
        busy = 0
        assertFalse(reader.isFishing(::read))
    }

    @Test
    fun readsTheUsRegistryAndRejectsAnActorAwaitingRemoval() {
        val reader = FieldFishingReader(CompanionRomFeatures.USA)
        var state = 3
        fun read(offset: Int, size: Int): ByteArray = when (offset) {
            0x9910C -> words(1)
            0x4ADB8 -> words(0x801ffff0.toInt(), 0x80130500.toInt()).copyOf(size)
            0x130500 -> words(5, 2, 0, state, 0x48)
            else -> error("Unexpected read at $offset")
        }
        assertFalse(reader.isFishing(::read))
        state = 1
        assertTrue(reader.isFishing(::read))
    }

    private fun words(vararg values: Int): ByteArray =
        ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            .apply { values.forEach { putInt(it) } }.array()
}
