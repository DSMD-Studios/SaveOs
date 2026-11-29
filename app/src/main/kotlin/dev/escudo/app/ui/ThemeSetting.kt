package dev.escudo.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Claro u oscuro. Mientras el usuario no elija, se sigue al sistema. */
object ThemeSetting {
    private var chosen by mutableStateOf<Boolean?>(null)
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.getSharedPreferences("interfaz", Context.MODE_PRIVATE)
        if (prefs.contains(KEY)) chosen = prefs.getBoolean(KEY, false)
    }

    fun isDark(systemDark: Boolean): Boolean = chosen ?: systemDark

    fun choose(context: Context, dark: Boolean) {
        chosen = dark
        context.getSharedPreferences("interfaz", Context.MODE_PRIVATE).edit().putBoolean(KEY, dark).apply()
    }

    private const val KEY = "tema_oscuro"
}
