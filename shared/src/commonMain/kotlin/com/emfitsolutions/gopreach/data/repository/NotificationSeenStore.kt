package com.emfitsolutions.gopreach.data.repository

import com.emfitsolutions.gopreach.platform.KeyValueStores
import com.emfitsolutions.gopreach.platform.edit
import com.emfitsolutions.gopreach.platform.nowMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val PREFS_NAME = "gopreach_notification_seen"

/** The kinds of event the unified notification balloon (see
 * [com.emfitsolutions.gopreach.ui.screens.notifications.NotificationCenterViewModel])
 * surfaces, plus [MESSAGE] (Group Chat) — which the balloon itself doesn't
 * carry (a chat's own unread badge already tracks that separately, see
 * [com.emfitsolutions.gopreach.ui.components.ChatBoxIcon]) but which still
 * needs its own [com.emfitsolutions.gopreach.notifications.NotificationHelper]
 * sound/channel/settings identity, same as every other category here.
 * [ANNOUNCEMENT] deliberately isn't tracked by [NotificationSeenStore]
 * itself — it reuses the pre-existing [AnnouncementSeenStore] so the
 * standalone Announcement bell (see PublisherWelcomeHeader) and this unified
 * balloon never disagree about what's already been seen. */
/** [APPROVAL_REQUEST]: a Ministry Coordinates Tracker link or a "Set up my account" request waiting for this person to approve or deny it (listed by the server). */
enum class NotificationCategory { TRANSFER_REQUEST, MONTHLY_REPORT, ANNOUNCEMENT, CALENDAR_SCHEDULE, MESSAGE, APPROVAL_REQUEST }

/**
 * Unified notification balloon — per-device, per-signed-in-Person "last seen"
 * timestamp for [NotificationCategory.TRANSFER_REQUEST]/[NotificationCategory
 * .MONTHLY_REPORT]/[NotificationCategory.CALENDAR_SCHEDULE] (used only to
 * compute the bell's unseen badge count). Same local-only reasoning as
 * [AnnouncementSeenStore]'s doc comment — it never needs to sync across
 * devices or be visible to anyone else.
 */
class NotificationSeenStore(
    stores: KeyValueStores,
) {
    private val prefs = stores.open(PREFS_NAME)

    private val _lastSeenAt = MutableStateFlow<Map<String, Long>>(emptyMap())
    val lastSeenAt: StateFlow<Map<String, Long>> = _lastSeenAt

    private fun key(category: NotificationCategory, personId: String) = "${category.name}:$personId"

    fun lastSeenAt(category: NotificationCategory, personId: String): Long {
        val k = key(category, personId)
        return _lastSeenAt.value[k] ?: prefs.getLong(k, 0L)
    }

    fun markSeenNow(category: NotificationCategory, personId: String) {
        val k = key(category, personId)
        val now = nowMillis()
        prefs.edit { putLong(k, now) }
        _lastSeenAt.value = _lastSeenAt.value + (k to now)
    }
}
