package com.familywardrobe.app.domain.model

import com.familywardrobe.app.core.AppJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

@Serializable
data class MemberPreferences(
    val favoriteColors: List<String> = emptyList(),
    val avoidedColors: List<String> = emptyList(),
    val styles: List<String> = emptyList(),
    val warmthPreference: String? = null
)

@Serializable
data class MemberDraft(
    val id: String? = null,
    val name: String = "",
    val relation: String? = null,
    val avatarColor: String = "#B45638",
    val heightCm: Int? = null,
    val weightKg: Double? = null,
    val sizes: Map<String, String> = emptyMap(),
    val preferences: MemberPreferences = MemberPreferences(),
    val avoidances: List<String> = emptyList()
)

fun parseMemberPreferences(json: String?): MemberPreferences =
    json?.let { runCatching { AppJson.decodeFromString<MemberPreferences>(it) }.getOrNull() }
        ?: MemberPreferences()

fun encodeMemberPreferences(value: MemberPreferences): String = AppJson.encodeToString(value)

fun parseStringList(json: String?): List<String> =
    json?.let { runCatching { AppJson.decodeFromString<List<String>>(it) }.getOrNull() } ?: emptyList()

fun encodeStringList(values: List<String>): String = AppJson.encodeToString(values)

fun parseStringMap(json: String?): Map<String, String> =
    json?.let { runCatching { AppJson.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: emptyMap()

fun encodeStringMap(values: Map<String, String>): String = AppJson.encodeToString(values)

fun MemberPreferences.withAvoidances(extra: List<String>): MemberPreferences =
    copy(avoidedColors = (avoidedColors + extra).map { it.trim() }.filter { it.isNotEmpty() }.distinct())
