package com.example.runtracker.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps the most recent map start-up problems for this app launch, so the real reason can be
 * shown in the app and in crash reports. Each launch starts clean.
 */
object MapDiagnostics {
    private const val FILE_NAME = "map-diagnostics.txt"
    private const val KEEP = 3
    private const val SEPARATOR = "\n----\n"

    private val entries = mutableListOf<String>()
    private val _text = MutableStateFlow<String?>(null)

    /** Everything recorded this launch, or null when nothing went wrong. */
    val text: StateFlow<String?> = _text.asStateFlow()

    @Volatile
    private var file: File? = null

    /** Sets where the report is saved. Only the first call has an effect, so each launch starts clean. */
    @Synchronized
    fun init(dir: File) {
        if (file != null) return
        val f = File(dir, FILE_NAME)
        file = f
        entries.clear()
        runCatching { f.delete() }
        publish()
    }

    /** Records a failure with the stage it happened in, the exception class, message and first stack lines. */
    @Synchronized
    fun record(stage: String, error: Throwable) {
        val frames = error.stackTrace.take(6).joinToString("\n") { "  at $it" }
        val entry = buildString {
            append("Stage: ").append(stage).append('\n')
            append("Time: ").append(stamp()).append('\n')
            append(error.javaClass.name).append(": ").append(error.message ?: "(no message)").append('\n')
            append(frames)
        }
        add(entry)
    }

    /** Records a normal step, such as the map engine loading. */
    @Synchronized
    fun note(stage: String, detail: String) {
        add("Stage: $stage\nTime: ${stamp()}\n$detail")
    }

    /** The newest entries as one block, for the crash report. Null when nothing was recorded. */
    fun current(): String? = _text.value

    private fun add(entry: String) {
        entries.add(entry)
        while (entries.size > KEEP) entries.removeAt(0)
        publish()
    }

    private fun publish() {
        val joined = if (entries.isEmpty()) null else entries.joinToString(SEPARATOR)
        _text.value = joined
        runCatching { file?.let { f -> if (joined == null) f.delete() else f.writeText(joined) } }
    }

    private fun stamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
}
