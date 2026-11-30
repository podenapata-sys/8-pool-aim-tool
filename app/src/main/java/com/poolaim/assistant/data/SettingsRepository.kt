package com.poolaim.assistant.data

import android.content.Context
import android.content.SharedPreferences
import com.poolaim.assistant.engine.TableSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PlayerMode(val label: String) { BEGINNER("Beginner"), MEDIUM("Medium player") }
enum class Units(val label: String) { METRIC("cm / mm"), IMPERIAL("inches") }

data class AppSettings(
    val playerMode: PlayerMode = PlayerMode.BEGINNER,
    val tableSize: TableSize = TableSize.NINE_FT,
    /** ARGB colour of the aim guideline. */
    val lineColor: Long = 0xFFFFFFFF,
    val lineOpacity: Float = 0.9f,
    /** Line thickness in dp. */
    val lineThickness: Float = 2f,
    /** Length of the cue guideline as a fraction of table length (0.2 .. 1.0). */
    val guidelineLength: Float = 0.6f,
    val showGhostBall: Boolean = true,
    val showCuePrediction: Boolean = true,
    val showPhysicsEstimates: Boolean = true,
    val fullscreenPractice: Boolean = false,
    val units: Units = Units.METRIC,
    val cloudSyncEnabled: Boolean = false,
    val updatedAt: Long = 0L,
)

/** Lightweight settings store on SharedPreferences, exposed as a StateFlow. */
class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("pool_aim_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read() = AppSettings(
        playerMode = enumOr(prefs.getString("playerMode", null), PlayerMode.BEGINNER),
        tableSize = enumOr(prefs.getString("tableSize", null), TableSize.NINE_FT),
        lineColor = prefs.getLong("lineColor", 0xFFFFFFFF),
        lineOpacity = prefs.getFloat("lineOpacity", 0.9f),
        lineThickness = prefs.getFloat("lineThickness", 2f),
        guidelineLength = prefs.getFloat("guidelineLength", 0.6f),
        showGhostBall = prefs.getBoolean("showGhostBall", true),
        showCuePrediction = prefs.getBoolean("showCuePrediction", true),
        showPhysicsEstimates = prefs.getBoolean("showPhysicsEstimates", true),
        fullscreenPractice = prefs.getBoolean("fullscreenPractice", false),
        units = enumOr(prefs.getString("units", null), Units.METRIC),
        cloudSyncEnabled = prefs.getBoolean("cloudSyncEnabled", false),
        updatedAt = prefs.getLong("updatedAt", 0L),
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = transform(_settings.value).copy(updatedAt = System.currentTimeMillis())
        prefs.edit()
            .putString("playerMode", s.playerMode.name)
            .putString("tableSize", s.tableSize.name)
            .putLong("lineColor", s.lineColor)
            .putFloat("lineOpacity", s.lineOpacity.coerceIn(0.1f, 1f))
            .putFloat("lineThickness", s.lineThickness.coerceIn(1f, 6f))
            .putFloat("guidelineLength", s.guidelineLength.coerceIn(0.2f, 1f))
            .putBoolean("showGhostBall", s.showGhostBall)
            .putBoolean("showCuePrediction", s.showCuePrediction)
            .putBoolean("showPhysicsEstimates", s.showPhysicsEstimates)
            .putBoolean("fullscreenPractice", s.fullscreenPractice)
            .putString("units", s.units.name)
            .putBoolean("cloudSyncEnabled", s.cloudSyncEnabled)
            .putLong("updatedAt", s.updatedAt)
            .apply()
        _settings.value = s
    }

    /** Applies settings from the cloud only if they are newer than local ones. */
    fun applyRemote(remote: AppSettings) {
        if (remote.updatedAt > _settings.value.updatedAt) update { remote.copy(cloudSyncEnabled = it.cloudSyncEnabled) }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
