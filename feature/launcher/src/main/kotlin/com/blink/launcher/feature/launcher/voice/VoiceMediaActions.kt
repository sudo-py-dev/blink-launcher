package com.blink.launcher.feature.launcher.voice

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.prediction.voice.MediaApp
import com.blink.launcher.core.prediction.voice.NavigationApp
import com.blink.launcher.core.prediction.voice.VolumeChange
import com.blink.launcher.feature.launcher.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Hands media, maps and weather requests to the apps that do them (YouTube, Spotify, Waze,
 * Google Maps, the web search app); Blink itself has no internet access. Volume is changed here.
 */
class VoiceMediaActions
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val apps: AppsRepository,
    ) {
        private fun installed(packageName: String) = apps.apps.value.any { it.key.packageName == packageName }

        /** The installed app's own label ("Waze", "מפות"), for the question asked aloud. */
        fun label(app: NavigationApp): String =
            apps.apps.value
                .firstOrNull { it.key.packageName == app.packageName }
                ?.label ?: app.name

        private fun start(intent: Intent): Boolean =
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }

        private fun launch(packageName: String): Boolean =
            context.packageManager.getLaunchIntentForPackage(packageName)?.let(::start) ?: false

        /**
         * Spotify and YouTube Music play the best match; YouTube (the default) opens its results,
         * then the YouTube website if the app is missing.
         */
        fun play(
            query: String?,
            app: MediaApp?,
        ): Boolean {
            val target = app?.takeIf { installed(it.packageName) } ?: MediaApp.YouTube
            if (query == null) return launch(target.packageName) || start(Intent(Intent.ACTION_VIEW, YOUTUBE.toUri()))
            if (target != MediaApp.YouTube) {
                val played =
                    start(
                        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                            .setPackage(target.packageName)
                            .putExtra(SearchManager.QUERY, query),
                    )
                if (played) return true
            }
            return start(Intent(Intent.ACTION_SEARCH).setPackage(MediaApp.YouTube.packageName).putExtra(SearchManager.QUERY, query)) ||
                start(Intent(Intent.ACTION_VIEW, ("$YOUTUBE/results?search_query=" + Uri.encode(query)).toUri()))
        }

        /** The named app if installed; otherwise Waze, then Google Maps; null: any maps app. */
        fun navigationApp(named: NavigationApp?): NavigationApp? =
            named?.takeIf { installed(it.packageName) }
                ?: listOf(NavigationApp.Waze, NavigationApp.GoogleMaps).firstOrNull { installed(it.packageName) }

        fun navigate(
            destination: String,
            app: NavigationApp?,
        ): Boolean {
            val place = Uri.encode(destination)
            val direct =
                when (app) {
                    NavigationApp.Waze -> {
                        start(
                            Intent(Intent.ACTION_VIEW, "https://waze.com/ul?q=$place&navigate=yes".toUri()).setPackage(app.packageName),
                        )
                    }

                    NavigationApp.GoogleMaps -> {
                        start(Intent(Intent.ACTION_VIEW, "google.navigation:q=$place".toUri()).setPackage(app.packageName))
                    }

                    null -> {
                        false
                    }
                }
            return direct || start(Intent(Intent.ACTION_VIEW, "geo:0,0?q=$place".toUri()))
        }

        /** Google Maps searches around the user's location; any maps app or the web otherwise. */
        fun nearby(place: String): Boolean {
            val uri = ("geo:0,0?q=" + Uri.encode(place)).toUri()
            return start(Intent(Intent.ACTION_VIEW, uri).setPackage(NavigationApp.GoogleMaps.packageName)) ||
                start(Intent(Intent.ACTION_VIEW, uri)) ||
                start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, context.getString(R.string.voice_nearby_query, place)))
        }

        /** A web search for the weather; without a place, the search app uses the phone's location. */
        fun weather(place: String?): Boolean {
            val query =
                if (place ==
                    null
                ) {
                    context.getString(R.string.voice_weather_here)
                } else {
                    context.getString(R.string.voice_weather_in, place)
                }
            return start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query))
        }

        /** Media volume, with the system's volume panel so the change is visible. */
        fun volume(change: VolumeChange): Boolean {
            val audio = context.getSystemService(AudioManager::class.java) ?: return false
            val direction =
                when (change) {
                    VolumeChange.Up -> AudioManager.ADJUST_RAISE
                    VolumeChange.Down -> AudioManager.ADJUST_LOWER
                    VolumeChange.Mute -> AudioManager.ADJUST_MUTE
                }
            return runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI) }.isSuccess
        }

        private companion object {
            const val YOUTUBE = "https://www.youtube.com"
        }
    }
