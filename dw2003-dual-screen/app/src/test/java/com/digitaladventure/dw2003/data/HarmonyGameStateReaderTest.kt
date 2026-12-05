package com.digitaladventure.dw2003.data

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HarmonyGameStateReaderTest {
    private val catalog = HarmonyCatalog(File("src/main/assets/harmony/catalog-v50.json").readText())

    private fun put(bytes: ByteArray, offset: Int, value: Int, length: Int = 2) {
        repeat(length) { bytes[offset + it] = (value ushr (it * 8)).toByte() }
    }
    private fun main(): ByteArray = ByteArray(GameStateReader.MAIN_LENGTH).also {
        put(it, GameStateReader.AREA - GameStateReader.MAIN_BASE, 0x0200)
        put(it, GameStateReader.MAP_ID - GameStateReader.MAIN_BASE, 0x0200)
        GameStateReader.ACTIVE_PARTY.forEachIndexed { i, at -> put(it, at - GameStateReader.MAIN_BASE, if (i == 0) 8 else -1, 4) }
        // Deliberately invalid adjacent story bytes: they are NOT member eight.
        put(it, GameStateReader.STATS - GameStateReader.MAIN_BASE + 8 * GameStateReader.PROFILE_STRIDE + 0x1C, 99)
    }
    private fun extra(): ByteArray = ByteArray(HarmonyCatalog.RECORD_LENGTH).also {
        put(it, 4, 11, 4)
        put(it, 12 + 0x1C, 20)
        put(it, 12 + 0x20, 400)
        put(it, 12 + 0x22, 500)
        put(it, 12 + 0x24, 80)
        put(it, 12 + 0x26, 100)
    }

    @Test fun readsNinthPartnerFromItsSeparateRecordOnlyInVerifiedHarmony() {
        val main = main()
        val extra = extra()
        val snapshot = GameStateReader(catalog).parse(main, 0, null, harmonyActive = true, harmonyPartner = extra)
        val partner = snapshot.party.single()
        assertEquals(8, partner.profileId)
        assertEquals("Terriermon", partner.name)
        assertEquals(20, partner.level)
        assertEquals(400, partner.currentHp)
        assertEquals("Petit Twister", partner.activeSkills.single().name)
        assertEquals(ExperienceTable.nextLevel(3, 20), partner.nextLevelExperience)
        assertTrue(snapshot.supportsHarmony)
        assertTrue(GameStateReader(catalog).parse(main, 0, null, harmonyPartner = extra).party.isEmpty())
        assertTrue(GameStateReader(catalog).parse(main, 0, null, harmonyActive = true).party.isEmpty())
        extra[4] = 0
        assertTrue(GameStateReader(catalog).parse(main, 0, null, harmonyActive = true, harmonyPartner = extra).party.isEmpty())
    }

    @Test fun recognizesD6MarkerAndShowsOnlyActuallyLearnedNewTechniques() {
        val extra = extra()
        put(extra, 8, 0x6101)
        val entry = 12 + GameStateReader.DIGIEVOLUTION_OFFSET
        put(extra, entry, 0x6101)
        extra[entry + 2] = 10
        extra[entry + 3] = 0xD6.toByte()
        put(extra, entry + 8, 132)
        put(extra, entry + 10, 131 or 0x2000)
        val secondEntry = entry + GameStateReader.DIGIEVOLUTION_STRIDE
        put(extra, secondEntry, 0x6102)
        extra[secondEntry + 2] = 5
        val slots = 12 + GameStateReader.DIGIEVOLUTION_SLOTS_OFFSET
        put(extra, slots, 0x6102)
        put(extra, slots + 2, 0x6101)
        put(extra, slots + 4, 0x6101)
        val partner = GameStateReader(catalog).parse(main(), 0, null,
            harmonyActive = true, harmonyPartner = extra).party.single()
        assertEquals("Gargomon", partner.activeDigievolutionName)
        assertEquals(10, partner.activeDigievolutionLevel)
        assertEquals(listOf(0, 0x6101, 0x6102), partner.displayedForms.map { it.id })
        assertEquals(listOf(0x6102, 0x6101), partner.equippedForms.map { it.id })
        assertEquals(listOf(false, true), partner.equippedForms.map { it.active })
        assertEquals(listOf("Wing Buster", "Bug Buster"), partner.activeSkills.map { it.name })
        assertFalse(partner.activeSkills.any { it.name == "Gargo Laser" })
        assertTrue(partner.equippedForms.last().details!!.contains("Gargo Laser"))
    }

    @Test fun addsActiveEvolutionBonusesWithoutApplyingRookieStatsTwice() {
        val resident = ByteArray(176)
        put(resident, 0, 0x6102)
        put(resident, 88, 0x6101)
        put(resident, 88 + 4, 32)
        put(resident, 88 + 14 + 5 * 2, 60)
        val bonuses = catalog.readBonuses { address, size ->
            if (address == 0xBE3F8) resident else ByteArray(size)
        }
        val ram = extra()
        put(ram, 12 + 0x2A, 56)
        put(ram, 12 + 0x34 + 5 * 2, 120)
        put(ram, 8, 0x6101)
        val reader = GameStateReader(catalog)
        val gargomon = reader.parse(main(), 0, null, harmonyActive = true, harmonyPartner = ram,
            harmonyBonuses = bonuses).party.single()
        assertEquals(88, gargomon.totalDefense)
        assertEquals(180, gargomon.totalResistances[5])
        put(ram, 8, 0x6100)
        val terriermon = reader.parse(main(), 0, null, harmonyActive = true, harmonyPartner = ram,
            harmonyBonuses = bonuses).party.single()
        assertEquals(56, terriermon.totalDefense)
        assertEquals(120, terriermon.totalResistances[5])
    }

    @Test fun balanceTrialUsesTheNewTechniqueAndCostsWhileThePublicCatalogDoesNot() {
        val trial = HarmonyCatalog(File("src/main/assets/harmony/catalog-v50.json").readText(), terriermonTrial = true)
        assertEquals(132, catalog.profile(0x6101)!!.skills.first().id)
        assertEquals(200, trial.profile(0x6101)!!.skills.first().id)
        assertEquals(42, trial.technique(0x6101, 200, 0, emptyList(), true)?.mp)
        assertEquals(55, trial.technique(0x6102, 50, 0, emptyList(), true)?.mp)
        assertEquals(135, trial.technique(0x602e, 98, 0, emptyList(), true)?.mp)
        assertEquals(180, catalog.technique(0x602e, 98, 0, emptyList(), true)?.mp)
        assertTrue(trial.details(8, 0x6102, true)!!.contains("Especial de Máquina"))
    }

    @Test fun selectsTheTrialCatalogWithTheActualModifiedRookieProfile() {
        val json = File("src/main/assets/harmony/catalog-v50.json").readText()
        val metadata = JSONObject(json)
        fun bytes(key: String) = metadata.getString(key).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val hook = bytes("hook")
        val public = bytes("profileFingerprint")
        val trial = public.copyOf().apply {
            listOf(32, 56, 57, 38, 22, 1, 100, 110, 90, 120, 65, 120, 95)
                .forEachIndexed { i, value -> put(this, 2 + i * 2, value) }
            byteArrayOf(175.toByte(), 175.toByte(), 95, 65, 2, 5, 5, 4, 2, 4, 3, 4, 3, 5, 1, 5, 3)
                .copyInto(this, 0x3f)
        }
        fun matches(selected: HarmonyCatalog, profile: ByteArray) = selected.matches { address, length ->
            when (address) {
                metadata.getInt("hookOffset") -> hook
                metadata.getInt("profileOffset") -> profile
                else -> ByteArray(length)
            }
        }
        val trialCatalog = HarmonyCatalog(json, terriermonTrial = true)
        assertTrue(matches(catalog, public))
        assertFalse(matches(catalog, trial))
        assertTrue(matches(trialCatalog, trial))
        assertFalse(matches(trialCatalog, public))
    }
}
