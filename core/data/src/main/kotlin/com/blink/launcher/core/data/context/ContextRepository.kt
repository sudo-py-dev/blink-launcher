package com.blink.launcher.core.data.context

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.prediction.LaunchContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Headset (wired or Bluetooth audio) and charging state: the context signal for prediction.
 * Reading audio outputs needs no permission, so BLUETOOTH_CONNECT is never requested.
 */
@Singleton
class ContextRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val audio = context.getSystemService(AudioManager::class.java)
        private val battery = context.getSystemService(BatteryManager::class.java)

        val current: StateFlow<LaunchContext> =
            callbackFlow {
                val audioCallback =
                    object : AudioDeviceCallback() {
                        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) {
                            trySend(Unit)
                        }

                        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) {
                            trySend(Unit)
                        }
                    }
                val power =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            c: Context,
                            intent: Intent,
                        ) {
                            trySend(Unit)
                        }
                    }
                audio.registerAudioDeviceCallback(audioCallback, Handler(Looper.getMainLooper()))
                // isCharging() only turns true some time after the plug goes in (once the level
                // rises); its changes come with CHARGING / DISCHARGING, so read it again then.
                val filter =
                    IntentFilter().apply {
                        addAction(Intent.ACTION_POWER_CONNECTED)
                        addAction(Intent.ACTION_POWER_DISCONNECTED)
                        addAction(BatteryManager.ACTION_CHARGING)
                        addAction(BatteryManager.ACTION_DISCHARGING)
                    }
                ContextCompat.registerReceiver(context, power, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                send(Unit)
                awaitClose {
                    audio.unregisterAudioDeviceCallback(audioCallback)
                    context.unregisterReceiver(power)
                }
            }.map { read() }
                .distinctUntilChanged()
                .stateIn(scope, SharingStarted.Eagerly, LaunchContext())

        fun read(): LaunchContext {
            val headset =
                runCatching {
                    audio
                        .getDevices(
                            AudioManager.GET_DEVICES_OUTPUTS,
                        ).any { it.type in HEADSET_TYPES }
                }.getOrDefault(false)
            return LaunchContext(headset = headset, charging = battery.isCharging)
        }

        private companion object {
            val HEADSET_TYPES =
                setOf(
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                )
        }
    }
