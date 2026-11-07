package com.blink.launcher.feature.launcher.voice

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.blink.launcher.core.prediction.voice.VoiceQuestion
import com.blink.launcher.feature.launcher.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import javax.inject.Inject

/** Answers [VoiceQuestion]s from the phone itself, in the phone's language and clock format. */
class VoiceQuestionAnswers
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun answer(
            question: VoiceQuestion,
            now: Long = System.currentTimeMillis(),
        ): String =
            when (question) {
                VoiceQuestion.Time -> context.getString(R.string.voice_answer_time, time(now))
                VoiceQuestion.Date -> context.getString(R.string.voice_answer_date, date(now))
                VoiceQuestion.Battery -> battery()
                VoiceQuestion.Alarm -> alarm(now)
            }

        private fun locale() = context.resources.configuration.locales[0]

        /** 12- or 24-hour as the phone is set. */
        private fun time(millis: Long): String = DateFormat.getTimeFormat(context).format(Date(millis))

        /** "Saturday, November 7, 2026" / "יום שבת, 7 בנובמבר 2026". */
        private fun date(millis: Long): String =
            DateTimeFormatter
                .ofLocalizedDate(FormatStyle.FULL)
                .withLocale(locale())
                .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

        private fun battery(): String {
            val manager = context.getSystemService(BatteryManager::class.java)
            val level =
                manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
                    ?: stickyLevel()
                    ?: return context.getString(R.string.voice_answer_battery_unknown)
            val charging = manager?.isCharging == true
            return context.getString(if (charging) R.string.voice_answer_battery_charging else R.string.voice_answer_battery, level)
        }

        /** Fallback for phones whose BatteryManager property is missing. */
        private fun stickyLevel(): Int? {
            val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
            val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            return if (level >= 0 && scale > 0) level * 100 / scale else null
        }

        private fun alarm(now: Long): String {
            val next =
                context
                    .getSystemService(AlarmManager::class.java)
                    ?.nextAlarmClock
                    ?.triggerTime
                    ?.takeIf { it > now }
                    ?: return context.getString(R.string.voice_answer_no_alarm)
            val zone = ZoneId.systemDefault()
            val days =
                java.time.temporal.ChronoUnit.DAYS.between(
                    Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),
                    Instant.ofEpochMilli(next).atZone(zone).toLocalDate(),
                )
            val clock = time(next)
            return when (days) {
                0L -> {
                    context.getString(R.string.voice_answer_alarm_today, clock)
                }

                1L -> {
                    context.getString(R.string.voice_answer_alarm_tomorrow, clock)
                }

                else -> {
                    val day = DateUtils.formatDateTime(context, next, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE)
                    context.getString(R.string.voice_answer_alarm_on, day, clock)
                }
            }
        }
    }
