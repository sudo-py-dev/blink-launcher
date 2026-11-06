package com.blink.launcher.feature.launcher.settings

import android.content.ClipData
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.data.crash.CrashLog
import com.blink.launcher.core.data.crash.CrashReport
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.BlinkMotion
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Bug reports kept on this phone: a list, and one clean page per report with its summary, device
 * facts and stack trace. Share, copy and delete act on one report or all of them.
 */
@Composable
fun BugReportsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var reports by remember { mutableStateOf<ImmutableList<CrashReport>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        reports = withContext(Dispatchers.IO) { systemCall(emptyList()) { CrashLog.reports(context) } }.toImmutableList()
    }
    val open = reports?.firstOrNull { it.id == openId }
    BackHandler { if (openId != null) openId = null else onBack() }

    fun share(list: List<CrashReport>) {
        scope.launch {
            val intent = withContext(Dispatchers.IO) { systemCall(null) { CrashLog.shareIntent(context, list) } }
            intent?.let { runCatching { context.startActivity(it) } }
        }
    }

    fun delete(action: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { systemCall(Unit, action) }
            openId = null
            reload++
        }
    }

    AnimatedContent(
        targetState = open,
        transitionSpec = { BlinkMotion.fadeThrough() },
        contentKey = { it?.id },
        label = "bug-report",
    ) { shown ->
        if (shown == null) {
            BugReportsContent(
                reports = reports,
                onBack = onBack,
                onOpen = { openId = it.id },
                onShareAll = { reports?.let(::share) },
                onDeleteAll = { confirmClear = true },
            )
        } else {
            BugReportContent(
                report = shown,
                onBack = { openId = null },
                onShare = { share(listOf(shown)) },
                onCopy = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Blink bug report", shown.raw)))
                        // Android 13+ confirms copies itself.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast.makeText(context, R.string.bug_report_copied, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onDelete = { delete { CrashLog.delete(context, shown.id) } },
            )
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.bug_reports_delete_all)) },
            text = { Text(stringResource(R.string.bug_reports_delete_all_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    delete { CrashLog.clear(context) }
                }) { Text(stringResource(R.string.bug_report_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

/** Stateless list of reports, newest first; [reports] is null while loading. Previewable. */
@Composable
fun BugReportsContent(
    reports: ImmutableList<CrashReport>?,
    onBack: () -> Unit,
    onOpen: (CrashReport) -> Unit,
    onShareAll: () -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = BlinkTheme.tokens
    FullScreenPage(
        R.string.bug_reports_title,
        onBack,
        modifier = modifier,
        actions = {
            if (!reports.isNullOrEmpty()) {
                ActionIcon(Icons.Rounded.Share, R.string.bug_report_share_all, onShareAll)
                ActionIcon(Icons.Rounded.DeleteSweep, R.string.bug_reports_delete_all, onDeleteAll)
            }
        },
    ) { padding ->
        when {
            reports == null -> {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }

            reports.isEmpty() -> {
                EmptyReports(padding)
            }

            else -> {
                LazyColumn(
                    contentPadding =
                        PaddingValues(
                            top = padding.calculateTopPadding() + tokens.spaceS,
                            bottom = padding.calculateBottomPadding() + tokens.spaceXl,
                        ),
                    verticalArrangement = Arrangement.spacedBy(tokens.spaceS),
                ) {
                    item { PrivacyNote() }
                    items(reports, key = { it.id }) { report -> ReportRow(report) { onOpen(report) } }
                }
            }
        }
    }
}

/** Stateless page for one report. Previewable. */
@Composable
fun BugReportContent(
    report: CrashReport,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = BlinkTheme.tokens
    FullScreenPage(
        R.string.bug_report_title,
        onBack,
        modifier = modifier,
        actions = {
            ActionIcon(Icons.Rounded.ContentCopy, R.string.bug_report_copy, onCopy)
            ActionIcon(Icons.Rounded.Share, R.string.bug_report_share, onShare)
            ActionIcon(Icons.Rounded.Delete, R.string.bug_report_delete, onDelete)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            Headline(report)
            Section(R.string.bug_report_section_summary) {
                Field(stringResource(R.string.bug_report_when), formatTime(report.time))
                Field(stringResource(R.string.bug_report_kind), stringResource(report.kind.label()))
                Field(stringResource(R.string.bug_report_error), report.error, technical = true)
                report.rootCause?.let { Field(stringResource(R.string.bug_report_cause), it, technical = true) }
                if (report.thread.isNotEmpty()) Field(stringResource(R.string.bug_report_thread), report.thread, technical = true)
            }
            if (report.device.isNotEmpty()) {
                Section(R.string.bug_report_section_device) {
                    report.device.forEach { (key, value) -> Field(deviceLabel(key), value, technical = true) }
                }
            }
            Section(R.string.bug_report_section_trace) { Trace(report.trace) }
            Spacer(Modifier.height(tokens.spaceXl))
        }
    }
}

@Composable
private fun ActionIcon(
    icon: ImageVector,
    label: Int,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(label)) }
}

@Composable
private fun EmptyReports(padding: PaddingValues) {
    val tokens = BlinkTheme.tokens
    Column(
        Modifier.fillMaxSize().padding(padding).padding(tokens.spaceXl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.HealthAndSafety,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(tokens.iconM),
        )
        Spacer(Modifier.height(tokens.spaceL))
        Text(stringResource(R.string.bug_reports_empty_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(tokens.spaceS))
        Text(
            stringResource(R.string.bug_reports_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PrivacyNote() {
    val tokens = BlinkTheme.tokens
    Text(
        stringResource(R.string.bug_reports_privacy),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = tokens.spaceXl, vertical = tokens.spaceS),
    )
}

@Composable
private fun ReportRow(
    report: CrashReport,
    onClick: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spaceL),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(tokens.spaceL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KindBadge(report.kind)
            Spacer(Modifier.width(tokens.spaceL))
            Column(Modifier.weight(1f)) {
                Text(report.errorName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    report.message.ifEmpty { stringResource(R.string.bug_report_no_message) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(tokens.spaceXs))
                Text(
                    stringResource(report.kind.label()) + " · " + formatTime(report.time),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun KindBadge(kind: CrashReport.Kind) {
    val crash = kind == CrashReport.Kind.Crash
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .background(if (crash) colors.errorContainer else colors.tertiaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (crash) Icons.Rounded.BugReport else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (crash) colors.onErrorContainer else colors.onTertiaryContainer,
        )
    }
}

@Composable
private fun Headline(report: CrashReport) {
    val tokens = BlinkTheme.tokens
    Row(Modifier.padding(horizontal = tokens.spaceXl, vertical = tokens.spaceL), verticalAlignment = Alignment.CenterVertically) {
        KindBadge(report.kind)
        Spacer(Modifier.width(tokens.spaceL))
        Column(Modifier.weight(1f)) {
            Text(report.errorName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(
                report.message.ifEmpty { stringResource(R.string.bug_report_no_message) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Section(
    title: Int,
    content: @Composable () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier =
            Modifier
                .padding(start = tokens.spaceXl, end = tokens.spaceXl, top = tokens.spaceL, bottom = tokens.spaceS)
                .semantics { heading() },
    )
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spaceL),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = tokens.spaceS)) { content() }
    }
}

/** A label above its value; technical values stay left-to-right and can be selected. */
@Composable
private fun Field(
    label: String,
    value: String,
    technical: Boolean = false,
) {
    val tokens = BlinkTheme.tokens
    Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spaceL, vertical = tokens.spaceXs)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (technical) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                SelectionContainer(Modifier.fillMaxWidth()) {
                    Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
                }
            }
        } else {
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The stack trace, monospace and unwrapped; Blink's own frames and causes stand out. */
@Composable
private fun Trace(trace: String) {
    val tokens = BlinkTheme.tokens
    val colors = MaterialTheme.colorScheme
    val text = remember(trace, colors) { highlight(trace.trimEnd(), colors.primary, colors.error) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        SelectionContainer {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = tokens.spaceL, vertical = tokens.spaceXs),
            )
        }
    }
}

private fun highlight(
    trace: String,
    own: androidx.compose.ui.graphics.Color,
    cause: androidx.compose.ui.graphics.Color,
): AnnotatedString =
    buildAnnotatedString {
        trace.lines().forEachIndexed { i, line ->
            if (i > 0) append('\n')
            val style =
                when {
                    i == 0 || line.startsWith("Caused by:") -> SpanStyle(color = cause, fontWeight = FontWeight.Bold)
                    "com.blink." in line -> SpanStyle(color = own, fontWeight = FontWeight.Medium)
                    else -> null
                }
            if (style == null) append(line) else withStyle(style) { append(line) }
        }
    }

private fun CrashReport.Kind.label(): Int =
    when (this) {
        CrashReport.Kind.Crash -> R.string.bug_report_kind_crash
        CrashReport.Kind.Handled -> R.string.bug_report_kind_handled
    }

/** Translated names for the device facts; unknown keys (from newer reports) show as stored. */
@Composable
private fun deviceLabel(key: String): String =
    when (key) {
        "app" -> stringResource(R.string.bug_report_app)
        "installer" -> stringResource(R.string.bug_report_installer)
        "voice model" -> stringResource(R.string.bug_report_voice_model)
        "android" -> stringResource(R.string.bug_report_android)
        "device" -> stringResource(R.string.bug_report_device)
        "brand" -> stringResource(R.string.bug_report_brand)
        "rom" -> stringResource(R.string.bug_report_rom)
        "abi" -> stringResource(R.string.bug_report_abi)
        "memory" -> stringResource(R.string.bug_report_memory)
        "app heap" -> stringResource(R.string.bug_report_heap)
        "storage free" -> stringResource(R.string.bug_report_storage)
        "screen" -> stringResource(R.string.bug_report_screen)
        "theme" -> stringResource(R.string.bug_report_theme)
        "language" -> stringResource(R.string.bug_report_language)
        "battery saver" -> stringResource(R.string.bug_report_battery_saver)
        "default home" -> stringResource(R.string.bug_report_default_home)
        "running for" -> stringResource(R.string.bug_report_running_for)
        else -> key
    }

private fun formatTime(time: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

/** Sample reports for previews and the screenshot gallery. */
internal fun sampleReports(): ImmutableList<CrashReport> =
    persistentListOf(
        CrashReport(
            id = "crash-1762430000000.txt",
            time = 1_762_430_000_000,
            kind = CrashReport.Kind.Crash,
            thread = "main",
            error = "java.lang.IllegalStateException",
            message = "Widget host is not listening",
            rootCause = null,
            device =
                listOf(
                    "app" to "0.3.0-beta (5) release",
                    "android" to "16 (API 36), security patch 2026-10-05",
                    "device" to "Xiaomi 2511FPC34G (tide)",
                    "memory" to "7.6 GB, 2.1 GB free",
                    "screen" to "393×873 dp, 440 dpi, font ×1.0, portrait",
                ),
            trace =
                "java.lang.IllegalStateException: Widget host is not listening\n" +
                    "\tat com.blink.launcher.core.data.widgets.WidgetHostRepository.create(WidgetHostRepository.kt:88)\n" +
                    "\tat android.os.Handler.dispatchMessage(Handler.java:102)",
            raw = "",
        ),
        CrashReport(
            id = "crash-1762420000000.txt",
            time = 1_762_420_000_000,
            kind = CrashReport.Kind.Handled,
            thread = "DefaultDispatcher-worker-2",
            error = "android.os.DeadObjectException",
            message = "",
            rootCause = null,
            device = emptyList(),
            trace = "android.os.DeadObjectException\n\tat android.os.BinderProxy.transactNative(Native Method)",
            raw = "",
        ),
    )
