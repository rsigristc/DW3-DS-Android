package com.digitaladventure.dw2003.model

import com.digitaladventure.dw2003.data.ExperienceTable
import com.digitaladventure.dw2003.data.EquipmentBonuses
import com.digitaladventure.dw2003.data.EquipmentCatalog
import com.digitaladventure.dw2003.data.EquipmentInfo
import com.digitaladventure.dw2003.data.TechniqueCatalog
import com.digitaladventure.dw2003.data.DigievolutionCatalog
import com.digitaladventure.dw2003.data.TechniqueInfo
import com.digitaladventure.dw2003.data.StatusResistanceCatalog

data class DigievolutionForm(
    val id: Int,
    val name: String,
    val level: Int,
    val active: Boolean,
    val details: String? = null
)

data class HarmonyMemberData(
    val activeFormName: String,
    val activeSkills: List<TechniqueInfo>,
    val statusResistances: List<Int>,
    val details: String? = null,
    val formBonuses: DigievolutionBonuses? = null
)

data class DigievolutionBonuses(val parameters: List<Int>, val resistances: List<Int>)

data class DigimonState(
    val profileId: Int,
    val name: String,
    val level: Int,
    val experience: Long,
    val trainingPoints: Int,
    val currentHp: Int,
    val maxHp: Int,
    val currentMp: Int,
    val maxMp: Int,
    val strength: Int,
    val defense: Int,
    val spirit: Int,
    val wisdom: Int,
    val speed: Int,
    val charisma: Int,
    val tolerances: List<Int>,
    val equipmentIds: List<Int>,
    val activeDigievolutionId: Int = 0,
    val activeDigievolutionLevel: Int = 1,
    val unlockedForms: List<DigievolutionForm> = emptyList(),
    val harmonyData: HarmonyMemberData? = null,
    val equippedForms: List<DigievolutionForm> = emptyList()
) {
    val hpFraction: Float get() = ratio(currentHp, maxHp)
    val mpFraction: Float get() = ratio(currentMp, maxMp)
    val nextLevelExperience: Long? get() = ExperienceTable.nextLevel(profileId, level)
    val experienceRemaining: Long get() = (nextLevelExperience?.minus(experience) ?: 0L).coerceAtLeast(0L)
    val experienceFraction: Float get() = ExperienceTable.progress(profileId, level, experience)
    val isRookieForm: Boolean
        get() = activeDigievolutionId == 0 || activeDigievolutionId == 0xFFFF || (profileId == 8 && activeDigievolutionId == 0x6100)
    val activeDigievolutionName: String
        get() = harmonyData?.activeFormName ?: if (isRookieForm) name else DigievolutionCatalog.name(activeDigievolutionId) ?: "Forma $activeDigievolutionId"
    val displayedForms: List<DigievolutionForm>
        get() = unlockedForms.ifEmpty {
            listOf(DigievolutionForm(0, name, level, isRookieForm))
        }
    val activeSkills: List<TechniqueInfo>
        get() = harmonyData?.activeSkills ?: if (activeDigievolutionId == 0 || activeDigievolutionId == 0xFFFF || (profileId == 8 && activeDigievolutionId == 0x6100)) {
            listOfNotNull(TechniqueCatalog.signatureInfo(profileId))
        } else {
            DigievolutionCatalog.techniques(activeDigievolutionId, activeDigievolutionLevel)
        }
    val equippedItems: List<EquipmentInfo?> get() = equipmentIds.map(EquipmentCatalog::get)
    val equipmentBonuses: EquipmentBonuses get() = EquipmentBonuses.of(equippedItems)
    private fun formParameter(index: Int): Int = harmonyData?.formBonuses?.parameters?.getOrNull(index) ?: 0
    val totalStrength: Int get() = strength + equipmentBonuses.strength + formParameter(0)
    val totalDefense: Int get() = defense + equipmentBonuses.defense + formParameter(1)
    val totalSpirit: Int get() = spirit + equipmentBonuses.spirit + formParameter(2)
    val totalWisdom: Int get() = wisdom + equipmentBonuses.wisdom + formParameter(3)
    val totalSpeed: Int get() = speed + equipmentBonuses.speed + formParameter(4)
    val totalCharisma: Int get() = charisma + equipmentBonuses.charisma + formParameter(5)
    val parameterBonuses: List<Int> get() = listOf(totalStrength - strength, totalDefense - defense,
        totalSpirit - spirit, totalWisdom - wisdom, totalSpeed - speed, totalCharisma - charisma)

    fun resistanceBonus(index: Int): Int = equipmentBonuses.resistance(index) +
        (harmonyData?.formBonuses?.resistances?.getOrNull(index) ?: 0)

    val totalResistances: List<Int>
        get() = List(7) { index ->
            (tolerances.getOrNull(index) ?: 0) + resistanceBonus(index)
        }
    val statusResistances: List<Int>
        get() = harmonyData?.statusResistances ?: StatusResistanceCatalog.forPartner(profileId, activeDigievolutionId)

    private fun ratio(value: Int, maximum: Int): Float =
        if (maximum <= 0) 0f else (value.toFloat() / maximum).coerceIn(0f, 1f)
}
