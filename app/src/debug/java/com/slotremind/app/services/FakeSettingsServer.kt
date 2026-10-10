package com.slotremind.app.services

import com.slotremind.app.api.ApiJson
import com.slotremind.app.model.Feed
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.LeadMinutes
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.QuietHours
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * The notification settings of one account on the fake server (docs/app-ios.md §9), kept in memory with the
 * server's rules (`notifications.go`): a PUT replaces the row, a missing boolean is false, leads are checked,
 * deduplicated and sorted descending, the digest minute and the quiet hours are checked.
 */
class FakeSettingsServer {
    /** Why a PUT was refused: 400 with these `details`. */
    data class Rejection(val details: Map<String, String>) : Exception()

    /** What the server's decoder takes, loosely: it does not enforce the required list either, and a boolean left out counts as off. */
    @Serializable
    private data class Body(
        @SerialName("eval_reminder_leads") val evaluationLeads: List<Int>? = null,
        @SerialName("slot_reminder_leads") val slotLeads: List<Int>? = null,
        @SerialName("notify_eval_created") val notifyEvaluationCreated: Boolean? = null,
        @SerialName("notify_eval_cancelled") val notifyEvaluationCancelled: Boolean? = null,
        @SerialName("notify_conflict") val notifyConflict: Boolean? = null,
        @SerialName("daily_digest_minute") val dailyDigestMinute: Int? = null,
        @SerialName("quiet_hours") val quietHours: QuietHours? = null,
    )

    var settings: NotificationSettings = NotificationSettings.defaults
        private set

    /** `PUT /me/settings` with `json` as the body: what is stored, in its canonical form. */
    fun replace(json: String): NotificationSettings {
        val body = try {
            ApiJson.decodeFromString(Body.serializer(), json)
        } catch (_: SerializationException) {
            throw Rejection(mapOf("body" to "invalid JSON body"))
        } catch (_: IllegalArgumentException) {
            throw Rejection(mapOf("body" to "invalid JSON body"))
        }
        val replaced = validated(body)
        settings = replaced
        return replaced
    }

    private fun validated(body: Body): NotificationSettings {
        val details = mutableMapOf<String, String>()
        fun leads(name: String, values: List<Int>?): List<Int> {
            val leads = values.orEmpty()
            if (leads.size > LeadMinutes.MAX_COUNT) {
                details[name] = "at most ${LeadMinutes.MAX_COUNT} entries"
                return emptyList()
            }
            if (leads.any { it !in LeadMinutes.RANGE }) {
                details[name] = "each entry must be between ${LeadMinutes.RANGE.first} and ${LeadMinutes.RANGE.last} minutes"
                return emptyList()
            }
            return LeadMinutes.normalized(leads)
        }
        val evaluationLeads = leads("eval_reminder_leads", body.evaluationLeads)
        val slotLeads = leads("slot_reminder_leads", body.slotLeads)
        if (body.dailyDigestMinute != null && body.dailyDigestMinute !in QuietHours.MINUTE_RANGE) details["daily_digest_minute"] = "must be between 0 and 1439"
        var quietHours: QuietHours? = null
        body.quietHours?.let { hours ->
            when {
                hours.startMinute !in QuietHours.MINUTE_RANGE || hours.endMinute !in QuietHours.MINUTE_RANGE -> details["quiet_hours"] = "minutes must be between 0 and 1439"
                hours.startMinute == hours.endMinute -> details["quiet_hours"] = "start and end must differ (omit quiet_hours to turn it off)"
                else -> quietHours = hours
            }
        }
        if (details.isNotEmpty()) throw Rejection(details)
        return NotificationSettings(
            evaluationLeads = evaluationLeads, slotLeads = slotLeads,
            notifyEvaluationCreated = body.notifyEvaluationCreated ?: false,
            notifyEvaluationCancelled = body.notifyEvaluationCancelled ?: false,
            notifyConflict = body.notifyConflict ?: false,
            dailyDigestMinute = body.dailyDigestMinute, quietHours = quietHours,
        )
    }
}

/**
 * The ICS feeds of one account on the fake server (docs/app-ios.md §9), kept in memory with the server's rules
 * (`feeds.go`): a new feed gets a random token whose URL is answered once and never kept, at most twenty are
 * active, and a revoked one is gone from the list.
 */
class FakeFeedServer {
    /** Why a write was refused, as the server would answer it. */
    sealed class Rejection : Exception() {
        /** 404. */
        data object NotFound : Rejection() {
            private fun readResolve(): Any = NotFound
        }

        /** 400 with these `details`. */
        data class Validation(val details: Map<String, String>) : Rejection()
    }

    var feeds: List<Feed> = emptyList()
        private set

    private var nextId = 1L

    /** `POST /me/feeds`: the feed and its URL, which is not kept. */
    fun create(input: FeedInput?, now: Instant): Pair<Feed, String> {
        if (feeds.size >= MAX_ACTIVE) throw Rejection.Validation(mapOf("feeds" to "at most $MAX_ACTIVE active feeds; revoke one first"))
        val feed = Feed(
            id = nextId, createdAt = now, lastFetchedAt = null,
            includesEvaluations = input?.includeEvaluations ?: true,
            includesSlots = input?.includeSlots ?: true,
            includesTimetable = input?.includeTimetable ?: false,
            includesPersonal = input?.includePersonal ?: false,
        )
        nextId += 1
        feeds = feeds + feed
        return feed to (BASE_URL + token() + ".ics")
    }

    fun revoke(id: Long) {
        if (feeds.none { it.id == id }) throw Rejection.NotFound
        feeds = feeds.filter { it.id != id }
    }

    companion object {
        const val MAX_ACTIVE = 20

        /** Where the real server's URLs point: `PUBLIC_BASE_URL/v1/feeds/<token>.ics`. */
        const val BASE_URL = "https://uitest.invalid/v1/feeds/"

        private val random = SecureRandom()

        /** 32 random bytes as base64url, as `auth.NewSecret` makes them. */
        private fun token(): String {
            val bytes = ByteArray(32)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }
}
