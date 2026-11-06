package com.blink.launcher.feature.launcher.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.provider.AlarmClock
import android.provider.MediaStore
import com.blink.launcher.core.prediction.voice.VoiceActivity
import com.blink.launcher.feature.launcher.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Carries out a [VoiceActivity] through the phone's own apps (camera, clock) or the torch. */
@Singleton
class VoiceActivityRunner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val cameras by lazy { context.getSystemService(CameraManager::class.java) }

        /** The back camera with a flash unit; null on phones without one. */
        private val torchCamera: String? by lazy {
            runCatching {
                val manager = cameras ?: return@runCatching null
                manager.cameraIdList.firstOrNull { id ->
                    val c = manager.getCameraCharacteristics(id)
                    c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }
            }.getOrNull()
        }

        fun hasTorch(): Boolean = torchCamera != null

        /** The question asked aloud before acting, in the app's language. */
        fun prompt(activity: VoiceActivity): String =
            when (activity) {
                VoiceActivity.Selfie -> {
                    context.getString(R.string.voice_confirm_selfie)
                }

                VoiceActivity.Photo -> {
                    context.getString(R.string.voice_confirm_photo)
                }

                VoiceActivity.Video -> {
                    context.getString(R.string.voice_confirm_video)
                }

                is VoiceActivity.Alarm -> {
                    val (hour, minute) = clock(activity)
                    if (hour == null) {
                        context.getString(R.string.voice_confirm_alarm)
                    } else {
                        context.getString(
                            R.string.voice_confirm_alarm_at,
                            String.format(Locale.ROOT, "%d:%02d", hour, minute ?: 0),
                        )
                    }
                }

                is VoiceActivity.Timer -> {
                    activity.seconds?.let { context.getString(R.string.voice_confirm_timer_for, duration(it)) }
                        ?: context.getString(R.string.voice_confirm_timer)
                }

                is VoiceActivity.Flashlight -> {
                    context.getString(if (activity.on) R.string.voice_confirm_flash_on else R.string.voice_confirm_flash_off)
                }
            }

        fun run(activity: VoiceActivity): Boolean =
            when (activity) {
                VoiceActivity.Selfie -> {
                    start(
                        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                            // Not a platform API; each camera app reads one of these, so all are set.
                            .putExtra("android.intent.extras.CAMERA_FACING", 1)
                            .putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                            .putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                            .putExtra("com.google.assistant.extra.USE_FRONT_CAMERA", true),
                    )
                }

                VoiceActivity.Photo -> {
                    start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                }

                VoiceActivity.Video -> {
                    start(Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA))
                }

                is VoiceActivity.Alarm -> {
                    start(
                        Intent(AlarmClock.ACTION_SET_ALARM).apply {
                            val (hour, minute) = clock(activity)
                            hour?.let {
                                putExtra(AlarmClock.EXTRA_HOUR, it)
                                putExtra(AlarmClock.EXTRA_MINUTES, minute ?: 0)
                            }
                        },
                    )
                }

                is VoiceActivity.Timer -> {
                    start(
                        Intent(AlarmClock.ACTION_SET_TIMER).apply {
                            activity.seconds?.let {
                                putExtra(AlarmClock.EXTRA_LENGTH, it)
                                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                            }
                        },
                    )
                }

                is VoiceActivity.Flashlight -> {
                    val id = torchCamera
                    id != null && runCatching { cameras?.setTorchMode(id, activity.on) }.isSuccess
                }
            }

        /** A relative alarm ("in 40 minutes") becomes the clock time it lands on. */
        private fun clock(alarm: VoiceActivity.Alarm): Pair<Int?, Int?> {
            val inSeconds = alarm.inSeconds ?: return alarm.hour to alarm.minute
            val at =
                java.util.Calendar
                    .getInstance()
                    .apply { add(java.util.Calendar.SECOND, inSeconds) }
            return at.get(java.util.Calendar.HOUR_OF_DAY) to at.get(java.util.Calendar.MINUTE)
        }

        private fun duration(seconds: Int): String {
            val locale = context.resources.configuration.locales[0]
            val h = seconds / 3600
            val m = seconds % 3600 / 60
            val s = seconds % 60
            val parts =
                buildList {
                    if (h > 0) add(Measure(h, MeasureUnit.HOUR))
                    if (m > 0) add(Measure(m, MeasureUnit.MINUTE))
                    if (s > 0) add(Measure(s, MeasureUnit.SECOND))
                }
            return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
        }

        private fun start(intent: Intent): Boolean =
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
    }
