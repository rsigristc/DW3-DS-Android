package com.digitaladventure.dw2003.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompanionRomFeaturesTest {
    @Test
    fun calculatesProgressAgainstTheEndingOfEachEdition() {
        val pal = CompanionRomFeatures.PAL
        val usa = CompanionRomFeatures.USA
        assertEquals(0, pal.storyProgressPercent(0))
        assertEquals(8, pal.storyProgressPercent(4))
        assertEquals(97, pal.storyProgressPercent(44))
        assertEquals(100, pal.storyProgressPercent(45))
        assertEquals(97, usa.storyProgressPercent(42))
        assertEquals(100, usa.storyProgressPercent(43))
    }

    @Test
    fun omitsProgressWhenTheStageIsMissingOrOutsideTheStory() {
        val pal = CompanionRomFeatures.PAL
        assertNull(pal.storyProgressPercent(null))
        assertNull(pal.storyProgressPercent(-1))
        assertNull(pal.storyProgressPercent(0x8000))
    }
}
