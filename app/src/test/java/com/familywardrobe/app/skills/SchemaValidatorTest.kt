package com.familywardrobe.app.skills

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SchemaValidatorTest {
    private val schema = jsonSchema(
        properties = mapOf(
            "name" to stringProp("名称"),
            "category" to stringProp("品类", listOf("TOP", "BOTTOM")),
            "warmth" to integerProp("厚薄", 1, 5),
            "colors" to arrayProp(stringProp("颜色"), "颜色列表")
        ),
        required = listOf("name")
    )

    @Test
    fun acceptsValidObjectAndOptionalFields() {
        val args = buildJsonObject {
            put("name", "白衬衫")
            put("category", "TOP")
            put("warmth", 3)
            put("colors", buildJsonArray { add(JsonPrimitive("白")) })
        }
        assertNull(SchemaValidator.validate(schema, args))
    }

    @Test
    fun rejectsMissingRequiredField() {
        val result = SchemaValidator.validate(schema, buildJsonObject { put("warmth", 3) })
        assertEquals("\$ 缺少必填字段 name", result)
    }

    @Test
    fun rejectsWrongType() {
        val result = SchemaValidator.validate(schema, buildJsonObject { put("name", 3) })
        assertEquals("\$.name 应为 string", result)
    }

    @Test
    fun rejectsEnumAndRangeViolations() {
        val badEnum = buildJsonObject {
            put("name", "x")
            put("category", "DRESS")
        }
        assertEquals("\$.category 不在允许的取值里", SchemaValidator.validate(schema, badEnum))
        val tooWarm = buildJsonObject {
            put("name", "x")
            put("warmth", 9)
        }
        assertEquals("\$.warmth 大于最大值 5.0", SchemaValidator.validate(schema, tooWarm))
    }

    @Test
    fun rejectsUnknownFieldsAndBadArrayItems() {
        val unknown = buildJsonObject {
            put("name", "x")
            put("id", "hack")
        }
        assertEquals("\$ 包含未知字段 id", SchemaValidator.validate(schema, unknown))
        val badArray = buildJsonObject {
            put("name", "x")
            put("colors", buildJsonArray { add(JsonPrimitive(3)) })
        }
        assertEquals("\$.colors[0] 应为 string", SchemaValidator.validate(schema, badArray))
    }
}
