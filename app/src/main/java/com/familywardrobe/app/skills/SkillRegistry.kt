package com.familywardrobe.app.skills

class SkillRegistry(skills: List<SkillPack>) {
    private val skillList: List<SkillPack> = skills
    private val handlers: Map<String, ToolHandler> = buildMap {
        for (skill in skills) {
            for (handler in skill.handlers()) {
                require(handler.skillId == skill.manifest.id) { "技能 ${skill.manifest.id} 注册了不属于自己的处理器" }
                require(handler.spec.name !in this) { "工具名重复：${handler.spec.name}" }
                put(handler.spec.name, handler)
            }
        }
    }

    fun allSkills(): List<SkillPack> = skillList

    fun activeSkills(disabledSkillIds: Set<String>): List<SkillPack> =
        skillList.filter { it.manifest.id !in disabledSkillIds }

    fun activeToolSpecs(disabledSkillIds: Set<String>): List<ToolSpec> =
        activeSkills(disabledSkillIds).flatMap { it.manifest.tools }

    fun handler(toolName: String, disabledSkillIds: Set<String>): ToolHandler? {
        // Old 0.2.0 invocations stored dotted names; keep undo cards working after the rename.
        val handler = handlers[toolName] ?: handlers[ToolNames.legacyAlias(toolName)] ?: return null
        return handler.takeIf { it.skillId !in disabledSkillIds }
    }

    fun findSkill(skillId: String): SkillPack? = skillList.firstOrNull { it.manifest.id == skillId }

    fun activeModules(disabledSkillIds: Set<String>): List<DashboardModuleSpec> =
        activeSkills(disabledSkillIds).flatMap { it.manifest.dashboardModules }.sortedBy { it.order }
}
