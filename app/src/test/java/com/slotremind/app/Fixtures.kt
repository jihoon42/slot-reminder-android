package com.slotremind.app

/** The server responses copied from iOS by scripts/sync-fixtures.sh (docs/app-android.md §2). */
object Fixtures {
    /** The text of `fixtures/<name>.json`. */
    fun text(name: String): String {
        val stream = checkNotNull(Fixtures::class.java.getResourceAsStream("/fixtures/$name.json")) {
            "fixture $name.json is missing — run scripts/sync-fixtures.sh"
        }
        return stream.use { it.readBytes().decodeToString() }
    }
}
