package mw.phoneguard.app.services

import android.content.Context
import android.content.Intent
import android.util.Log
import io.mockk.*
import mw.phoneguard.app.data.storage.TokenStore
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class BootReceiverTest {

    private lateinit var context: Context
    private lateinit var tokenStore: TokenStore

    @BeforeEach
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any() as String) } returns 0
        every { Log.w(any(), any(), any()) } returns 0
        every { Log.e(any(), any() as String) } returns 0
        every { Log.e(any(), any(), any()) } returns 0

        context = mockk(relaxed = true)
        every { context.applicationContext } returns context

        tokenStore = mockk(relaxed = true)
        mockkObject(TokenStore.Companion)
        every { TokenStore.get(any()) } returns tokenStore

        mockkObject(PhoneGuardService)
        every { PhoneGuardService.start(any()) } returns Unit
        every { PhoneGuardService.startOnBoot(any()) } returns Unit

        mockkObject(ServiceKeepAliveWorker)
        every { ServiceKeepAliveWorker.schedulePeriodic(any()) } returns Unit

        context = mockk(relaxed = true)
        every { context.applicationContext } returns context
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        unmockkAll()
    }

    @Test
    fun `test onReceive calls startOnBoot for device boot action`() {
        every { tokenStore.hasUserSession() } returns true
        every { tokenStore.hasDeviceRegistered() } returns true

        val intent = mockk<Intent>()
        every { intent.action } returns Intent.ACTION_BOOT_COMPLETED
        val receiver = BootReceiver()

        receiver.onReceive(context, intent)

        verify(exactly = 1) { PhoneGuardService.startOnBoot(context) }
        verify(exactly = 0) { PhoneGuardService.start(context) }
        verify(exactly = 1) { ServiceKeepAliveWorker.schedulePeriodic(context) }
    }

    @Test
    fun `test onReceive calls start without boot action for package replaced`() {
        every { tokenStore.hasUserSession() } returns true
        every { tokenStore.hasDeviceRegistered() } returns true

        val intent = mockk<Intent>()
        every { intent.action } returns Intent.ACTION_MY_PACKAGE_REPLACED
        val receiver = BootReceiver()

        receiver.onReceive(context, intent)

        verify(exactly = 0) { PhoneGuardService.startOnBoot(context) }
        verify(exactly = 1) { PhoneGuardService.start(context) }
        verify(exactly = 1) { ServiceKeepAliveWorker.schedulePeriodic(context) }
    }

    @Test
    fun `test onReceive does nothing when user not logged in`() {
        every { tokenStore.hasUserSession() } returns false
        every { tokenStore.hasDeviceRegistered() } returns false

        val intent = mockk<Intent>()
        every { intent.action } returns Intent.ACTION_BOOT_COMPLETED
        val receiver = BootReceiver()

        receiver.onReceive(context, intent)

        verify(exactly = 0) { PhoneGuardService.startOnBoot(any()) }
        verify(exactly = 0) { PhoneGuardService.start(any()) }
    }
}
