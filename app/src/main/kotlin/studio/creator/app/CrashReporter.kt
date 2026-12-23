package studio.creator.app

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the last uncaught crash and a short import trace on this device, so a crash test on a
 * real phone gives an exact stack trace. Nothing is uploaded; the user copies the text by hand.
 */
object CrashReporter {

    const val PREFS = "studio_prefs"
    const val KEY_GPU_PREVIEW = "gpu_preview_enabled"
    const val KEY_GL_INFLIGHT = "gl_preview_inflight"
    const val KEY_GL_AUTO_DISABLED = "gpu_preview_auto_disabled"

    private const val DIR = "studio/diagnostics"
    private const val CRASH_FILE = "last_crash.txt"
    private const val TRACE_FILE = "trace.log"
    private const val TRACE_LINES = 120
    private const val MAX_TRACE_BYTES = 16_000L

    @Volatile
    private var gpuAutoDisabledThisLaunch = false

    private fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR)

    private fun crashFile(context: Context): File = File(dir(context), CRASH_FILE)

    private fun traceFile(context: Context): File = File(dir(context), TRACE_FILE)

    /**
     * Installs the crash handler. If the last launch stopped while the GPU preview was drawing,
     * the GPU preview is switched off so the next launch uses the safe Compose preview.
     */
    fun install(context: Context) {
        val app = context.applicationContext
        handleGpuMarker(app)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
        log(app, "app start: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    }

    private fun handleGpuMarker(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_GL_INFLIGHT, false)) {
            prefs.edit()
                .putBoolean(KEY_GPU_PREVIEW, false)
                .putBoolean(KEY_GL_AUTO_DISABLED, true)
                .putBoolean(KEY_GL_INFLIGHT, false)
                .commit()
            gpuAutoDisabledThisLaunch = true
        }
    }

    /** True when the previous launch crashed while the GPU preview was drawing. */
    fun gpuAutoDisabledThisLaunch(): Boolean = gpuAutoDisabledThisLaunch

    /** Returns the note to show in the crash dialog when the GPU preview was switched off. */
    fun consumeGpuAutoDisabledNote(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_GL_AUTO_DISABLED, false)) return null
        prefs.edit().putBoolean(KEY_GL_AUTO_DISABLED, false).apply()
        return "Note: the last run stopped while the GPU preview was drawing. The GPU preview is now OFF; " +
            "the editor uses the safe preview. You can turn it back on in Settings → Preview & diagnostics."
    }

    /** Adds one line to the trace log. The file keeps the last [TRACE_LINES] lines. */
    fun log(context: Context, step: String) {
        runCatching {
            synchronized(this) {
                val file = traceFile(context)
                file.parentFile?.mkdirs()
                val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
                val line = "$stamp $step\n"
                if (file.exists() && file.length() > MAX_TRACE_BYTES) {
                    val kept = runCatching { file.readLines().takeLast(TRACE_LINES / 2) }.getOrDefault(emptyList())
                    file.writeText(kept.joinToString("\n", postfix = "\n"))
                }
                file.appendText(line)
            }
        }
    }

    /** Last crash text, or null when there is no crash on record. */
    fun read(context: Context): String? {
        val file = crashFile(context)
        if (!file.exists()) return null
        return runCatching { file.readText().takeIf { it.isNotBlank() } }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching { crashFile(context).delete() }
    }

    private fun writeCrash(context: Context, thread: Thread, error: Throwable) {
        val file = crashFile(context)
        file.parentFile?.mkdirs()
        val text = buildString {
            appendLine("Creator Studio crash report")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("Version: ${appVersion(context)}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            appendLine("GPU preview: ${if (prefs.getBoolean(KEY_GPU_PREVIEW, true)) "on" else "off"}")
            appendLine()
            appendLine(error.stackTraceToString().take(20_000))
            appendLine()
            appendLine("--- recent steps ---")
            val trace = runCatching { traceFile(context).readLines().takeLast(TRACE_LINES) }.getOrDefault(emptyList())
            trace.forEach { appendLine(it) }
        }
        file.writeText(text)
    }

    private fun appVersion(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName} (build ${info.longVersionCode})"
    }.getOrDefault("unknown")
}
