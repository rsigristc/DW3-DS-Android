package com.digitaladventure.dw2003.data

import com.digitaladventure.dw2003.model.DigievolutionBonuses
import org.json.JSONObject

/** Disc-specific factual data, generated from Harmony's real MIPS routines. */
class HarmonyCatalog(json: String, private val terriermonTrial: Boolean = false) {
    data class Skill(
        val id: Int, val name: String, val nameEs: String, val level: Int,
        val mastery: Int?, val power: Int, val signature: Boolean, val costs: List<Int>
    )
    data class Condition(val kind: Int, val id: Int, val value: Int)
    data class Profile(
        val id: Int, val name: String, val skills: List<Skill>, val status: List<Int>,
        val rules: Map<Int, List<Condition>>, val costPercent: Int
    )

    private val root = JSONObject(json)
    val revision: String = if (terriermonTrial) "Harmony · Terriermon balance" else root.getString("revision")
    val ninthPartner: Boolean = root.optBoolean("ninthPartner", true)
    private val hookOffset = root.getInt("hookOffset")
    private val hook = hex(root.getString("hook"))
    private val profileOffset = root.getInt("profileOffset")
    private val fingerprint = hex(if (terriermonTrial) TRIAL_PROFILE_FINGERPRINT else root.getString("profileFingerprint"))
    val profiles: List<Profile> = root.getJSONArray("profiles").let { array ->
        List(array.length()) { index ->
            val p = array.getJSONObject(index)
            val skills = p.getJSONArray("skills")
            val rules = p.getJSONObject("rules")
            Profile(p.getInt("id"), p.getString("name"), List(skills.length()) { n ->
                val s = skills.getJSONObject(n)
                val skill = Skill(s.getInt("id"), s.getString("name"), s.getString("nameEs"),
                    s.getInt("level"), if (s.isNull("mastery")) null else s.getInt("mastery"),
                    s.getInt("power"), s.getBoolean("signature"),
                    s.getJSONArray("costs").let { c -> List(c.length()) { c.getInt(it) } })
                trialSkill(skill, p.getInt("id"), p.getInt("costPercent"))
            }, p.getJSONArray("status").let { s -> List(s.length()) { s.getInt(it) } },
                rules.keys().asSequence().associate { key ->
                    val conditions = rules.getJSONArray(key)
                    key.toInt() to List(conditions.length()) { n ->
                        val c = conditions.getJSONArray(n)
                        Condition(c.getInt(0), c.getInt(1), c.getInt(2))
                    }
                }, p.getInt("costPercent"))
        }
    }
    private val byId = profiles.associateBy { it.id }
    private val skillsById = root.getJSONArray("techniques").let { array ->
        List(array.length()) { index ->
            val s = array.getJSONObject(index)
            val skill = Skill(s.getInt("id"), s.getString("name"), s.getString("nameEs"), 1, null,
                s.getInt("power"), false,
                s.getJSONArray("costs").let { c -> List(c.length()) { c.getInt(it) } })
            trialSkill(skill, form = 0, costPercent = 100)
        }.associateBy { it.id }
    }

    fun matches(read: (Int, Int) -> ByteArray): Boolean =
        read(hookOffset, hook.size).contentEquals(hook) &&
            read(profileOffset, fingerprint.size).contentEquals(fingerprint)

    fun readBonuses(read: (Int, Int) -> ByteArray): Map<Int, DigievolutionBonuses> = buildMap {
        fun addTable(offset: Int, count: Int, firstId: Int) {
            val table = read(offset, count * PROFILE_SIZE)
            if (table.size != count * PROFILE_SIZE || GameStateReader.u16(table, 0) != firstId) return
            repeat(count) { index ->
                val at = index * PROFILE_SIZE
                val id = GameStateReader.u16(table, at)
                if (id in byId && id !in ROOKIE_IDS) {
                    val stats = List(6) { GameStateReader.u16(table, at + 2 + it * 2) }
                    val resistances = List(7) { GameStateReader.u16(table, at + 14 + it * 2) }
                    put(id, DigievolutionBonuses(stats, resistances))
                }
            }
        }
        addTable(0x3EF5C, 52, 383)
        addTable(0xAE710, 60, 0x6001)
        if (ninthPartner) addTable(0xBE3F8, 2, 0x6102)
    }

    private fun trialSkill(skill: Skill, form: Int, costPercent: Int): Skill {
        if (!terriermonTrial) return skill
        return when {
            form == 0x6101 && skill.id == 132 -> skill.copy(id = 200, name = "Double Guard", nameEs = "Double Guard",
                power = 0, costs = trialCosts(42, costPercent))
            skill.id == 50 -> skill.copy(costs = trialCosts(55, costPercent))
            skill.id == 98 -> skill.copy(costs = trialCosts(150, costPercent))
            else -> skill
        }
    }

    private fun trialCosts(mp: Int, costPercent: Int): List<Int> = List(18) { index ->
        val ring = (index / 3) % 3
        val secondRing = index % 3
        val base = mp - 5 * if (secondRing != 0) secondRing else ring
        val loaded = if (index >= 9) base + (base / 5).coerceAtLeast(1) else base
        (loaded * costPercent + 99) / 100
    }

    fun profile(id: Int): Profile? = byId[id]
    fun rookieId(member: Int): Int? = ROOKIE_IDS.getOrNull(member)
    fun routes(member: Int): List<Profile> = profiles.filter { member in it.rules }

    fun validPartner(record: ByteArray?): Boolean = ninthPartner && record != null && record.size == RECORD_LENGTH &&
        GameStateReader.u32(record, 4) == 11L

    fun technique(formId: Int, id: Int, flags: Int, equipment: List<Int>, spanish: Boolean): TechniqueInfo? {
        val skill = byId[formId]?.skills?.firstOrNull { it.id == id } ?: skillsById[id] ?: return null
        val first = ringIndex(equipment.getOrNull(4))
        val second = ringIndex(equipment.getOrNull(5))
        val loaded = if (flags and 0x4000 != 0) 9 else 0
        val index = loaded + first * 3 + second
        val cost = byId[formId]?.skills?.firstOrNull { it.id == id }?.costs?.getOrNull(index)
            ?: skillsById[id]?.costs?.getOrNull(index)?.let {
                (it * (byId[formId]?.costPercent ?: 100) + 99) / 100
            }
        return TechniqueInfo(skillName(skill, spanish), cost, skill.level.coerceAtLeast(1), skill.power)
    }

    fun details(member: Int, formId: Int, spanish: Boolean): String? {
        val p = byId[formId] ?: return null
        val requirements = p.rules[member]
        return buildString {
            append(revision).append("\n\n")
            if (requirements != null) {
                append(if (spanish) "REQUISITOS\n" else "REQUIREMENTS\n")
                requirements.forEach { append("• ").append(conditionText(it, spanish)).append('\n') }
                append('\n')
            }
            append(if (spanish) "TÉCNICAS (MP sin accesorios)\n" else "TECHNIQUES (MP without accessories)\n")
            p.skills.forEach { skill ->
                append("• ").append(skillName(skill, spanish))
                append(" · DV ").append(skill.level.coerceAtLeast(1))
                append(" · MP ").append(skill.costs.first())
                append(if (spanish) " · Poder " else " · Power ").append(skill.power)
                if (terriermonTrial && skill.id in TERRIERMON_SPECIALS) {
                    append(if (spanish) " · Especial de " else " · Special · ")
                    append(if (skill.id == 12) (if (spanish) "Viento" else "Wind")
                        else (if (spanish) "Máquina" else "Machine"))
                }
                skill.mastery?.let { append(if (spanish) " · Dominio DV " else " · Mastery DV ").append(it) }
                if (skill.signature) append(if (spanish) " · Propia" else " · Signature")
                append('\n')
            }
        }
    }

    fun requirementSummary(profile: Profile, member: Int, spanish: Boolean): String? =
        profile.rules[member]?.firstOrNull()?.let { conditionText(it, spanish) }

    private fun conditionText(c: Condition, spanish: Boolean): String {
        val owner = when {
            c.kind in 24..31 -> c.kind - 24
            c.kind >= 40 -> 8
            c.kind >= 36 -> 4
            c.kind >= 32 -> 1
            c.kind >= 20 -> 2
            c.kind >= 16 -> 0
            c.kind >= 12 -> 5
            c.kind >= 8 -> 7
            c.kind >= 4 -> 6
            else -> 3
        }
        val ownerName = rookieId(owner)?.let { byId[it]?.name }.orEmpty()
        if (c.kind in 24..31 || c.kind % 4 == 1) {
            return "$ownerName: ${byId[c.id]?.name ?: c.id} DV ${c.value}"
        }
        if (c.kind % 4 == 2) return "$ownerName: ${byId[c.id]?.name ?: c.id} EXP ${c.value}"
        if (c.kind % 4 == 3) return if (spanish) "Avance de historia requerido" else "Story progress required"
        val labels = if (spanish) STAT_ES else STAT_EN
        return "$ownerName: ${labels.getOrElse(c.id) { if (spanish) "Parámetro" else "Stat" }} ${c.value}"
    }

    private fun skillName(s: Skill, spanish: Boolean): String =
        (if (spanish) s.nameEs else s.name).takeIf { it.isNotBlank() && it != "a" }
            ?: (if (spanish) "Técnica #${s.id}" else "Technique #${s.id}")

    private fun ringIndex(id: Int?): Int = when (id) { 0x143 -> 1; 0x144 -> 2; else -> 0 }
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        fun loadAll(assets: android.content.res.AssetManager): List<HarmonyCatalog> {
            fun read(file: String) = assets.open("harmony/$file").bufferedReader().use { it.readText() }
            val v50 = read("catalog-v50.json")
            return listOf(HarmonyCatalog(v50, terriermonTrial = true), HarmonyCatalog(v50), HarmonyCatalog(read("catalog-beta15.json")))
        }

        const val PARTNER_OFFSET = 0xB1400
        const val RECORD_LENGTH = 0x3DC
        private const val PROFILE_SIZE = 88
        // Complete H9_profile from the trial disc, whose rookie stats replace the public fingerprint.
        private const val TRIAL_PROFILE_FINGERPRINT =
            "006120003800390026001600010064006e005a007800410078005f000400000000000000000000000c000000" +
                "32141e141e0000000000000000000000640009afaf5f41020505040204030403050105030c182b2f2dfb0200"
        private val TERRIERMON_SPECIALS = setOf(12, 44, 50, 98)
        private val ROOKIE_IDS = listOf(383, 385, 384, 3, 145, 366, 373, 31, 0x6100)
        private val STAT_ES = listOf("NV", "TP", "HP", "HP máx.", "MP", "MP máx.", "FUE", "DEF", "ESP", "SAB", "VEL", "CAR", "Fuego", "Agua", "Hielo", "Viento", "Rayo", "Oscuridad", "Máquina")
        private val STAT_EN = listOf("LV", "TP", "HP", "Max HP", "MP", "Max MP", "STR", "DEF", "SPR", "WIS", "SPD", "CHA", "Fire", "Water", "Ice", "Wind", "Thunder", "Dark", "Machine")
    }
}
