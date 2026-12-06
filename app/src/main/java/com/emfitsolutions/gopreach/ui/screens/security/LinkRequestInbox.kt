package com.emfitsolutions.gopreach.ui.screens.security

import com.emfitsolutions.gopreach.data.repository.AuthRepository
import com.emfitsolutions.gopreach.data.repository.PendingLinkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The link and sign-up requests the signed-in person may approve (Ministry Coordinates Tracker links, "Set up my account"), as the server last listed them.
 * One copy for the whole app: the Approve / Later / Deny prompt ([SecurityNoticeViewModel]), the notification bell
 * ([com.emfitsolutions.gopreach.ui.screens.notifications.NotificationItemsProvider]) and the Approval Requests screen all read it, so an answer given in one
 * place disappears from the others at once. The server decides who sees what ([PendingLinkRequest] lists only requests this person may decide).
 */
class LinkRequestInbox(private val authRepository: AuthRepository) {
    private val _requests = MutableStateFlow<List<PendingLinkRequest>>(emptyList())
    val requests: StateFlow<List<PendingLinkRequest>> = _requests.asStateFlow()

    /** Asks the server again (the prompt does this once a minute while signed in; the Approval Requests screen when it opens). */
    suspend fun refresh(): List<PendingLinkRequest> {
        val now = System.currentTimeMillis()
        val list = authRepository.pendingLinkRequests().filter { it.expiresAtMillis > now }.sortedByDescending { it.requestedAtMillis }
        _requests.value = list
        return list
    }

    /** Approves or denies [id]. It leaves the list either way: when the server refuses, someone else has already answered it or it has expired. */
    suspend fun decide(id: String, approve: Boolean): Boolean {
        _requests.value = _requests.value.filter { it.id != id }
        return authRepository.decideLinkRequest(id, approve)
    }

    /** Signed out: nothing of the last person's requests stays on the device. */
    fun clear() {
        _requests.value = emptyList()
    }
}
