package com.blink.launcher.feature.launcher.voice.nlu

import android.content.Context
import android.util.Log
import com.blink.launcher.core.prediction.voice.VoiceCommand
import com.blink.launcher.core.prediction.voice.VoiceCommands
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Who decided a command. [Rejected]: the model flagged negation, cancellation or similar. */
enum class CommandSource { Model, Parser, Rejected }

data class Interpretation(
    val command: VoiceCommand,
    val source: CommandSource,
    val analysis: ModelAnalysis? = null,
)

/**
 * Beta: the on-device model decides first; the fixed-grammar parser covers what the model
 * does not accept. Downstream, people are still chosen by a tap, never called directly.
 */
@Singleton
class CommandInterpreter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val mutex = Mutex()
        private var model: CommandModel? = null
        private var loadFailed = false

        suspend fun interpret(text: String): Interpretation =
            withContext(Dispatchers.Default) {
                val analysis =
                    mutex.withLock {
                        val engine = load()
                        engine?.let {
                            runCatching { it.analyze(text) }
                                .onFailure { e ->
                                    Log.w(TAG, "Model inference failed", e)
                                }.getOrNull()
                        }
                    }
                decide(text, analysis, model?.policy)
            }

        private fun load(): CommandModel? {
            if (model == null && !loadFailed) {
                model =
                    runCatching { CommandModel(context.assets) }
                        .onFailure {
                            loadFailed = true
                            Log.w(TAG, "Command model unavailable; using the parser", it)
                        }.getOrNull()
            }
            return model
        }

        companion object {
            private const val TAG = "CommandInterpreter"

            /** Pure decision rule, shared with tests and the debug diagnostics. */
            fun decide(
                text: String,
                analysis: ModelAnalysis?,
                policy: CommandPolicy?,
            ): Interpretation {
                if (analysis != null && analysis.accepted) {
                    toCommand(analysis)?.let { return Interpretation(it, CommandSource.Model, analysis) }
                }
                val parsed = VoiceCommands.parse(text)
                val vetoes =
                    analysis != null && policy != null && policy.riskVeto &&
                        analysis.risks
                            .filterKeys { it in policy.vetoRisks }
                            .values
                            .any { it >= policy.riskLimit }
                // Closing the dialog or showing help is harmless, so only actions are vetoed.
                if (vetoes && parsed !is VoiceCommand.Home && parsed !is VoiceCommand.Help) {
                    return Interpretation(VoiceCommand.Unknown, CommandSource.Rejected, analysis)
                }
                if (policy != null && !policy.parserFallback && analysis != null) {
                    return Interpretation(VoiceCommand.Unknown, CommandSource.Rejected, analysis)
                }
                return Interpretation(parsed, CommandSource.Parser, analysis)
            }

            fun toCommand(analysis: ModelAnalysis): VoiceCommand? {
                fun name(vararg kinds: String) =
                    analysis
                        .span(*kinds)
                        ?.text
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                return when (analysis.intent) {
                    "open_app" -> {
                        name("app")?.let(VoiceCommand::Open)
                    }

                    "open_setting" -> {
                        name("setting")?.let(VoiceCommand::Setting)
                    }

                    "open_launcher_settings" -> {
                        VoiceCommand.LauncherSettings
                    }

                    "call_contact" -> {
                        name("contact", "phone")?.let(VoiceCommand::Call)
                    }

                    "message_contact" -> {
                        name("contact", "phone")?.let { VoiceCommand.Message(it, name("messenger")?.let(VoiceCommands::messenger)) }
                    }

                    "search_web" -> {
                        name("query")?.let(VoiceCommand::Search)
                    }

                    "home" -> {
                        VoiceCommand.Home
                    }

                    "help" -> {
                        VoiceCommand.Help
                    }

                    else -> {
                        null
                    }
                }
            }
        }
    }
