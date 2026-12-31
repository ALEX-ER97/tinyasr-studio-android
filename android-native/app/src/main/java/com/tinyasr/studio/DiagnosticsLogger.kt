package com.tinyasr.studio

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 100% offline, ultra-lightweight Crash & Event Diagnostics Logger.
 * - Captures device/OS/CPU/RAM snapshot + active engine state + last 40 breadcrumbs on crash
 * - Logs key lifecycle events & non-fatal errors to a capped ring file (<= 64 KB)
 * - Generates a clean single-block report for Copy / Share / Save .TXT
 */
object DiagnosticsLogger {
    private const val CRASH_FILE = "last_crash.txt"
    private const val EVENT_FILE = "diag_events.log"
    private const val MAX_EVENTS_MEM = 80
    private const val MAX_EVENT_BYTES = 64L * 1024L

    private val lock = Any()
    private val events = ArrayDeque<String>(MAX_EVENTS_MEM)
    @Volatile private var appCtx: Context? = null
    @Volatile var lastAction: String = "init"
    @Volatile var errorCount: Int = 0
        private set

    private fun ts(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
    private fun fullTs(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    fun init(context: Context) {
        val ctx = context.applicationContext
        appCtx = ctx
        synchronized(lock) {
            events.clear()
            errorCount = 0
            try {
                val f = File(ctx.filesDir, EVENT_FILE)
                if (f.exists()) {
                    val lines = f.readLines().takeLast(MAX_EVENTS_MEM)
                    lines.forEach { ln ->
                        events.addLast(ln)
                        if (ln.contains("[ERR]") || ln.contains("[CRASH]")) errorCount++
                    }
                }
            } catch (_: Throwable) {}
        }
        info("app", "Started v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) on ${Build.MANUFACTURER} ${Build.MODEL}")
    }

    fun installCrashHandler(context: Context, stateProvider: () -> String) {
        val ctx = context.applicationContext
        appCtx = ctx
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val report = buildString {
                    appendLine("=== TinyASR Studio CRASH REPORT ===")
                    appendLine("Time      : ${fullTs()}")
                    appendLine("Version   : v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
                    appendLine("Device    : ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
                    appendLine("ABIs      : ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                    appendLine("CPU Cores : ${Runtime.getRuntime().availableProcessors()}")
                    appendLine("Memory    : ${memorySnapshot(ctx)}")
                    appendLine("State     : ${safeState(stateProvider)}")
                    appendLine("LastAction: $lastAction")
                    appendLine("Thread    : ${thread.name}")
                    appendLine()
                    appendLine("--- Stack Trace ---")
                    appendLine(Log.getStackTraceString(throwable))
                    appendLine("--- Recent Breadcrumbs (last 40) ---")
                    synchronized(lock) {
                        events.takeLast(40).forEach { appendLine(it) }
                    }
                }
                File(ctx.filesDir, CRASH_FILE).writeText(report)
                appendDiskLine("[${ts()}] [CRASH] ${throwable::class.java.simpleName}: ${throwable.message ?: ""}")
            } catch (_: Throwable) {}
            prev?.uncaughtException(thread, throwable)
        }
    }

    fun info(tag: String, msg: String) {
        lastAction = "$tag: ${msg.take(60)}"
        record("[${ts()}] [INFO] [$tag] $msg", persist = false)
    }

    fun warn(tag: String, msg: String) {
        lastAction = "$tag: ${msg.take(60)}"
        record("[${ts()}] [WARN] [$tag] $msg", persist = true)
    }

    fun error(tag: String, msg: String, err: Throwable? = null) {
        lastAction = "$tag: ERR ${msg.take(50)}"
        val detail = if (err != null) " | ${err::class.java.simpleName}: ${err.message ?: ""}" else ""
        synchronized(lock) { errorCount++ }
        record("[${ts()}] [ERR] [$tag] $msg$detail", persist = true)
    }

    private fun record(line: String, persist: Boolean) {
        synchronized(lock) {
            if (events.size >= MAX_EVENTS_MEM) events.removeFirst()
            events.addLast(line)
        }
        if (persist) appendDiskLine(line)
    }

    private fun appendDiskLine(line: String) {
        val ctx = appCtx ?: return
        try {
            val f = File(ctx.filesDir, EVENT_FILE)
            synchronized(lock) {
                if (f.exists() && f.length() > MAX_EVENT_BYTES) {
                    val kept = f.readLines().takeLast(60)
                    f.writeText(kept.joinToString("\n") + "\n")
                }
                f.appendText(line + "\n")
            }
        } catch (_: Throwable) {}
    }

    fun readCrashLog(context: Context): String? {
        return try {
            val f = File(context.filesDir, CRASH_FILE)
            if (f.exists() && f.length() > 0L) f.readText() else null
        } catch (_: Throwable) { null }
    }

    fun clearAll(context: Context) {
        try { File(context.filesDir, CRASH_FILE).delete() } catch (_: Throwable) {}
        try { File(context.filesDir, EVENT_FILE).delete() } catch (_: Throwable) {}
        synchronized(lock) {
            events.clear()
            errorCount = 0
        }
        info("diag", "Logs cleared by user")
    }

    private fun safeState(provider: () -> String): String =
        try { provider() } catch (t: Throwable) { "unavailable (${t.message})" }

    private fun memorySnapshot(ctx: Context): String {
        return try {
            val rt = Runtime.getRuntime()
            val jvmUsed = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
            val jvmMax = rt.maxMemory() / (1024L * 1024L)
            val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
            val mi = ActivityManager.MemoryInfo()
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            val freeMb = mi.availMem / (1024L * 1024L)
            val totMb = mi.totalMem / (1024L * 1024L)
            "JVM ${jvmUsed}/${jvmMax}MB | Native ${nativeMb}MB | Free ${freeMb}/${totMb}MB (low=${mi.lowMemory})"
        } catch (_: Throwable) { "unavailable" }
    }

    private fun batteryThermalSnapshot(ctx: Context): String {
        return try {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                when (pm.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> "OK"
                    PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
                    PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
                    PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
                    PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
                    PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
                    else -> "UNKNOWN"
                }
            } else "N/A"
            "Battery $pct% | Thermal $thermal"
        } catch (_: Throwable) { "unavailable" }
    }

    fun buildFullReport(context: Context, engineState: String): String {
        val crash = readCrashLog(context)
        val cacheMb = try {
            val bytes = context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            "%.1f MB".format(bytes / (1024.0 * 1024.0))
        } catch (_: Throwable) { "?" }

        return buildString {
            appendLine("=== TinyASR Studio Diagnostics Report ===")
            appendLine("Generated : ${fullTs()}")
            appendLine("App       : v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            appendLine("Device    : ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android   : ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("ABIs/CPU  : ${Build.SUPPORTED_ABIS.joinToString(", ")} | ${Runtime.getRuntime().availableProcessors()} cores")
            appendLine("Memory    : ${memorySnapshot(context)}")
            appendLine("Power     : ${batteryThermalSnapshot(context)}")
            appendLine("Cache     : $cacheMb")
            appendLine("Engine    : $engineState")
            appendLine("LastAction: $lastAction")
            appendLine("ErrorCount: $errorCount")
            appendLine()
            if (!crash.isNullOrBlank()) {
                appendLine("===== LAST CRASH LOG =====")
                appendLine(crash.trim())
                appendLine()
            } else {
                appendLine("===== LAST CRASH LOG =====")
                appendLine("No crash recorded.")
                appendLine()
            }
            appendLine("===== RECENT EVENTS & ERRORS =====")
            synchronized(lock) {
                if (events.isEmpty()) appendLine("(no events yet)")
                else events.takeLast(60).forEach { appendLine(it) }
            }
        }.trim()
    }
}
