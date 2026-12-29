package com.familywardrobe.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString

val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    isLenient = true
}

inline fun <reified T> decodeJsonOrNull(text: String?): T? =
    if (text.isNullOrBlank()) null else runCatching { AppJson.decodeFromString<T>(text) }.getOrNull()
