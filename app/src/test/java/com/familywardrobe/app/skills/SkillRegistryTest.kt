package com.familywardrobe.app.skills

import com.familywardrobe.app.skills.builtin.FamilySkill
import com.familywardrobe.app.skills.builtin.OutfitSkill
import com.familywardrobe.app.skills.builtin.OverviewSkill
import com.familywardrobe.app.skills.builtin.WardrobeSkill
import com.familywardrobe.app.skills.builtin.WearSkill
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRegistryTest {
    private val skills = listOf(FamilySkill(), WardrobeSkill(), OutfitSkill(), WearSkill(), OverviewSkill())
    private val registry = SkillRegistry(skills)

    @Test
    fun builtInSkillsDeclareManifestsToolsModulesAndDataScopes() {
        assertEquals(5, registry.allSkills().size)
        val knownScopes = setOf(
            "members", "member_facts", "items", "item_photos", "outfits",
            "wear_logs", "captures", "preferences", "weather_cache"
        )
        registry.allSkills().forEach { skill ->
            val manifest = skill.manifest
            assertTrue(manifest.id.isNotBlank())
            assertTrue(manifest.name.isNotBlank())
            assertTrue(manifest.description.isNotBlank())
            assertTrue(manifest.examples.isNotEmpty())
            assertTrue("${manifest.id} must declare data scopes", manifest.dataScopes.isNotEmpty())
            assertTrue("${manifest.id} uses an unknown scope", knownScopes.containsAll(manifest.dataScopes))
            assertTrue(manifest.tools.isNotEmpty())
            assertEquals(manifest.tools.map { it.name }.distinct().size, manifest.tools.size)
            manifest.tools.forEach { tool ->
                assertTrue(tool.description.isNotBlank())
                assertTrue("非法 OpenAI 函数名：${tool.name}", ToolNames.isValid(tool.name))
                assertTrue("工具名不应再含点号：${tool.name}", '.' !in tool.name)
                assertEquals("object", tool.parameters["type"]?.let { (it as JsonPrimitive).content })
                assertNotNull(tool.parameters["properties"]?.jsonObject)
            }
        }
        val allTools = registry.activeToolSpecs(emptySet())
        assertTrue(allTools.any { it.name == "wardrobe_ingest" })
        assertTrue(allTools.any { it.name == "family_remember_fact" })
        assertTrue(allTools.any { it.name == "outfit_suggest" })
        assertTrue(allTools.any { it.name == "wear_accept" })
        assertTrue(allTools.any { it.name == "overview_insights" })
        assertTrue(allTools.any { it.name == "weather_set_city" })
        assertEquals(allTools.size, allTools.map { it.name }.distinct().size)
        assertEquals(13, allTools.size)
    }

    @Test
    fun everyToolHasExactlyOneHandlerOwnedByItsSkill() {
        registry.allSkills().forEach { skill ->
            skill.manifest.tools.forEach { spec ->
                val handler = registry.handler(spec.name, emptySet())
                assertNotNull("No handler for ${spec.name}", handler)
                assertEquals(skill.manifest.id, handler!!.skillId)
                assertEquals(spec, handler.spec)
            }
        }
        assertNull(registry.handler("wardrobe.delete_everything", emptySet()))
    }

    @Test
    fun disablingASkillHidesItsToolsAndDashboardModulesButKeepsOthers() {
        val disabled = setOf("wardrobe")
        val activeTools = registry.activeToolSpecs(disabled).map { it.name }
        assertFalse("wardrobe_ingest" in activeTools)
        assertFalse("wardrobe_search" in activeTools)
        assertNull(registry.handler("wardrobe_ingest", disabled))
        assertTrue("outfit_suggest" in activeTools)
        assertNotNull(registry.handler("wardrobe_ingest", emptySet()))

        val modules = registry.activeModules(disabled).map { it.id }
        assertFalse("pending_review" in modules)
        assertFalse("recent_items" in modules)
        assertTrue("today_outfits" in modules)
        assertTrue("insights" in modules)
        assertTrue(registry.activeModules(emptySet()).map { it.id }.containsAll(listOf("pending_review", "recent_items")))
    }

    @Test
    fun dashboardModulesHaveStableOrderAndUniqueIds() {
        val modules = registry.activeModules(emptySet())
        assertEquals(
            listOf("family_chips", "today_outfits", "pending_review", "insights", "recent_items", "wardrobe_overview"),
            modules.map { it.id }
        )
        assertEquals(modules.map { it.order }.sorted(), modules.map { it.order })
        assertEquals(modules.map { it.id }.distinct().size, modules.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun toolSpecRejectsNamesOutsideTheOpenAiFunctionNameAlphabet() {
        ToolSpec(name = "wardrobe.ingest", description = "非法点号名", parameters = jsonSchema(emptyMap()))
    }

    @Test
    fun legacyDottedInvocationNamesStillResolveSoUndoCardsKeepWorking() {
        assertEquals("wardrobe_ingest", registry.handler("wardrobe.ingest", emptySet())?.spec?.name)
        assertNull(registry.handler("wardrobe.ingest", setOf("wardrobe")))
        assertNull(registry.handler("wardrobe.unknown_tool", emptySet()))
    }
}
