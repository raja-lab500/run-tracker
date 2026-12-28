package com.example.runtracker.data

import android.content.Context
import android.content.SharedPreferences
import com.example.runtracker.core.MapStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val name: String = "Runner",
    val weightKg: Double = 70.0,
    val heightCm: Int = 175,
    val imperial: Boolean = false,
    val weeklyGoalKm: Double = 20.0,
    val voiceCoaching: Boolean = true,
    val keepScreenOn: Boolean = true,
    /** true = dark look (kept in step with [mapStyle]; older backups only carry this flag). */
    val darkMap: Boolean = true,
    val autoPause: Boolean = true,
    /** Index into [ACCENTS]. */
    val accent: Int = 0,
    /** The map look: one of the [MapStyle] ids. */
    val mapStyle: String = MapStyle.DARK.id,
) {
    /** The map look as an enum, with unknown ids read as the dark look. */
    val style: MapStyle get() = MapStyle.fromId(mapStyle)

    companion object {
        /** Curated accent set. Mint is the main colour; the others are used sparingly. */
        val ACCENTS = listOf(0xFF3DDC84L, 0xFFF2B84BL, 0xFFB9A6F2L, 0xFFF29BB5L)
        const val ACCENT_COUNT = 4
    }
}

/** SharedPreferences backed settings with a StateFlow for the UI. */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("run_tracker_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun load(): AppSettings {
        val d = AppSettings()
        val darkFlag = prefs.getBoolean("dark_map", d.darkMap)
        val style = prefs.getString("map_style", null) ?: if (darkFlag) MapStyle.DARK.id else MapStyle.STREET.id
        return AppSettings(
            name = prefs.getString("name", d.name) ?: d.name,
            weightKg = prefs.getFloat("weight", d.weightKg.toFloat()).toDouble(),
            heightCm = prefs.getInt("height", d.heightCm),
            imperial = prefs.getBoolean("imperial", d.imperial),
            weeklyGoalKm = prefs.getFloat("weekly_goal", d.weeklyGoalKm.toFloat()).toDouble(),
            voiceCoaching = prefs.getBoolean("voice", d.voiceCoaching),
            keepScreenOn = prefs.getBoolean("keep_on", d.keepScreenOn),
            darkMap = MapStyle.fromId(style).dark,
            autoPause = prefs.getBoolean("auto_pause", d.autoPause),
            accent = prefs.getInt("accent", d.accent).coerceIn(0, AppSettings.ACCENT_COUNT - 1),
            mapStyle = MapStyle.fromId(style).id,
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val before = _state.value
        val changed = transform(before).let {
            when {
                // A new map look also sets the dark flag.
                it.mapStyle != before.mapStyle -> it.copy(darkMap = MapStyle.fromId(it.mapStyle).dark)
                // An older style switch (a backup, or the dark flag alone) sets the look.
                it.darkMap != before.darkMap -> it.copy(mapStyle = if (it.darkMap) MapStyle.DARK.id else MapStyle.STREET.id)
                else -> it
            }
        }
        val next = changed.let {
            it.copy(
                weightKg = it.weightKg.coerceIn(30.0, 250.0),
                heightCm = it.heightCm.coerceIn(100, 230),
                weeklyGoalKm = it.weeklyGoalKm.coerceIn(0.0, 500.0),
                accent = it.accent.coerceIn(0, AppSettings.ACCENT_COUNT - 1),
                name = it.name.take(40),
                mapStyle = MapStyle.fromId(it.mapStyle).id,
            )
        }
        prefs.edit()
            .putString("name", next.name)
            .putFloat("weight", next.weightKg.toFloat())
            .putInt("height", next.heightCm)
            .putBoolean("imperial", next.imperial)
            .putFloat("weekly_goal", next.weeklyGoalKm.toFloat())
            .putBoolean("voice", next.voiceCoaching)
            .putBoolean("keep_on", next.keepScreenOn)
            .putBoolean("dark_map", next.darkMap)
            .putString("map_style", next.mapStyle)
            .putBoolean("auto_pause", next.autoPause)
            .putInt("accent", next.accent)
            .apply()
        _state.value = next
    }

    fun replace(settings: AppSettings) = update { settings }
}
