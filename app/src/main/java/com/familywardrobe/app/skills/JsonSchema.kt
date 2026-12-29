package com.familywardrobe.app.skills

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

fun jsonSchema(
    properties: Map<String, JsonElement>,
    required: List<String> = emptyList(),
    description: String? = null
): JsonObject = buildJsonObject {
    put("type", "object")
    if (description != null) put("description", description)
    putJsonObject("properties") {
        properties.forEach { (name, schema) -> put(name, schema) }
    }
    if (required.isNotEmpty()) {
        putJsonArray("required") {
            required.forEach { add(JsonPrimitive(it)) }
        }
    }
    put("additionalProperties", false)
}

fun stringProp(description: String? = null, enum: List<String>? = null): JsonObject = buildJsonObject {
    put("type", "string")
    if (description != null) put("description", description)
    if (enum != null) {
        putJsonArray("enum") { enum.forEach { add(JsonPrimitive(it)) } }
    }
}

fun integerProp(description: String? = null, minimum: Int? = null, maximum: Int? = null): JsonObject = buildJsonObject {
    put("type", "integer")
    if (description != null) put("description", description)
    if (minimum != null) put("minimum", minimum)
    if (maximum != null) put("maximum", maximum)
}

fun numberProp(description: String? = null, minimum: Double? = null, maximum: Double? = null): JsonObject = buildJsonObject {
    put("type", "number")
    if (description != null) put("description", description)
    if (minimum != null) put("minimum", minimum)
    if (maximum != null) put("maximum", maximum)
}

fun booleanProp(description: String? = null): JsonObject = buildJsonObject {
    put("type", "boolean")
    if (description != null) put("description", description)
}

fun arrayProp(items: JsonObject, description: String? = null): JsonObject = buildJsonObject {
    put("type", "array")
    if (description != null) put("description", description)
    put("items", items)
}

/**
 * Small JSON-Schema subset validator for tool arguments. Handlers still validate business rules.
 */
object SchemaValidator {
    fun validate(schema: JsonObject, value: JsonElement, path: String = "$"): String? {
        val type = schema["type"]?.let { (it as? JsonPrimitive)?.content }
        if (type != null) {
            val typeOk = when (type) {
                "object" -> value is JsonObject
                "array" -> value is JsonArray
                "string" -> value is JsonPrimitive && value.isString
                "integer" -> value is JsonPrimitive && !value.isString && value.intOrNull != null
                "number" -> value is JsonPrimitive && !value.isString && value.doubleOrNull != null
                "boolean" -> value is JsonPrimitive && !value.isString && (value.content == "true" || value.content == "false")
                else -> true
            }
            if (!typeOk) return "$path 应为 $type"
        }
        val enumValues = schema["enum"] as? JsonArray
        if (enumValues != null && value !in enumValues) return "$path 不在允许的取值里"
        if (value is JsonPrimitive && !value.isString) {
            val number = value.doubleOrNull
            val min = (schema["minimum"] as? JsonPrimitive)?.doubleOrNull
            val max = (schema["maximum"] as? JsonPrimitive)?.doubleOrNull
            if (number != null && min != null && number < min) return "$path 小于最小值 $min"
            if (number != null && max != null && number > max) return "$path 大于最大值 $max"
        }
        if (value is JsonObject) {
            val properties = schema["properties"]?.jsonObject ?: JsonObject(emptyMap())
            val required = (schema["required"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
            for (key in required) {
                if (key !in value) return "$path 缺少必填字段 $key"
            }
            val allowAdditional = (schema["additionalProperties"] as? JsonPrimitive)?.content != "false"
            for ((key, child) in value) {
                val childSchema = properties[key]
                if (childSchema == null) {
                    if (!allowAdditional) return "$path 包含未知字段 $key"
                } else {
                    validate(childSchema.jsonObject, child, "$path.$key")?.let { return it }
                }
            }
        }
        if (value is JsonArray) {
            val items = schema["items"]?.jsonObject
            if (items != null) {
                value.forEachIndexed { index, element ->
                    validate(items, element, "$path[$index]")?.let { return it }
                }
            }
        }
        return null
    }
}
