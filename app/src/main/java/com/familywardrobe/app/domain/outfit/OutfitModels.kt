package com.familywardrobe.app.domain.outfit

import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.domain.model.Feedback
import com.familywardrobe.app.domain.model.Seasons
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class OutfitWeatherSnapshot(
    val cityName: String? = null,
    val feelsLikeC: Double? = null,
    val targetWarmth: Int,
    val label: String? = null
)

data class OutfitFeedbackSignal(
    val itemIds: List<String>,
    val feedback: String,
    val targetWarmth: Int?,
    val createdAt: Long
)

data class OutfitSuggestion(
    val memberId: String,
    val memberName: String,
    val items: List<ItemEntity>,
    val reason: String,
    val targetWarmth: Int,
    val epochDay: Long,
    val weather: OutfitWeatherSnapshot?,
    val complete: Boolean
)

fun targetWarmthForTemperature(feelsLikeC: Double): Int = when {
    feelsLikeC >= 26.0 -> 1
    feelsLikeC >= 22.0 -> 2
    feelsLikeC >= 17.0 -> 3
    feelsLikeC >= 11.0 -> 4
    else -> 5
}

fun currentSeason(epochDay: Long): String {
    val month = LocalDate.ofEpochDay(epochDay).monthValue
    return Seasons.forMonth(month)
}

fun targetWarmthForEpochDay(epochDay: Long): Int {
    val month = LocalDate.ofEpochDay(epochDay).monthValue
    return when (month) {
        6, 7, 8 -> 1
        12, 1, 2 -> 4
        else -> 3
    }
}

fun outfitFeedbackPenalty(feedback: String): Int = when (feedback) {
    Feedback.TOO_HOT, Feedback.TOO_COLD -> -25
    Feedback.NOT_SUITABLE, Feedback.REJECTED -> -15
    Feedback.LIKED -> 8
    else -> 0
}
