package com.digitaladventure.dw2003.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.digitaladventure.dw2003.R
import com.digitaladventure.dw2003.data.CompanionLanguage
import com.digitaladventure.dw2003.data.GameStateReader
import com.digitaladventure.dw2003.model.PartyPreviewMember
import java.text.NumberFormat

class CompanionHomeView(
    context: Context,
    private val language: CompanionLanguage,
    appVersion: String,
    harmonyVersion: String?,
    discName: String?,
    val inGame: Boolean,
    onPlay: () -> Unit,
    onPickDisc: () -> Unit,
    onSettings: () -> Unit,
    onUpdates: () -> Unit,
    onMemoryCard: () -> Unit,
    onBios: () -> Unit,
    onSupport: () -> Unit
) : LinearLayout(context) {
    private val wide = resources.configuration.screenWidthDp >= 600
    private val compactCards = resources.configuration.screenHeightDp <= 460
    private val saveLine = text("", 14f, MUTED)
    private val percentFormat = NumberFormat.getPercentInstance(language.locale)
    private val teamRow = LinearLayout(context).apply { visibility = View.GONE }
    private val partnerSprites = PartnerSprites(resources)
    private var displayedParty = emptyList<PartyPreviewMember>()
    private val island = IslandView(context)
    private val tamerName = text("", 14f, INK, bold = true).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(14), 0, 0, 0)
        visibility = View.GONE
    }
    private val appStatus = statusLabel()
    private val harmonyStatus = statusLabel()

    init {
        orientation = VERTICAL
        background = HomeDecoration(Decoration.BACKGROUND)
        setPadding(dp(20), dp(12), dp(20), dp(12))
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(View(context).apply { background = HomeDecoration(Decoration.DIGIVICE) },
                LayoutParams(dp(if (wide) 42 else 29), dp(34)).apply { marginEnd = dp(10) })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                val name = "DS Companion"
                addView(title(name, if (wide) 24f else 16f).apply {
                    text = SpannableString("$name v$appVersion").apply {
                        setSpan(RelativeSizeSpan(0.72f), name.length + 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(ForegroundColorSpan(MUTED), name.length + 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                })
                addView(text("Digimon World 2003", 13f, MUTED))
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            if (wide) addView(text(tr("Inicio", "Home"), 14f, CYAN, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(18), 0, dp(18), 0)
                background = plate(0xff16374b.toInt(), CYAN)
            }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(43)).apply { marginEnd = dp(6) })
            addView(action(tr("Ajustes", "Settings"), onSettings))
        }
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        header.layoutParams = (header.layoutParams as LayoutParams).apply { bottomMargin = dp(10) }

        val cards = LinearLayout(context).apply { orientation = if (wide) HORIZONTAL else VERTICAL }
        val updates = panel()
        val game = panel()
        cards.addView(game, if (wide) LayoutParams(0, LayoutParams.MATCH_PARENT, 1.65f)
        else LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        cards.addView(updates, if (wide) LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(10) }
        else LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        addView(ScrollView(context).apply {
            isFillViewport = true
            addView(cards, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        game.addView(banner(tr("Partida actual", "Current game")))
        val preview = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(text(harmonyVersion?.let { "Harmony $it" } ?: discName ?:
                    tr("Selecciona tu juego", "Choose your game"), 19f, INK, bold = true).apply {
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                addView(teamRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5) })
                addView(saveLine.apply { setPadding(0, dp(6), 0, 0) })
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            val artSize = dp(if (wide && !compactCards) 144 else 106)
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(tamerName, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                addView(island, LayoutParams(artSize, artSize))
            }, LayoutParams(artSize, LayoutParams.WRAP_CONTENT))
        }
        val previewHeight = if (compactCards) 124 else 166
        game.addView(preview, if (wide) LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 1f)
        else LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        preview.minimumHeight = dp(if (wide) previewHeight else 120)
        val play = action(
            when {
                inGame -> tr("Volver al juego", "Return to the game")
                discName != null -> tr("Continuar partida", "Continue game")
                else -> tr("Seleccionar BIN", "Select BIN")
            }, if (discName == null && !inGame) onPickDisc else onPlay, primary = true
        )
        game.addView(play, LayoutParams(LayoutParams.MATCH_PARENT, dp(if (compactCards) 46 else 51)))
        if (discName != null) {
            game.addView(action(tr("Cambiar BIN", "Change BIN"), onPickDisc), rowParams(43, 6))
        }

        updates.addView(banner(tr("Actualizaciones", "Updates")))
        val updateRowHeight = if (compactCards) 48 else 54
        updates.addView(versionRow("DS Companion", "v$appVersion", appStatus), rowParams(updateRowHeight, 7))
        updates.addView(versionRow(tr("Parche Harmony", "Harmony patch"), harmonyVersion
            ?: tr("Sin versión identificada", "Version unknown"), harmonyStatus), rowParams(updateRowHeight, 6))
        if (wide) updates.addView(View(context), LayoutParams(1, 0, 1f))
        updates.addView(action(tr("Buscar actualizaciones", "Check for updates"), onUpdates), rowParams(43, 6))

        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            background = plate(0xe9112032.toInt(), 0xff456580.toInt())
            val items = listOf("Memory Card" to onMemoryCard, "BIOS" to onBios, tr("Soporte", "Support") to onSupport)
            val icons = listOf(Decoration.CARD, Decoration.CHIP, Decoration.SUPPORT)
            items.forEachIndexed { i, (label, click) ->
                if (i > 0) addView(View(context).apply { setBackgroundColor(0xff456580.toInt()) },
                    LayoutParams(dp(1), dp(20)))
                addView(action(label, click, icon = icons[i]), LayoutParams(0, dp(43), 1f))
            }
        }, rowParams(43, 9))
        setGamePreview(null, null, null, null, emptyList(), null)
        if (inGame) play.requestFocus()
    }

    fun showUpdateStatus(appCurrent: Boolean, harmonyCurrent: Boolean) {
        appStatus.visibility = if (appCurrent) View.VISIBLE else View.GONE
        harmonyStatus.visibility = if (harmonyCurrent) View.VISIBLE else View.GONE
    }

    private fun statusLabel() = text(tr("Al día", "Up to date"), 12f, CYAN, true).apply {
        visibility = View.GONE
        setPadding(dp(8), 0, 0, 0)
    }

    private fun banner(value: String) = title(value).apply {
        background = HomeDecoration(Decoration.BANNER)
        setPadding(dp(10), dp(3), dp(43), dp(3))
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }

    fun setGamePreview(
        name: String?, location: String?, avatar: Bitmap?, slot: Int?,
        party: List<PartyPreviewMember>, storyPercent: Int?
    ) {
        val detail = if (name == null) tr("Sin partida guardada", "No saved game") else {
            val slotLabel = slot?.let { tr("Ranura $it", "Slot $it") } ?: tr("En juego", "In game")
            val progress = storyPercent?.let { percentFormat.format(it / 100.0) }
            listOfNotNull(slotLabel, location, progress).joinToString(" · ")
        }
        if (tamerName.text != name.orEmpty()) tamerName.text = name.orEmpty()
        tamerName.visibility = if (name.isNullOrBlank()) View.GONE else View.VISIBLE
        if (saveLine.text != detail) saveLine.text = detail
        if (island.avatar !== avatar) {
            island.avatar = avatar
            island.invalidate()
        }
        if (displayedParty == party) return
        displayedParty = party
        teamRow.removeAllViews()
        for ((profile, level) in party) {
            val sprite = partnerSprites[profile] ?: continue
            val icon = ImageView(context).apply {
                contentDescription = GameStateReader.DIGIMON_NAMES.getOrNull(profile)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(BitmapDrawable(resources, sprite).apply { isFilterBitmap = false })
                setPadding(dp(4), dp(3), dp(4), dp(3))
                background = plate(0xff1d324a.toInt(), 0xff41617d.toInt())
            }
            val size = dp(if (wide) 40 else 30)
            val tile = LinearLayout(context).apply {
                orientation = VERTICAL
                addView(icon, LayoutParams(size, size))
                addView(text(level?.let { tr("Nv. $it", "Lv. $it") }.orEmpty(), 10f, CYAN, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(2), 0, 0)
                    contentDescription = level?.let { tr("Nivel $it", "Level $it") }
                }, LayoutParams(size, LayoutParams.WRAP_CONTENT))
            }
            teamRow.addView(tile, LayoutParams(size, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) })
        }
        teamRow.visibility = if (teamRow.childCount > 0) View.VISIBLE else View.GONE
    }

    private fun panel() = LinearLayout(context).apply {
        orientation = VERTICAL
        val inset = dp(if (compactCards) 9 else 12)
        setPadding(inset, inset, inset, inset)
        background = plate(0xff13253a.toInt(), 0xff557c9e.toInt())
    }

    private fun versionRow(name: String, value: String, status: TextView) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(9), 0, dp(9), 0)
        background = plate(0xff1d324a.toInt(), 0xff41617d.toInt())
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(text(name, 14f, INK, bold = true))
            addView(text(value, 13f, MUTED))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(status)
    }

    private fun title(value: String, size: Float = 19f) = text(value, size, CYAN, true).apply {
        typeface = Typeface.create("monospace", Typeface.BOLD)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun action(value: String, click: () -> Unit, primary: Boolean = false, icon: Decoration? = null) = object : Button(context) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (icon != null) {
                val content = paint.measureText(text.toString()) + compoundDrawablePadding +
                    (compoundDrawablesRelative[0]?.bounds?.width() ?: 0)
                val inset = maxOf(dp(3), ((w - content) / 2).toInt())
                setPadding(inset, 0, inset, 0)
            }
        }
    }.apply {
        text = value
        isAllCaps = false
        textSize = if (primary) 18f else if (icon != null && !wide) 12f else 14f
        gravity = Gravity.CENTER
        minWidth = 0
        setPadding(dp(7), 0, dp(7), 0)
        val fill = if (primary) CYAN else 0xff192e44.toInt()
        setTextColor(if (primary) 0xff0b1728.toInt() else INK)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), plate(if (primary) 0xff79f4fa.toInt() else 0xff254a63.toInt(), INK))
            addState(intArrayOf(android.R.attr.state_focused), plate(fill, INK))
            addState(intArrayOf(), if (icon != null) android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
                else plate(fill, if (primary) CYAN else 0xff577896.toInt()))
        }
        icon?.let {
            val size = dp(if (wide) 22 else 16)
            val drawable = HomeDecoration(it).apply { setBounds(0, 0, size, size) }
            compoundDrawablePadding = dp(if (wide) 7 else 4)
            setCompoundDrawablesRelative(drawable, null, null, null)
        }
        setOnClickListener { click() }
    }

    private fun plate(fill: Int, border: Int): Drawable = plate(fill, border, dp(1).toFloat(), dp(7).toFloat())

    private fun rowParams(height: Int, margin: Int) = LayoutParams(LayoutParams.MATCH_PARENT, dp(height)).apply {
        topMargin = dp(margin)
    }
    private fun tr(es: String, en: String) = CompanionUiText.pick(language, es, en)
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    internal enum class Decoration { BACKGROUND, BANNER, DIGIVICE, CARD, CHIP, SUPPORT, MONITOR, GAMEPAD, SETTINGS }

    companion object {
        internal const val CYAN = 0xff6ae7ee.toInt()
        internal const val INK = 0xffeff7ff.toInt()
        internal const val MUTED = 0xffa8bfd6.toInt()

        internal fun plate(fill: Int, border: Int, stroke: Float, cut: Float): Drawable = object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val outline = Path()
            override fun draw(canvas: Canvas) {
                val r = RectF(bounds).apply { inset(stroke, stroke) }
                outline.rewind()
                outline.moveTo(r.left + cut, r.top)
                outline.lineTo(r.right - cut, r.top)
                outline.lineTo(r.right, r.top + cut)
                outline.lineTo(r.right, r.bottom - cut)
                outline.lineTo(r.right - cut, r.bottom)
                outline.lineTo(r.left + cut, r.bottom)
                outline.lineTo(r.left, r.bottom - cut)
                outline.lineTo(r.left, r.top + cut)
                outline.close()
                paint.style = Paint.Style.FILL
                paint.color = fill
                canvas.drawPath(outline, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = stroke
                paint.color = border
                canvas.drawPath(outline, paint)
            }
            override fun setAlpha(alpha: Int) { paint.alpha = alpha }
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
            @Deprecated("Required by Drawable")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }
    }

    internal class HomeDecoration(private val type: Decoration) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0 || h <= 0) return
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            when (type) {
                Decoration.BACKGROUND -> background(canvas, w, h)
                Decoration.BANNER -> banner(canvas, w, h)
                else -> icon(canvas, w, h)
            }
            canvas.restore()
        }

        private fun background(canvas: Canvas, w: Float, h: Float) {
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE // The trace from the previous frame leaves the paint translucent.
            paint.shader = LinearGradient(0f, 0f, w * .65f, h,
                intArrayOf(0xff153047.toInt(), 0xff0b1627.toInt(), 0xff142a42.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = maxOf(1f, w / 1000)
            paint.color = 0x274b799d
            for (i in -9..9) {
                val start = w * .5f + w * i / 22
                canvas.drawLine(start, h * .70f, w * .5f + w * i / 11, h, paint)
            }
            for (i in 0..7) {
                val y = h * (.70f + .30f * i * i / 49)
                canvas.drawLine(0f, y, w, y, paint)
            }
            paint.color = 0x6b699bc0
            canvas.save()
            canvas.scale(w / 100, h / 100)
            paint.strokeWidth = .13f
            trace(canvas, 0f, 15f, 2f, 15f, 3.3f, 13.8f, 32f, 13.8f, 35f, 10.6f, 41f, 10.6f,
                44f, 7.5f, 53f, 7.5f, 56f, 4.3f, 66f, 4.3f, 69f, 1.2f, 79f, 1.2f)
            trace(canvas, 0f, 94f, 7f, 94f, 10f, 90f, 19f, 90f, 23f, 86f, 76f, 86f, 81f, 91f,
                91f, 91f, 94f, 87f, 100f, 87f)
            canvas.restore()
        }

        private fun banner(canvas: Canvas, w: Float, h: Float) {
            paint.style = Paint.Style.FILL
            paint.color = 0xff294660.toInt()
            path.rewind()
            path.moveTo(0f, h * .28f)
            path.lineTo(h * .29f, 0f)
            path.lineTo(w - h * .75f, 0f)
            path.lineTo(w - h * 1.4f, h)
            path.lineTo(0f, h)
            path.close()
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = h * .09f
            paint.color = 0xff4c7393.toInt()
            repeat(3) { i ->
                val x = w - h * (1.18f - i * .24f)
                canvas.drawLine(x, h * .84f, x + h * .37f, h * .22f, paint)
            }
        }

        private fun icon(canvas: Canvas, w: Float, h: Float) {
            val size = minOf(w, h)
            canvas.translate((w - size) / 2, (h - size) / 2)
            canvas.scale(size / 24f, size / 24f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            paint.color = CYAN
            when (type) {
                Decoration.DIGIVICE -> {
                    trace(canvas, 8f, 2f, 16f, 2f, 16f, 4f, 19f, 4f, 19f, 7f, 21f, 7f, 21f, 17f,
                        19f, 17f, 19f, 20f, 16f, 20f, 16f, 22f, 8f, 22f, 8f, 20f, 5f, 20f, 5f, 17f,
                        3f, 17f, 3f, 7f, 5f, 7f, 5f, 4f, 8f, 4f, 8f, 2f)
                    canvas.drawRect(1f, 9f, 3f, 15f, paint)
                    canvas.drawRect(21f, 9f, 23f, 15f, paint)
                    paint.style = Paint.Style.FILL
                    canvas.drawRect(8f, 8f, 16f, 16f, paint)
                }
                Decoration.CARD -> {
                    trace(canvas, 4f, 22f, 4f, 7f, 9f, 2f, 21f, 2f, 21f, 22f, 4f, 22f)
                    for (x in 9..18 step 3) canvas.drawLine(x.toFloat(), 5f, x.toFloat(), 8f, paint)
                }
                Decoration.CHIP -> {
                    canvas.drawRect(5f, 5f, 19f, 19f, paint)
                    canvas.drawRect(8f, 8f, 16f, 16f, paint)
                    for (p in 7..17 step 5) {
                        val n = p.toFloat()
                        canvas.drawLine(n, 1f, n, 5f, paint)
                        canvas.drawLine(n, 19f, n, 23f, paint)
                        canvas.drawLine(1f, n, 5f, n, paint)
                        canvas.drawLine(19f, n, 23f, n, paint)
                    }
                }
                Decoration.SUPPORT -> {
                    canvas.drawCircle(12f, 12f, 10f, paint)
                    canvas.drawCircle(12f, 12f, 4.5f, paint)
                    for (i in 0..3) {
                        canvas.save()
                        canvas.rotate(i * 90f, 12f, 12f)
                        canvas.drawLine(5f, 5f, 9f, 9f, paint)
                        canvas.restore()
                    }
                }
                Decoration.MONITOR -> {
                    canvas.drawRoundRect(2f, 3f, 22f, 17f, 2f, 2f, paint)
                    canvas.drawLine(12f, 17f, 12f, 21f, paint)
                    canvas.drawLine(7f, 21f, 17f, 21f, paint)
                }
                Decoration.GAMEPAD -> {
                    canvas.drawRoundRect(2f, 5f, 22f, 19f, 5f, 5f, paint)
                    canvas.drawLine(6f, 12f, 11f, 12f, paint)
                    canvas.drawLine(8.5f, 9.5f, 8.5f, 14.5f, paint)
                    canvas.drawCircle(15f, 12f, 1f, paint)
                    canvas.drawCircle(18f, 9f, 1f, paint)
                }
                Decoration.SETTINGS -> {
                    for (i in 0..2) {
                        val y = 5f + i * 7f
                        val x = if (i == 1) 15f else 8f
                        canvas.drawLine(2f, y, x - 2.5f, y, paint)
                        canvas.drawCircle(x, y, 2.5f, paint)
                        canvas.drawLine(x + 2.5f, y, 22f, y, paint)
                    }
                }
                else -> Unit
            }
        }

        private fun trace(canvas: Canvas, vararg points: Float) {
            path.rewind()
            path.moveTo(points[0], points[1])
            for (i in 2 until points.size step 2) path.lineTo(points[i], points[i + 1])
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Required by Drawable")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private class IslandView(context: Context) : View(context) {
        private val art = BitmapFactory.decodeResource(resources, R.drawable.home_digital_island,
            BitmapFactory.Options().apply { inSampleSize = 2 })
        private val paint = Paint()
        var avatar: Bitmap? = null
        override fun onDraw(canvas: Canvas) {
            val size = minOf(width, height).toFloat()
            val x = (width - size) / 2
            val y = (height - size) / 2
            paint.isFilterBitmap = true
            canvas.drawBitmap(art, null, RectF(x, y, x + size, y + size), paint)
            avatar?.let { sprite ->
                val center = x + size * .55f
                val feet = y + size * .43f
                val tall = size * .40f
                val halfWidth = tall * sprite.width / sprite.height / 2
                paint.isFilterBitmap = false
                canvas.drawBitmap(sprite, null, RectF(center - halfWidth, feet - tall,
                    center + halfWidth, feet), paint)
            }
        }
    }

}
