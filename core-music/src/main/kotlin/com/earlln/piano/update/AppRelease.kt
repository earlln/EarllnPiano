package com.earlln.piano.update

import java.util.Locale

/**
 * A release version such as 1.3.0, compared number by number so that 1.10.0 is newer
 * than 1.9.0 (a plain string comparison gets that backwards).
 */
data class AppVersion(val parts: List<Int>) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(parts.size, other.parts.size)) {
            val diff = parts.getOrElse(i) { 0 }.compareTo(other.parts.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    override fun toString(): String = parts.joinToString(".")

    companion object {
        /**
         * Reads `1.3.0`, `v1.3.0` or `1.3.0-debug`; anything after `-` or `+` is ignored.
         * Returns null for text that is not a version at all.
         */
        fun parse(text: String): AppVersion? {
            val core = text.trim().removePrefix("v").removePrefix("V")
                .substringBefore('-').substringBefore('+')
            if (core.isEmpty()) return null
            val parts = core.split('.').map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
            return if (parts.size in 1..4) AppVersion(parts) else null
        }
    }
}

/** A file attached to a GitHub release. */
data class ReleaseAsset(val name: String, val url: String, val size: Long)

/** A newer version of the app that can be downloaded. */
data class AppRelease(
    val version: AppVersion,
    val tag: String,
    val notes: String,
    val apk: ReleaseAsset,
)

/** The decisions behind the update check, kept apart from the network so they can be tested. */
object UpdateCheck {

    /** How long a check on launch is trusted before the next launch asks GitHub again. */
    const val CHECK_INTERVAL_MS: Long = 6L * 60 * 60 * 1000

    /** How long "나중에" keeps the same version from being offered again on launch. */
    const val SNOOZE_MS: Long = 24L * 60 * 60 * 1000

    /**
     * The release to offer, or null when it is not newer than [current], is a draft or a
     * pre-release, or carries no APK.
     */
    fun pick(
        current: String,
        tag: String,
        draft: Boolean,
        prerelease: Boolean,
        notes: String,
        assets: List<ReleaseAsset>,
    ): AppRelease? {
        if (draft || prerelease) return null
        val latest = AppVersion.parse(tag) ?: return null
        val installed = AppVersion.parse(current) ?: return null
        if (latest <= installed) return null
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) && it.size > 0 && it.url.isNotBlank() }
        val apk = apks.firstOrNull { it.name.contains("EarllnPiano", ignoreCase = true) } ?: apks.firstOrNull()
            ?: return null
        return AppRelease(latest, tag, notes.trim(), apk)
    }

    /** Whether a launch should ask GitHub now. A clock set backwards counts as due. */
    fun isDue(nowMs: Long, lastCheckMs: Long, intervalMs: Long = CHECK_INTERVAL_MS): Boolean =
        lastCheckMs <= 0 || nowMs < lastCheckMs || nowMs - lastCheckMs >= intervalMs

    /** Whether a found version should pop up on launch, given what "나중에" was last pressed on. */
    fun shouldPrompt(tag: String, snoozedTag: String?, snoozedAtMs: Long, nowMs: Long): Boolean =
        tag != snoozedTag || nowMs < snoozedAtMs || nowMs - snoozedAtMs >= SNOOZE_MS

    /** 45542848 → "43MB", 5_000_000 → "4.8MB". */
    fun sizeLabel(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.ROOT, if (mb >= 10) "%.0fMB" else "%.1fMB", mb)
    }
}
