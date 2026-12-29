package com.familywardrobe.app.services

import com.familywardrobe.app.core.security.SecretStore
import com.familywardrobe.app.data.photo.PhotoStore
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.data.repo.ConversationRepository
import com.familywardrobe.app.data.repo.MemberRepository
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.data.repo.WeatherRepository
import com.familywardrobe.app.domain.insight.InsightEngine
import com.familywardrobe.app.domain.outfit.OutfitEngine

data class AppServices(
    val members: MemberRepository,
    val wardrobe: WardrobeRepository,
    val conversation: ConversationRepository,
    val weather: WeatherRepository,
    val photos: PhotoStore,
    val prefs: AppPreferences,
    val secrets: SecretStore,
    val outfitEngine: OutfitEngine,
    val insightEngine: InsightEngine
)
