package com.familywardrobe.app.ui

import com.familywardrobe.app.data.local.CaptureEntity
import com.familywardrobe.app.data.local.ChatMessageEntity
import com.familywardrobe.app.data.local.ItemEntity
import com.familywardrobe.app.data.local.MemberEntity
import com.familywardrobe.app.data.local.ToolInvocationEntity
import com.familywardrobe.app.data.prefs.AppPrefs
import com.familywardrobe.app.domain.ai.AiCapabilityResult
import com.familywardrobe.app.domain.insight.Insight
import com.familywardrobe.app.domain.model.MessageAttachment
import com.familywardrobe.app.domain.outfit.OutfitSuggestion
import com.familywardrobe.app.domain.weather.WeatherSnapshot

data class OverviewSummary(
    val totalItems: Int = 0,
    val memberCount: Int = 0,
    val idleCount: Int = 0,
    val categoryCounts: Map<String, Int> = emptyMap()
)

data class MainUiState(
    val loading: Boolean = true,
    val prefs: AppPrefs = AppPrefs(),
    val activeMembers: List<MemberEntity> = emptyList(),
    val allMembers: List<MemberEntity> = emptyList(),
    val wardrobeItems: List<ItemEntity> = emptyList(),
    val photosByItem: Map<String, String> = emptyMap(),
    val captures: List<CaptureEntity> = emptyList(),
    val messages: List<ChatMessageEntity> = emptyList(),
    val invocations: Map<String, ToolInvocationEntity> = emptyMap(),
    val selectedId: String? = null,
    val suggestions: List<OutfitSuggestion> = emptyList(),
    val insights: List<Insight> = emptyList(),
    val activeModuleIds: Set<String> = emptySet(),
    val overview: OverviewSummary = OverviewSummary(),
    val weather: WeatherSnapshot? = null,
    val targetWarmth: Int? = null,
    val aiCapability: AiCapabilityResult? = null,
    val errorMessage: String? = null
)

data class ComposerState(
    val text: String = "",
    val attachments: List<MessageAttachment> = emptyList(),
    val importing: Boolean = false,
    val busy: Boolean = false,
    val progress: String? = null,
    val conversationOpen: Boolean = false
)

/** Progress for the generic "AI 补全" actions on already-saved wardrobe items. */
data class AiFillState(
    val running: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val runningItemId: String? = null,
    val progress: String? = null
)
