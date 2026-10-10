package com.slotremind.app.services

import com.slotremind.app.model.TimeZoneMismatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The time zone banners the user answered "Keep" to (docs/app-ios.md §4), as pairs of the device's zone and the
 * server's. Kept for as long as the process lives: a logout does not bring the banner back, a relaunch does — and
 * so does either zone changing, which makes another pair.
 */
class BannerDismissals {
    /** The two zone ids of a mismatch the user kept. */
    data class ZonePair(val device: String, val server: String) {
        constructor(mismatch: TimeZoneMismatch) : this(mismatch.device.id, mismatch.server.id)
    }

    private val _kept = MutableStateFlow<Set<ZonePair>>(emptySet())

    /** The pairs kept so far; the banner that reads it is redrawn when one is added. */
    val kept: StateFlow<Set<ZonePair>> = _kept.asStateFlow()

    /** "Keep": this device zone beside this server zone is what the user wants. */
    fun keepTimeZones(mismatch: TimeZoneMismatch) {
        _kept.update { it + ZonePair(mismatch) }
    }

    fun keepsTimeZones(mismatch: TimeZoneMismatch): Boolean = ZonePair(mismatch) in _kept.value
}
