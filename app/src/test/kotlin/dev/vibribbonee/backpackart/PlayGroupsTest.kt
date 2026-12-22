package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.PlayGroups.Group
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayGroupsTest {
    private val a = "AA:00:00:00:00:01"; private val b = "AA:00:00:00:00:02"

    @Test fun groupsBelongToTheirBackpack() {
        var t = PlayGroups.with("", a, Group("Party", listOf(3, 1, 2)))
        t = PlayGroups.with(t, b, Group("Bike", listOf(67, 68)))
        assertEquals(listOf(Group("Party", listOf(3, 1, 2))), PlayGroups.of(t, a))
        assertEquals(listOf(Group("Bike", listOf(67, 68))), PlayGroups.of(t, b))
    }

    @Test fun theSameNameReplacesAndRemovingKeepsTheRest() {
        var t = PlayGroups.with("", a, Group("Party", listOf(1)))
        t = PlayGroups.with(t, a, Group("Calm", listOf(5)))
        t = PlayGroups.with(t, a, Group("party", listOf(2, 2, 4)))
        assertEquals(listOf("Calm", "party"), PlayGroups.of(t, a).map { it.name })
        assertEquals(listOf(2, 4), PlayGroups.of(t, a).last().programs)
        assertEquals(listOf("party"), PlayGroups.of(PlayGroups.without(t, a, "Calm"), a).map { it.name })
    }

    @Test fun oddInputIsKeptOut() {
        assertEquals("", PlayGroups.with("", a, Group("  ", listOf(1))))
        assertEquals("", PlayGroups.with("", a, Group("Empty", emptyList())))
        assertEquals("Tab name", PlayGroups.of(PlayGroups.with("", a, Group("Tab\tname", listOf(1))), a)[0].name)
        assertEquals(emptyList<Group>(), PlayGroups.of("garbage\nmore\tgarbage", a))
    }

    @Test fun onlyProgramsStillSavedPlay() {
        assertEquals(listOf(3, 2), PlayGroups.playable(Group("Party", listOf(3, 9, 2)), listOf(1, 2, 3)))
    }
}
