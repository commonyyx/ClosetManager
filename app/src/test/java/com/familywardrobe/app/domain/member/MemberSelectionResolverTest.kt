package com.familywardrobe.app.domain.member

import com.familywardrobe.app.domain.model.ALL_MEMBERS_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberSelectionResolverTest {
    @Test
    fun noActiveMembersAlwaysEntersGuide() {
        val result = resolveMemberSelection(emptyList(), ALL_MEMBERS_ID)
        assertNull(result.selectedId)
        assertTrue(result.repaired)
    }

    @Test
    fun allIsAlwaysValidWhenFamilyHasMembers() {
        val result = resolveMemberSelection(listOf("a", "b"), ALL_MEMBERS_ID)
        assertEquals(ALL_MEMBERS_ID, result.selectedId)
        assertFalse(result.repaired)
    }

    @Test
    fun existingMemberIsKept() {
        val result = resolveMemberSelection(listOf("a", "b"), "b")
        assertEquals("b", result.selectedId)
        assertFalse(result.repaired)
    }

    @Test
    fun archivedOrUnknownMemberFallsBackToFirstActive() {
        val result = resolveMemberSelection(listOf("b", "a"), "archived-id")
        assertEquals("b", result.selectedId)
        assertTrue(result.repaired)
    }

    @Test
    fun missingStoredSelectionFallsBackToFirstActive() {
        val result = resolveMemberSelection(listOf("b", "a"), null)
        assertEquals("b", result.selectedId)
        assertTrue(result.repaired)
    }
}
