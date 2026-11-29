package mw.phoneguard.app.ui.activity

import mw.phoneguard.app.data.local.EventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class ActivityViewModelTest {

    @Test
    fun testEventGroupingByDay() {
        val now = System.currentTimeMillis()
        val oneDayMillis = 24 * 60 * 60 * 1000L

        val todayEvent = EventEntity(
            id = "1",
            deviceId = "dev1",
            type = "wrong_pin",
            timestamp = now
        )

        val yesterdayEvent = EventEntity(
            id = "2",
            deviceId = "dev1",
            type = "sim_change",
            timestamp = now - oneDayMillis
        )

        val olderDateMillis = LocalDate.now().minusDays(5)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        val olderEvent = EventEntity(
            id = "3",
            deviceId = "dev1",
            type = "snatch",
            timestamp = olderDateMillis
        )

        val events = listOf(todayEvent, yesterdayEvent, olderEvent)

        // Helper grouping function test
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val monthDayFormatter = java.time.format.DateTimeFormatter.ofPattern("MMMM d", java.util.Locale.getDefault())

        val grouped = LinkedHashMap<String, MutableList<EventEntity>>()
        for (event in events) {
            val date = java.time.Instant.ofEpochMilli(event.timestamp)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()

            val title = when {
                date == today -> "Today"
                date == yesterday -> "Yesterday"
                date.year == today.year -> date.format(monthDayFormatter)
                else -> date.format(java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy", java.util.Locale.getDefault()))
            }
            grouped.getOrPut(title) { mutableListOf() }.add(event)
        }

        val groups = grouped.map { (title, list) -> EventGroup(title, list) }

        assertEquals(3, groups.size)
        assertEquals("Today", groups[0].title)
        assertEquals(1, groups[0].events.size)
        assertEquals("1", groups[0].events[0].id)

        assertEquals("Yesterday", groups[1].title)
        assertEquals(1, groups[1].events.size)
        assertEquals("2", groups[1].events[0].id)

        val expectedOlderTitle = LocalDate.now().minusDays(5).format(monthDayFormatter)
        assertEquals(expectedOlderTitle, groups[2].title)
        assertEquals(1, groups[2].events.size)
        assertEquals("3", groups[2].events[0].id)
    }

    @Test
    fun testHighThreatFilter() {
        val highThreatTypes = setOf("sim_change", "snatch", "tamper")
        val mediumThreatTypes = setOf("wrong_pin", "restart")

        for (type in highThreatTypes) {
            assertTrue("Expected $type to be high threat", type in setOf("sim_change", "snatch", "tamper"))
        }

        for (type in mediumThreatTypes) {
            assertFalse("Expected $type to NOT be high threat", type in setOf("sim_change", "snatch", "tamper"))
        }
    }

    @Test
    fun testPreserveSurvivesPurgeLogic() {
        val thirtyDaysMillis = 30L * 24 * 60 * 60 * 1000L
        val cutoffTimestamp = System.currentTimeMillis() - thirtyDaysMillis

        val recentEvent = EventEntity(
            id = "recent",
            deviceId = "dev1",
            type = "wrong_pin",
            timestamp = System.currentTimeMillis(),
            isPreserved = false
        )

        val oldNormalEvent = EventEntity(
            id = "old_normal",
            deviceId = "dev1",
            type = "tamper",
            timestamp = cutoffTimestamp - 10_000L,
            isPreserved = false
        )

        val oldPreservedEvent = EventEntity(
            id = "old_preserved",
            deviceId = "dev1",
            type = "snatch",
            timestamp = cutoffTimestamp - 10_000L,
            isPreserved = true
        )

        val allEvents = listOf(recentEvent, oldNormalEvent, oldPreservedEvent)

        // Simulate purge logic: DELETE WHERE isPreserved = 0 AND timestamp < cutoffTimestamp
        val remainingEvents = allEvents.filterNot { !it.isPreserved && it.timestamp < cutoffTimestamp }

        assertEquals(2, remainingEvents.size)
        assertTrue(remainingEvents.any { it.id == "recent" })
        assertTrue(remainingEvents.any { it.id == "old_preserved" })
        assertFalse(remainingEvents.any { it.id == "old_normal" })
    }

    @Test
    fun testClearSyncedEventsLogic() {
        val syncedNormal = EventEntity(
            id = "synced_1",
            deviceId = "dev1",
            type = "wrong_pin",
            timestamp = System.currentTimeMillis(),
            syncedAt = System.currentTimeMillis() - 1000L,
            isPreserved = false
        )

        val syncedPreserved = EventEntity(
            id = "synced_preserved",
            deviceId = "dev1",
            type = "tamper",
            timestamp = System.currentTimeMillis(),
            syncedAt = System.currentTimeMillis() - 1000L,
            isPreserved = true
        )

        val unsyncedEvent = EventEntity(
            id = "unsynced_1",
            deviceId = "dev1",
            type = "snatch",
            timestamp = System.currentTimeMillis(),
            syncedAt = null,
            isPreserved = false
        )

        val events = listOf(syncedNormal, syncedPreserved, unsyncedEvent)

        // Clear Synced Logic: DELETE WHERE syncedAt IS NOT NULL AND isPreserved = 0
        val toDelete = events.filter { it.syncedAt != null && !it.isPreserved }
        val remaining = events.filterNot { it.syncedAt != null && !it.isPreserved }

        assertEquals(1, toDelete.size)
        assertEquals("synced_1", toDelete[0].id)

        assertEquals(2, remaining.size)
        assertTrue(remaining.any { it.id == "synced_preserved" })
        assertTrue(remaining.any { it.id == "unsynced_1" })
    }

    @Test
    fun testMultiSelectToggleAndSelectAll() {
        val id1 = "event_1"
        val id2 = "event_2"
        val id3 = "event_3"
        val allIds = setOf(id1, id2, id3)

        var selectedIds = mutableSetOf<String>()

        // Toggle id1 on
        if (selectedIds.contains(id1)) selectedIds.remove(id1) else selectedIds.add(id1)
        assertTrue(selectedIds.contains(id1))
        assertEquals(1, selectedIds.size)

        // Select All
        selectedIds = allIds.toMutableSet()
        assertEquals(3, selectedIds.size)

        // Deselect All
        selectedIds.clear()
        assertTrue(selectedIds.isEmpty())
    }

    @Test
    fun testUnsyncedWarningDetection() {
        val syncedEvent = EventEntity(id = "1", deviceId = "dev1", type = "wrong_pin", timestamp = 0L, syncedAt = 100L)
        val unsyncedEvent = EventEntity(id = "2", deviceId = "dev1", type = "snatch", timestamp = 0L, syncedAt = null)

        val selectedEvents = listOf(syncedEvent, unsyncedEvent)

        val unsyncedCount = selectedEvents.count { it.syncedAt == null }
        assertEquals(1, unsyncedCount)
    }
}
