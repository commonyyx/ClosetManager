package com.familywardrobe.app.domain.outfit

import com.familywardrobe.app.core.AppJson
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.domain.weather.weatherLabel
import com.familywardrobe.app.services.AppServices
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

fun epochDayOf(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()

fun todayEpochDay(zone: ZoneId = ZoneId.systemDefault()): Long = LocalDate.now(zone).toEpochDay()

suspend fun AppServices.currentOutfitWeather(): OutfitWeatherSnapshot? {
    val snapshot = prefs.prefs.first().weatherCache ?: return null
    return OutfitWeatherSnapshot(
        cityName = snapshot.city.name,
        feelsLikeC = snapshot.feelsLikeC,
        targetWarmth = targetWarmthForTemperature(snapshot.feelsLikeC),
        label = weatherLabel(snapshot.weatherCode)
    )
}

suspend fun AppServices.currentOutfitWeatherJson(): String? =
    currentOutfitWeather()?.let { AppJson.encodeToString(it) }

suspend fun AppServices.suggestOutfit(
    member: MemberEntity,
    nowMillis: Long = System.currentTimeMillis(),
    excludeItemIds: Set<String> = emptySet(),
    weather: OutfitWeatherSnapshot? = null,
    useDefaultWeather: Boolean = true,
    items: List<ItemEntity>? = null
): OutfitSuggestion? {
    val epochDay = epochDayOf(nowMillis)
    val effectiveWeather = weather ?: if (useDefaultWeather) currentOutfitWeather() else null
    val allItems = items ?: wardrobe.wardrobeItems.first()
    val signals = wardrobe.recentFeedbackSignals(
        memberId = member.id,
        sinceMillis = nowMillis - OutfitEngine.FEEDBACK_WINDOW_MILLIS
    )
    return outfitEngine.suggest(
        member = member,
        items = allItems,
        feedback = signals,
        nowMillis = nowMillis,
        epochDay = epochDay,
        weather = effectiveWeather,
        excludedItemIds = excludeItemIds
    )
}
