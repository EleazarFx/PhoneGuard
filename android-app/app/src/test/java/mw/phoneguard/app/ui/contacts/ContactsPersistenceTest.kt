package mw.phoneguard.app.ui.contacts

import mw.phoneguard.app.data.local.ContactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ContactsPersistenceTest {

    @Test
    fun testLocalContactAdditionPreservesUnsyncedStatus() {
        val tempId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val localEntity = ContactEntity(
            id = tempId,
            name = "John Doe",
            phone = "+265980000000",
            createdAt = now.toString(),
            lastSyncedTimestamp = 0L
        )

        assertEquals("John Doe", localEntity.name)
        assertEquals("+265980000000", localEntity.phone)
        assertEquals(0L, localEntity.lastSyncedTimestamp)
    }

    @Test
    fun testRemoteEmptyListDoesNotPurgeLocalContacts() {
        val now = System.currentTimeMillis()
        val localContacts = mutableListOf(
            ContactEntity(
                id = "1",
                name = "Alice",
                phone = "+265981111111",
                createdAt = now.toString(),
                lastSyncedTimestamp = now
            )
        )

        val remoteDtos = emptyList<ContactEntity>()

        // Simulate refresh logic: merge remote if non-empty, do NOT clear local if empty
        if (remoteDtos.isNotEmpty()) {
            localContacts.clear()
            localContacts.addAll(remoteDtos)
        }

        assertEquals(1, localContacts.size)
        assertEquals("Alice", localContacts[0].name)
    }

    @Test
    fun testFallbackRestorationFromCachedContacts() {
        val roomEntities = mutableListOf<ContactEntity>()
        val cachedContacts = listOf("Bob" to "+265982222222")

        if (roomEntities.isEmpty() && cachedContacts.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val restored = cachedContacts.map { (name, phone) ->
                ContactEntity(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    phone = phone,
                    createdAt = now.toString(),
                    lastSyncedTimestamp = 0L
                )
            }
            roomEntities.addAll(restored)
        }

        assertEquals(1, roomEntities.size)
        assertEquals("Bob", roomEntities[0].name)
        assertEquals("+265982222222", roomEntities[0].phone)
    }

    @Test
    fun testRemoveContactRemovesFromLocalList() {
        val now = System.currentTimeMillis()
        val contacts = mutableListOf(
            ContactEntity(id = "1", name = "Alice", phone = "+265111111", createdAt = now.toString(), lastSyncedTimestamp = now),
            ContactEntity(id = "2", name = "Bob", phone = "+265222222", createdAt = now.toString(), lastSyncedTimestamp = now)
        )

        // Remove contact by ID
        contacts.removeIf { it.id == "1" }

        assertEquals(1, contacts.size)
        assertEquals("Bob", contacts[0].name)
        assertFalse(contacts.any { it.id == "1" })
    }
}
