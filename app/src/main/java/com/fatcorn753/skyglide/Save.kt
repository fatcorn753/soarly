package com.fatcorn753.skyglide

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 進行状況はすべて端末内の SharedPreferences に保存する。 */
class Save(private val sp: SharedPreferences) {
    var coins by mutableIntStateOf(sp.getInt("coins", 0))
        private set
    var selected by mutableIntStateOf(sp.getInt("sel", 0))
        private set
    var owned by mutableStateOf(
        (sp.getStringSet("owned", setOf("0")) ?: setOf("0")).mapNotNull { it.toIntOrNull() }.toSet()
    )
        private set

    /** 0 自動 / 1 日本語 / 2 English */
    var langMode by mutableIntStateOf(sp.getInt("lang", 0))
        private set
    var imperial by mutableStateOf(sp.getBoolean("imperial", false))
        private set
    var sound by mutableStateOf(sp.getBoolean("sound", true))
        private set
    val stars = mutableStateMapOf<Int, Int>().also { m ->
        for (s in STAGES) m[s.id] = sp.getInt("star_${s.id}", 0)
    }

    fun addCoins(n: Int) {
        coins = (coins + n).coerceAtLeast(0)
        sp.edit().putInt("coins", coins).apply()
    }

    fun buy(g: GliderSpec): Boolean {
        if (g.id in owned || coins < g.price) return false
        coins -= g.price
        owned = owned + g.id
        selected = g.id
        sp.edit().putInt("coins", coins).putStringSet("owned", owned.map { it.toString() }.toSet()).putInt("sel", selected).apply()
        return true
    }

    fun select(id: Int) {
        if (id !in owned) return
        selected = id
        sp.edit().putInt("sel", id).apply()
    }

    fun setStars(stageId: Int, n: Int) {
        if (n > (stars[stageId] ?: 0)) {
            stars[stageId] = n
            sp.edit().putInt("star_$stageId", n).apply()
        }
    }

    fun unlocked(stageId: Int) = stageId <= 1 || (stars[stageId - 1] ?: 0) > 0

    fun chooseLang(mode: Int) {
        langMode = mode
        sp.edit().putInt("lang", mode).apply()
    }

    fun chooseSound(v: Boolean) {
        sound = v
        sp.edit().putBoolean("sound", v).apply()
    }

    fun chooseImperial(v: Boolean) {
        imperial = v
        sp.edit().putBoolean("imperial", v).apply()
    }

    fun glider() = GLIDERS.first { it.id == selected }
}
