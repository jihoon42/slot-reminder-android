package com.slotremind.app.model

/**
 * The app's version as the server reads it off a device's `app_version` (docs/app-ios.md §5.3, app-android.md
 * §5.3): the leading dotted number of "1.1 (2)", compared part by part. The server plans the exam notification
 * kinds only for accounts whose recent installs all report 1.1.0 or later (`notify/versions.go`), so this is the
 * same parsing, and a test holds the build's `versionName` to it.
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    companion object {
        /** The first app version that knows the exam notification kinds. */
        val EXAM_NOTICES = AppVersion(1, 1, 0)

        /**
         * The leading digits and dots of `text` ("1.1.0 (3)", "1.10", "2"), missing parts as 0; null when there is
         * no number to read, or a part between dots is not one ("1..2", ".1", "1."), as on the server.
         */
        fun parse(text: String): AppVersion? {
            val leading = text.trim().takeWhile { it in '0'..'9' || it == '.' }
            if (leading.isEmpty()) return null
            val numbers = leading.split('.').take(3).map { it.toIntOrNull() ?: return null }
            return AppVersion(numbers[0], numbers.getOrElse(1) { 0 }, numbers.getOrElse(2) { 0 })
        }
    }
}
