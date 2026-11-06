package com.blink.launcher.feature.launcher.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.blink.launcher.core.data.stats.StatsSummary
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/** Private stats: time-to-launch per source (the north-star metric), replay hit rate, slot churn. */
@Composable
fun StatsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val stats by produceState<StatsSummary?>(null) { value = vm.stats() }
    StatsContent(stats, onBack)
}

/** Stateless stats page in the same card style as Settings; [stats] is null while loading. */
@Composable
fun StatsContent(
    stats: StatsSummary?,
    onBack: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth().padding(tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back),
                    )
                }
                Text(stringResource(R.string.settings_stats), style = MaterialTheme.typography.titleLarge)
            }
            val s = stats
            if (s == null) {
                CircularProgressIndicator(Modifier.padding(tokens.spaceXl).align(Alignment.CenterHorizontally))
                return@Column
            }
            val percent = NumberFormat.getPercentInstance()
            val decimal = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }
            StatGroup(R.string.stats_group_time) {
                Line(
                    pluralStringResource(R.plurals.stats_window, s.days, s.days),
                    pluralStringResource(R.plurals.stats_launches_value, s.launches, s.launches),
                )
                Line(stringResource(R.string.stats_median), ms(s.medianMs))
                Line(stringResource(R.string.stats_p95), ms(s.p95Ms))
            }
            StatGroup(R.string.stats_group_suggestions) {
                Line(stringResource(R.string.stats_hit5), percent.format(s.replay.hitAt5))
                Line(stringResource(R.string.stats_hit1), percent.format(s.replay.hitAt1))
                Line(stringResource(R.string.stats_mrr), decimal.format(s.replay.mrr))
                Line(stringResource(R.string.stats_churn), decimal.format(s.replay.churnPerDay))
                Line(
                    stringResource(R.string.stats_last_fit),
                    if (s.lastFitAt == 0L) {
                        stringResource(R.string.stats_never)
                    } else {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.lastFitAt)) + " · " +
                            stringResource(if (s.lastFitAccepted) R.string.stats_fit_accepted else R.string.stats_fit_kept)
                    },
                )
            }
            if (s.perSource.isNotEmpty()) {
                StatGroup(R.string.stats_group_sources) {
                    s.perSource.forEach { src ->
                        Line(
                            stringResource(src.source.labelRes()),
                            stringResource(R.string.stats_source_value, src.launches, ms(src.medianMs), ms(src.p95Ms)),
                        )
                    }
                }
            }
            Spacer(Modifier.height(tokens.spaceXl))
        }
    }
}

/** A titled card of stat lines, matching the Settings groups. */
@Composable
private fun StatGroup(
    title: Int,
    content: @Composable () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = tokens.spaceXl, end = tokens.spaceXl, top = tokens.spaceL, bottom = tokens.spaceS),
    )
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spaceL),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = tokens.spaceXs)) { content() }
    }
}

@Composable
private fun ms(value: Long?): String = value?.let { stringResource(R.string.stats_seconds, it / 1000.0) } ?: "—"

@Composable
private fun Line(
    label: String,
    value: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(BlinkTheme.tokens.spaceM))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

private fun LaunchSource.labelRes(): Int =
    when (this) {
        LaunchSource.Gesture -> R.string.source_gesture
        LaunchSource.LetterRail -> R.string.source_rail
        LaunchSource.Dock -> R.string.source_dock
        LaunchSource.Search -> R.string.source_search
        LaunchSource.Drawer -> R.string.source_drawer
        LaunchSource.Widget -> R.string.source_widget
        LaunchSource.Shortcut -> R.string.source_shortcut
        LaunchSource.PredictionRow -> R.string.source_row
        LaunchSource.Voice -> R.string.voice_title
        LaunchSource.Usage -> R.string.source_usage
    }
