package com.digitaladventure.dw2003.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.digitaladventure.dw2003.data.CompanionLanguage
import com.digitaladventure.dw2003.ui.CompanionHomeView.Companion.CYAN
import com.digitaladventure.dw2003.ui.CompanionHomeView.Companion.INK
import com.digitaladventure.dw2003.ui.CompanionHomeView.Companion.MUTED
import com.digitaladventure.dw2003.ui.CompanionHomeView.Decoration
import com.digitaladventure.dw2003.ui.CompanionHomeView.HomeDecoration

class CompanionSettingsView(
    context: Context,
    private val language: CompanionLanguage,
    initialSection: Section,
    private val onSectionChanged: (Section) -> Unit,
    onHome: () -> Unit,
    private val populate: CompanionSettingsView.(Section) -> Unit
) : LinearLayout(context) {
    enum class Section { DISPLAY, GAME, APP }

    private val wide = resources.configuration.screenWidthDp >= 600
    private val page = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(12))
    }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val tabs = mutableMapOf<Section, Button>()

    init {
        orientation = VERTICAL
        background = HomeDecoration(Decoration.BACKGROUND)
        setPadding(dp(16), dp(10), dp(16), dp(12))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(View(context).apply { background = HomeDecoration(Decoration.DIGIVICE) },
                LayoutParams(dp(if (wide) 42 else 29), dp(34)).apply { marginEnd = dp(10) })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(label("DS Companion", if (wide) 24f else 18f, CYAN, true).apply {
                    typeface = Typeface.MONOSPACE
                })
                addView(label("Digimon World 2003", 12f, MUTED))
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(button(tr("Inicio", "Home"), onHome))
            if (wide) addView(label(tr("Ajustes", "Settings"), 14f, CYAN, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
                background = plate(true)
            }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(42)).apply { marginStart = dp(6) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val body = LinearLayout(context).apply { orientation = if (wide) HORIZONTAL else VERTICAL }
        val nav = LinearLayout(context).apply {
            orientation = if (wide) VERTICAL else HORIZONTAL
            for (section in Section.entries) {
                val tab = button(sectionLabel(section), { show(section) })
                if (wide) {
                    val icon = when (section) {
                        Section.DISPLAY -> Decoration.MONITOR
                        Section.GAME -> Decoration.GAMEPAD
                        Section.APP -> Decoration.SETTINGS
                    }
                    tab.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    tab.compoundDrawablePadding = dp(7)
                    tab.setCompoundDrawablesRelative(HomeDecoration(icon).apply {
                        setBounds(0, 0, dp(17), dp(17))
                    }, null, null, null)
                }
                tabs[section] = tab
                addView(tab, if (wide) LayoutParams(LayoutParams.MATCH_PARENT, dp(42)).apply { bottomMargin = dp(5) }
                else LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(3) })
            }
        }
        body.addView(nav, if (wide) LayoutParams(dp(150), LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) }
        else LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) })
        scroll.background = angular(0xff14263b.toInt(), 0xff537695.toInt())
        body.addView(scroll, if (wide) LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        else LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        show(initialSection)
    }

    private fun show(section: Section) {
        onSectionChanged(section)
        tabs.forEach { (key, tab) ->
            tab.isSelected = key == section
            tab.background = controlBackground(tab.isSelected)
            tab.setTextColor(if (tab.isSelected) CYAN else INK)
        }
        page.removeAllViews()
        page.addView(label(sectionLabel(section), 18f, CYAN, true).apply {
            typeface = Typeface.create("monospace", Typeface.BOLD)
            background = HomeDecoration(Decoration.BANNER)
            setPadding(dp(9), dp(3), dp(42), dp(3))
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        populate(section)
        scroll.scrollTo(0, 0)
    }

    fun choice(title: String, detail: String, value: String, onClick: () -> Unit) {
        row(title, detail, button("$value  ▾", onClick).apply {
            contentDescription = "$title, $value"
            maxWidth = dp(220)
        })
    }

    fun toggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val switch = Switch(context).apply {
            isChecked = checked
            contentDescription = title
            thumbTintList = ColorStateList.valueOf(CYAN)
            minHeight = dp(44)
            setOnCheckedChangeListener { _, enabled -> onChange(enabled) }
        }
        row(title, detail, switch)
    }

    fun action(title: String, detail: String = "", enabled: Boolean = true, onClick: () -> Unit) {
        val action = button(title, onClick).apply {
            isEnabled = enabled
            alpha = if (enabled) 1f else .55f
        }
        page.addView(action, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        if (detail.isNotEmpty()) note(detail)
    }

    fun note(text: String) {
        page.addView(label(text, 11f, MUTED).apply { setPadding(dp(5), dp(6), dp(5), dp(3)) })
    }

    private fun row(title: String, detail: String, control: View) {
        page.addView(LinearLayout(context).apply {
            orientation = if (wide) HORIZONTAL else VERTICAL
            gravity = if (wide) Gravity.CENTER_VERTICAL else Gravity.START
            setPadding(0, dp(5), 0, dp(5))
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(label(title, 14f, INK, true))
                addView(label(detail, 12f, MUTED))
            }, if (wide) LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) }
            else LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(control, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        page.addView(View(context).apply { setBackgroundColor(0xff33536e.toInt()) }, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun sectionLabel(section: Section) = when (section) {
        Section.DISPLAY -> tr("Pantalla", "Display")
        Section.GAME -> tr("Juego", "Game")
        Section.APP -> tr("Aplicación", "Application")
    }

    private fun button(value: String, click: () -> Unit) = Button(context).apply {
        text = value
        isAllCaps = false
        textSize = 13f
        setTextColor(INK)
        minWidth = 0
        minHeight = dp(42)
        minimumHeight = dp(42)
        setPadding(dp(10), dp(2), dp(10), dp(2))
        gravity = Gravity.CENTER
        background = controlBackground(false)
        setOnClickListener { click() }
    }

    private fun controlBackground(selected: Boolean) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), angular(0xff254a63.toInt(), INK))
        addState(intArrayOf(android.R.attr.state_focused), angular(0xff203d55.toInt(), INK))
        addState(intArrayOf(), plate(selected))
    }

    private fun plate(selected: Boolean) = if (selected) angular(0xff203d55.toInt(), CYAN)
    else angular(0xff162c42.toInt(), 0xff466787.toInt())

    private fun angular(fill: Int, border: Int): Drawable = CompanionHomeView.plate(fill, border, dp(1).toFloat(), dp(6).toFloat())

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        textLocale = language.locale
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun tr(es: String, en: String) = CompanionUiText.pick(language, es, en)
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
}
