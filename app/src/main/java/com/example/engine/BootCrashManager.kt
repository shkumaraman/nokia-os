package com.example.engine

import android.content.Context
import android.content.SharedPreferences
import com.example.nativeos.NokiaNativeBridge

data class BootJournalSnapshot(
    val uncleanBootCount: Int = 0,
    val bootInProgress: Boolean = false,
    val lastCrashSummary: String? = null,
    val lastCrashTimestampMs: Long = 0L,
    val lastBootMode: String = "NORMAL"
)

/**
 * Synchronous OS Boot & Crash Recovery Watchdog.
 * Records unclean boots and uncaught exceptions before process exit so the next
 * startup automatically routes into Nokia Crash Recovery instead of boot-looping.
 */
object BootCrashManager {
    private const val PREFS_NAME = "nokia_boot_journal"
    private const val KEY_BOOT_IN_PROGRESS = "boot_in_progress"
    private const val KEY_UNCLEAN_COUNT = "unclean_count"
    private const val KEY_LAST_CRASH = "last_crash_summary"
    private const val KEY_CRASH_TIME = "last_crash_ts"
    private const val KEY_LAST_MODE = "last_boot_mode"
    private const val KEY_PREF_FAST_BOOT = "pref_fast_boot"
    private const val KEY_PREF_CRASH_RECOVERY = "pref_crash_recovery"

    @Volatile
    private var handlerInstalled = false

    fun installUncaughtHandler(context: Context) {
        if (handlerInstalled) return
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                recordCrash(
                    context = appCtx,
                    summary = "${throwable::class.java.simpleName}: ${throwable.message ?: "Unexpected OS error"} (${thread.name})"
                )
            } catch (_: Throwable) {
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
        handlerInstalled = true
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readSnapshot(context: Context): BootJournalSnapshot {
        val p = prefs(context)
        return BootJournalSnapshot(
            uncleanBootCount = p.getInt(KEY_UNCLEAN_COUNT, 0).coerceAtLeast(0),
            bootInProgress = p.getBoolean(KEY_BOOT_IN_PROGRESS, false),
            lastCrashSummary = p.getString(KEY_LAST_CRASH, null)?.takeIf { it.isNotBlank() },
            lastCrashTimestampMs = p.getLong(KEY_CRASH_TIME, 0L),
            lastBootMode = p.getString(KEY_LAST_MODE, "NORMAL") ?: "NORMAL"
        )
    }

    /**
     * Evaluates whether the OS should start in Normal, Fast Boot, Recovery, or Crash Recovery.
     */
    fun beginBoot(
        context: Context,
        fastBootEnabled: Boolean,
        crashRecoveryEnabled: Boolean,
        forceRecovery: Boolean = false,
        ignoreCrashOnce: Boolean = false
    ): String {
        val p = prefs(context)
        val wasInProgress = p.getBoolean(KEY_BOOT_IN_PROGRESS, false)
        var uncleanCount = p.getInt(KEY_UNCLEAN_COUNT, 0)
        val crashSummary = p.getString(KEY_LAST_CRASH, null)?.takeIf { it.isNotBlank() }

        if (wasInProgress) {
            uncleanCount += 1
        }

        val shouldEnterCrashRecovery = crashRecoveryEnabled &&
            !forceRecovery &&
            !ignoreCrashOnce &&
            (crashSummary != null || uncleanCount >= 2)

        val resolvedMode = when {
            forceRecovery -> "RECOVERY"
            shouldEnterCrashRecovery -> "CRASH_RECOVERY"
            fastBootEnabled -> "FAST_BOOT"
            else -> "NORMAL"
        }

        val nativeMode = when (resolvedMode) {
            "FAST_BOOT" -> 1
            "RECOVERY" -> 2
            "CRASH_RECOVERY" -> 3
            else -> 0
        }
        NokiaNativeBridge.beginBoot(nativeMode)

        p.edit()
            .putBoolean(KEY_BOOT_IN_PROGRESS, resolvedMode != "RECOVERY" && resolvedMode != "CRASH_RECOVERY")
            .putInt(KEY_UNCLEAN_COUNT, uncleanCount)
            .putString(KEY_LAST_MODE, resolvedMode)
            .commit()

        return resolvedMode
    }

    fun markBootHealthy(context: Context, modeLabel: String = "NORMAL") {
        NokiaNativeBridge.markBootHealthy()
        prefs(context).edit()
            .putBoolean(KEY_BOOT_IN_PROGRESS, false)
            .putInt(KEY_UNCLEAN_COUNT, 0)
            .putString(KEY_LAST_CRASH, "")
            .putString(KEY_LAST_MODE, modeLabel)
            .commit()
    }

    fun markCleanShutdown(context: Context) {
        NokiaNativeBridge.shutdownCleanly()
        prefs(context).edit()
            .putBoolean(KEY_BOOT_IN_PROGRESS, false)
            .putInt(KEY_UNCLEAN_COUNT, 0)
            .commit()
    }

    fun recordCrash(context: Context, summary: String) {
        NokiaNativeBridge.recordCrashMarker()
        val p = prefs(context)
        val nextCount = (p.getInt(KEY_UNCLEAN_COUNT, 0) + 1).coerceAtLeast(1)
        p.edit()
            .putBoolean(KEY_BOOT_IN_PROGRESS, false)
            .putInt(KEY_UNCLEAN_COUNT, nextCount)
            .putString(KEY_LAST_CRASH, summary.take(220))
            .putLong(KEY_CRASH_TIME, System.currentTimeMillis())
            .putString(KEY_LAST_MODE, "CRASH_RECOVERY")
            .commit()
    }

    fun setFastBootPreferred(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PREF_FAST_BOOT, enabled).commit()
    }

    fun isFastBootPreferred(context: Context, defaultValue: Boolean = false): Boolean =
        prefs(context).getBoolean(KEY_PREF_FAST_BOOT, defaultValue)

    fun setCrashRecoveryPreferred(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PREF_CRASH_RECOVERY, enabled).commit()
    }

    fun isCrashRecoveryPreferred(context: Context, defaultValue: Boolean = true): Boolean =
        prefs(context).getBoolean(KEY_PREF_CRASH_RECOVERY, defaultValue)

    fun clearCrashState(context: Context) {
        NokiaNativeBridge.markBootHealthy()
        prefs(context).edit()
            .putBoolean(KEY_BOOT_IN_PROGRESS, false)
            .putInt(KEY_UNCLEAN_COUNT, 0)
            .putString(KEY_LAST_CRASH, "")
            .putLong(KEY_CRASH_TIME, 0L)
            .commit()
    }
}
