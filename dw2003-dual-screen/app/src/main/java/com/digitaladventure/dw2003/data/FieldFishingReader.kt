package com.digitaladventure.dw2003.data

/** Reads the player actor registered by FIELDSTG. The gauge action (0x48) owns the fishing sequence. */
internal class FieldFishingReader(features: CompanionRomFeatures) {
    private val usa = features.ramBase == CompanionRomFeatures.USA_RAM_BASE
    private val registryAddress = if (usa) 0x4ADB8 else 0x4B610
    private val fieldBusyAddress = if (usa) 0x9910C else 0x99DD8
    private var playerIndex = -1

    fun isFishing(read: (Int, Int) -> ByteArray): Boolean {
        if (GameStateReader.u32(read(fieldBusyAddress, 4), 0) != 1L) return false
        val registry = read(registryAddress, 100 * 4)
        fun playerSubstate(index: Int): Long? {
            val address = GameStateReader.u32(registry, index * 4)
            if (address !in 0x80010000L..0x801FFFEC || address and 3L != 0L) return null
            val actor = read((address and 0x1FFFFF).toInt(), 0x14)
            if (GameStateReader.u32(actor, 0) != 5L || GameStateReader.u32(actor, 8) != 0L ||
                GameStateReader.u32(actor, 0xC) != 1L) return null
            return GameStateReader.u32(actor, 0x10)
        }

        if (playerIndex >= 0) playerSubstate(playerIndex)?.let { return it == 0x48L }
        for (index in 0 until 100) {
            val substate = playerSubstate(index) ?: continue
            playerIndex = index
            return substate == 0x48L
        }
        playerIndex = -1
        return false
    }
}
