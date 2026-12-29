package com.familywardrobe.app.domain.member

import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID

data class MemberSelection(
    val selectedId: String?,
    val repaired: Boolean
)

/**
 * Resolves the dashboard perspective from the active members and the remembered value.
 * Returns selectedId = null only when there are no active members.
 */
fun resolveMemberSelection(activeMemberIds: List<String>, storedId: String?): MemberSelection {
    if (activeMemberIds.isEmpty()) {
        return MemberSelection(selectedId = null, repaired = storedId != null)
    }
    if (storedId == ALL_MEMBERS_ID) {
        return MemberSelection(selectedId = ALL_MEMBERS_ID, repaired = false)
    }
    if (storedId != null && storedId in activeMemberIds) {
        return MemberSelection(selectedId = storedId, repaired = false)
    }
    return MemberSelection(selectedId = activeMemberIds.first(), repaired = true)
}
