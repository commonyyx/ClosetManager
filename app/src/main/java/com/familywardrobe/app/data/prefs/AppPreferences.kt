package com.familywardrobe.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.domain.ai.AiProviderConfig
import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import com.familywardrobe.app.domain.weather.City
import com.familywardrobe.app.domain.weather.WeatherSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

private val Context.wardrobeDataStore: DataStore<Preferences> by preferencesDataStore(name = "wardrobe_prefs")

data class AppPrefs(
    val lastSelectedMemberId: String = ALL_MEMBERS_ID,
    val onboardingCompleted: Boolean = false,
    val weatherCity: City? = null,
    val weatherCache: WeatherSnapshot? = null,
    val aiConfig: AiProviderConfig = AiProviderConfig(),
    val aiCapabilitiesJson: String? = null,
    val disabledSkillIds: Set<String> = emptySet(),
    val dismissedInsightKeys: Set<String> = emptySet()
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val lastSelectedMemberId = stringPreferencesKey("last_selected_member_id")
        val onboardingCompleted = booleanPreferencesKey("onboarding_completed")
        val weatherCity = stringPreferencesKey("weather_city")
        val weatherCache = stringPreferencesKey("weather_cache")
        val aiConfig = stringPreferencesKey("ai_config")
        val aiCapabilities = stringPreferencesKey("ai_capabilities")
        val disabledSkillIds = stringSetPreferencesKey("disabled_skill_ids")
        val dismissedInsightKeys = stringSetPreferencesKey("dismissed_insight_keys")
    }

    val prefs: Flow<AppPrefs> = context.wardrobeDataStore.data
        .catch { error -> if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error }
        .map { values ->
            AppPrefs(
                lastSelectedMemberId = values[Keys.lastSelectedMemberId] ?: ALL_MEMBERS_ID,
                onboardingCompleted = values[Keys.onboardingCompleted] ?: false,
                weatherCity = values[Keys.weatherCity]?.let { runCatching { AppJson.decodeFromString<City>(it) }.getOrNull() },
                weatherCache = values[Keys.weatherCache]?.let { runCatching { AppJson.decodeFromString<WeatherSnapshot>(it) }.getOrNull() },
                aiConfig = values[Keys.aiConfig]?.let { runCatching { AppJson.decodeFromString<AiProviderConfig>(it) }.getOrNull() } ?: AiProviderConfig(),
                aiCapabilitiesJson = values[Keys.aiCapabilities],
                disabledSkillIds = values[Keys.disabledSkillIds] ?: emptySet(),
                dismissedInsightKeys = values[Keys.dismissedInsightKeys] ?: emptySet()
            )
        }

    suspend fun setLastSelectedMemberId(id: String) {
        context.wardrobeDataStore.edit { it[Keys.lastSelectedMemberId] = id }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.wardrobeDataStore.edit { it[Keys.onboardingCompleted] = completed }
    }

    suspend fun setWeatherCity(city: City) {
        context.wardrobeDataStore.edit { it[Keys.weatherCity] = AppJson.encodeToString(city) }
    }

    suspend fun setWeatherCache(snapshot: WeatherSnapshot) {
        context.wardrobeDataStore.edit { it[Keys.weatherCache] = AppJson.encodeToString(snapshot) }
    }

    suspend fun setAiConfig(config: AiProviderConfig) {
        context.wardrobeDataStore.edit { it[Keys.aiConfig] = AppJson.encodeToString(config) }
    }

    suspend fun setAiCapabilities(resultJson: String?) {
        context.wardrobeDataStore.edit { values ->
            if (resultJson == null) values.remove(Keys.aiCapabilities) else values[Keys.aiCapabilities] = resultJson
        }
    }

    suspend fun setSkillDisabled(skillId: String, disabled: Boolean) {
        context.wardrobeDataStore.edit { values ->
            val current = values[Keys.disabledSkillIds] ?: emptySet()
            values[Keys.disabledSkillIds] = if (disabled) current + skillId else current - skillId
        }
    }

    suspend fun dismissInsight(key: String) {
        context.wardrobeDataStore.edit { values ->
            values[Keys.dismissedInsightKeys] = (values[Keys.dismissedInsightKeys] ?: emptySet()) + key
        }
    }

    suspend fun clearDismissedInsights() {
        context.wardrobeDataStore.edit { it.remove(Keys.dismissedInsightKeys) }
    }
}
