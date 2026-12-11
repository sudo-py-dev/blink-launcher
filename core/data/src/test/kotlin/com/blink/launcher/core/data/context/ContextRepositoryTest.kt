package com.blink.launcher.core.data.context

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ContextRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val battery = shadowOf(context.getSystemService(BatteryManager::class.java))

    @Test fun chargingThatStartsAfterThePlugIsSeen() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repository = ContextRepository(context, scope)
        shadowOf(Looper.getMainLooper()).idle()

        // Plugged in: Android does not call it charging yet.
        battery.setIsCharging(false)
        context.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(repository.current.value.charging)

        // A moment later the level rises and Android says so.
        battery.setIsCharging(true)
        context.sendBroadcast(Intent(BatteryManager.ACTION_CHARGING))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(repository.current.value.charging)

        battery.setIsCharging(false)
        context.sendBroadcast(Intent(BatteryManager.ACTION_DISCHARGING))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(repository.current.value.charging)
        scope.cancel()
    }
}
