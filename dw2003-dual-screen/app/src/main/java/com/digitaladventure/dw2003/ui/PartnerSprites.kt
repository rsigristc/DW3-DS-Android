package com.digitaladventure.dw2003.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.digitaladventure.dw2003.R

internal class PartnerSprites(private val resources: Resources) {
    private val sprites = mutableMapOf<Int, Bitmap>()

    operator fun get(profile: Int): Bitmap? {
        val sprite = DRAWABLES.getOrNull(profile) ?: return null
        return sprites.getOrPut(profile) { transparentSprite(resources, sprite) }
    }

    companion object {
        private val DRAWABLES = intArrayOf(
            R.drawable.digimon_kotemon, R.drawable.digimon_kumamon, R.drawable.digimon_monmon,
            R.drawable.digimon_agumon, R.drawable.digimon_veemon, R.drawable.digimon_guilmon,
            R.drawable.digimon_renamon, R.drawable.digimon_patamon, R.drawable.digimon_terriermon
        )

        fun transparentSprite(resources: Resources, resourceId: Int): Bitmap {
            val source = BitmapFactory.decodeResource(resources, resourceId).copy(Bitmap.Config.ARGB_8888, true)
            val pixels = IntArray(source.width * source.height)
            source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            val masked = TransparencyMask.clearEdgeConnectedWhite(pixels, source.width, source.height)
            source.setPixels(masked, 0, source.width, 0, 0, source.width, source.height)
            return source
        }
    }
}
