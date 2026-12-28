package com.curveguard.app.data.local

import android.content.Context
import com.curveguard.app.domain.DistractionShieldPolicy
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "curveguard_settings")

data class AppSettings(
    val dailyStudyHoursTarget: Float = 4.5f,
    val defaultRevisionTimerMinutes: Int = 10,
    val nagIntervalMinutes: Int = 10,
    val hoverOrbEnabled: Boolean = false,
    val survivalMode8020: Boolean = false,
    val muteUntilEpochMillis: Long = 0L,
    val geminiModelId: String = "gemini-4-hydrogen",
    val encryptedGeminiApiKey: String = "",
    val localSyncServerEnabled: Boolean = true,
    val cloudSyncEnabled: Boolean = false,
    val cloudSyncUrl: String = "",
    val cloudSyncCode: String = "curveguard-main",
    val lowEnergyEpochDay: Long = 0L,
    val distractionShieldEnabled: Boolean = false,
    val blockedPackagesCsv: String = DistractionShieldPolicy.defaultBlockedCsv(),
    val allowedPackagesCsv: String = DistractionShieldPolicy.defaultAllowedCsv(),
    val subjectPauseMapCsv: String = ""
) {
    val hasApiKey: Boolean get() = encryptedGeminiApiKey.isNotBlank()
}

class SettingsRepository(private val context: Context) {
    private object Keys {
        val DAILY_STUDY_HOURS_TARGET = floatPreferencesKey("daily_study_hours_target")
        val DEFAULT_REVISION_TIMER_MINUTES = intPreferencesKey("default_revision_timer_minutes")
        val NAG_INTERVAL_MINUTES = intPreferencesKey("nag_interval_minutes")
        val HOVER_ORB_ENABLED = booleanPreferencesKey("hover_orb_enabled")
        val SURVIVAL_MODE_8020 = booleanPreferencesKey("survival_mode_8020")
        val MUTE_UNTIL_EPOCH_MILLIS = longPreferencesKey("mute_until_epoch_millis")
        val GEMINI_MODEL_ID = stringPreferencesKey("gemini_model_id")
        val ENCRYPTED_GEMINI_API_KEY = stringPreferencesKey("encrypted_gemini_api_key")
        val LOCAL_SYNC_SERVER_ENABLED = booleanPreferencesKey("local_sync_server_enabled")
        val CLOUD_SYNC_ENABLED = booleanPreferencesKey("cloud_sync_enabled")
        val CLOUD_SYNC_URL = stringPreferencesKey("cloud_sync_url")
        val CLOUD_SYNC_CODE = stringPreferencesKey("cloud_sync_code")
        val LOW_ENERGY_EPOCH_DAY = longPreferencesKey("low_energy_epoch_day")
        val DISTRACTION_SHIELD_ENABLED = booleanPreferencesKey("distraction_shield_enabled")
        val BLOCKED_PACKAGES_CSV = stringPreferencesKey("blocked_packages_csv")
        val ALLOWED_PACKAGES_CSV = stringPreferencesKey("allowed_packages_csv")
        val SUBJECT_PAUSE_MAP_CSV = stringPreferencesKey("subject_pause_map_csv")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            dailyStudyHoursTarget = prefs[Keys.DAILY_STUDY_HOURS_TARGET] ?: 4.5f,
            defaultRevisionTimerMinutes = (prefs[Keys.DEFAULT_REVISION_TIMER_MINUTES] ?: 10).coerceIn(5, 90),
            nagIntervalMinutes = (prefs[Keys.NAG_INTERVAL_MINUTES] ?: 10).coerceIn(5, 60),
            hoverOrbEnabled = prefs[Keys.HOVER_ORB_ENABLED] ?: false,
            survivalMode8020 = prefs[Keys.SURVIVAL_MODE_8020] ?: false,
            muteUntilEpochMillis = prefs[Keys.MUTE_UNTIL_EPOCH_MILLIS] ?: 0L,
            geminiModelId = prefs[Keys.GEMINI_MODEL_ID] ?: "gemini-4-hydrogen",
            encryptedGeminiApiKey = prefs[Keys.ENCRYPTED_GEMINI_API_KEY] ?: "",
            localSyncServerEnabled = prefs[Keys.LOCAL_SYNC_SERVER_ENABLED] ?: true,
            cloudSyncEnabled = prefs[Keys.CLOUD_SYNC_ENABLED] ?: false,
            cloudSyncUrl = prefs[Keys.CLOUD_SYNC_URL] ?: "",
            cloudSyncCode = prefs[Keys.CLOUD_SYNC_CODE] ?: "curveguard-main",
            lowEnergyEpochDay = prefs[Keys.LOW_ENERGY_EPOCH_DAY] ?: 0L,
            distractionShieldEnabled = prefs[Keys.DISTRACTION_SHIELD_ENABLED] ?: false,
            blockedPackagesCsv = prefs[Keys.BLOCKED_PACKAGES_CSV] ?: DistractionShieldPolicy.defaultBlockedCsv(),
            allowedPackagesCsv = prefs[Keys.ALLOWED_PACKAGES_CSV] ?: DistractionShieldPolicy.defaultAllowedCsv(),
            subjectPauseMapCsv = prefs[Keys.SUBJECT_PAUSE_MAP_CSV] ?: ""
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun getDecryptedApiKey(): String {
        val encrypted = getSettings().encryptedGeminiApiKey
        return KeystoreCryptoHelper.decrypt(encrypted).trim()
    }

    suspend fun setApiKey(plainApiKey: String) {
        val trimmed = plainApiKey.trim()
        val encrypted = if (trimmed.isEmpty()) "" else KeystoreCryptoHelper.encrypt(trimmed)
        context.settingsDataStore.edit { it[Keys.ENCRYPTED_GEMINI_API_KEY] = encrypted }
    }

    suspend fun setGeminiModelId(modelId: String) {
        val clean = modelId.trim().ifEmpty { "gemini-4-hydrogen" }
        context.settingsDataStore.edit { it[Keys.GEMINI_MODEL_ID] = clean }
    }

    suspend fun setDailyStudyHoursTarget(hours: Float) {
        context.settingsDataStore.edit { it[Keys.DAILY_STUDY_HOURS_TARGET] = hours.coerceIn(1.0f, 14.0f) }
    }

    suspend fun setDefaultRevisionTimerMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_REVISION_TIMER_MINUTES] = minutes.coerceIn(5, 90) }
    }

    suspend fun setNagIntervalMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.NAG_INTERVAL_MINUTES] = minutes.coerceIn(5, 60) }
    }

    suspend fun setHoverOrbEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HOVER_ORB_ENABLED] = enabled }
    }

    suspend fun setSurvivalMode8020(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SURVIVAL_MODE_8020] = enabled }
    }

    suspend fun setMuteUntilEpochMillis(epochMillis: Long) {
        context.settingsDataStore.edit { it[Keys.MUTE_UNTIL_EPOCH_MILLIS] = epochMillis.coerceAtLeast(0L) }
    }

    suspend fun setLocalSyncServerEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.LOCAL_SYNC_SERVER_ENABLED] = enabled }
    }

    suspend fun setCloudSyncConfig(enabled: Boolean, url: String, code: String) {
        context.settingsDataStore.edit {
            it[Keys.CLOUD_SYNC_ENABLED] = enabled
            it[Keys.CLOUD_SYNC_URL] = url.trim().trimEnd('/')
            it[Keys.CLOUD_SYNC_CODE] = code.trim().ifBlank { "curveguard-main" }
        }
    }

    suspend fun setLowEnergyEpochDay(epochDay: Long) {
        context.settingsDataStore.edit { it[Keys.LOW_ENERGY_EPOCH_DAY] = epochDay.coerceAtLeast(0L) }
    }

    suspend fun setDistractionShieldEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DISTRACTION_SHIELD_ENABLED] = enabled }
    }

    suspend fun setBlockedPackagesCsv(csv: String) {
        context.settingsDataStore.edit { it[Keys.BLOCKED_PACKAGES_CSV] = csv }
    }

    suspend fun setAllowedPackagesCsv(csv: String) {
        context.settingsDataStore.edit { it[Keys.ALLOWED_PACKAGES_CSV] = csv }
    }

    suspend fun setSubjectPauseMapCsv(csv: String) {
        context.settingsDataStore.edit { it[Keys.SUBJECT_PAUSE_MAP_CSV] = csv }
    }

    companion object {
        fun parseSubjectPauses(csv: String): Map<Long, Long> {
            if (csv.isBlank()) return emptyMap()
            return csv.split(",")
                .mapNotNull { entry ->
                    val parts = entry.trim().split(":")
                    if (parts.size != 2) null
                    else {
                        val id = parts[0].toLongOrNull()
                        val resumeDay = parts[1].toLongOrNull()
                        if (id != null && resumeDay != null) id to resumeDay else null
                    }
                }
                .toMap()
        }

        fun serializeSubjectPauses(map: Map<Long, Long>): String {
            return map.entries
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}:${it.value}" }
        }
    }
}
