package mw.phoneguard.app.services

import android.content.Context
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import mw.phoneguard.app.data.storage.TokenStore
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AppSessionManagerTest {

    private lateinit var context: Context
    private lateinit var tokenStore: TokenStore

    @BeforeEach
    fun setUp() {
        context = mockk(relaxed = true)
        tokenStore = mockk(relaxed = true)

        mockkObject(TokenStore.Companion)
        every { TokenStore.get(context) } returns tokenStore

        AppSessionManager.clear()
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        unmockkAll()
    }

    @Test
    fun testInitialStateUnlocked() {
        assertTrue(AppSessionManager.isUnlocked.value)
    }

    @Test
    fun testLockAndUnlockWithCorrectPin() {
        every { tokenStore.getAppPin() } returns "1234"

        AppSessionManager.lock()
        assertFalse(AppSessionManager.isUnlocked.value)

        val success = AppSessionManager.unlock("1234", context)
        assertTrue(success)
        assertTrue(AppSessionManager.isUnlocked.value)
    }

    @Test
    fun testUnlockWithIncorrectPin() {
        every { tokenStore.getAppPin() } returns "1234"
        every { tokenStore.incrementPinFailedAttempts() } returns 1

        AppSessionManager.lock()
        assertFalse(AppSessionManager.isUnlocked.value)

        val success = AppSessionManager.unlock("9999", context)
        assertFalse(success)
        assertFalse(AppSessionManager.isUnlocked.value)
    }

    @Test
    fun testBackgroundExpiryTriggersLock() {
        AppSessionManager.touch()
        // Simulate backgrounding > 15 seconds ago
        val field = AppSessionManager::class.java.getDeclaredField("lastBackgroundTimestamp")
        field.isAccessible = true
        field.set(AppSessionManager, System.currentTimeMillis() - 20_000L)

        AppSessionManager.checkExpiry()
        assertFalse(AppSessionManager.isUnlocked.value)
    }
}
