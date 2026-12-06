package com.emfitsolutions.gopreach.ui.screens.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.data.repository.LinkRequestPurpose
import com.emfitsolutions.gopreach.data.repository.PendingLinkRequest
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import com.emfitsolutions.gopreach.ui.components.Scaffold
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

class LinkRequestsViewModel(private val inbox: LinkRequestInbox) : ViewModel() {
    val requests: StateFlow<List<PendingLinkRequest>> = inbox.requests

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            runCatching { inbox.refresh() }
            _loading.value = false
        }
    }

    fun decide(r: PendingLinkRequest, approve: Boolean) {
        viewModelScope.launch {
            val ok = runCatching { inbox.decide(r.id, approve) }.getOrDefault(false)
            _message.value = when {
                !ok -> "That request is no longer open: someone else may have answered it, or it expired."
                approve && r.purpose == LinkRequestPurpose.SIGNUP -> "Approved. ${r.name} can now choose a username and password."
                approve -> "Approved. The Ministry Coordinates Tracker app of ${r.name} is now linked."
                else -> "Denied. Nothing was opened for ${r.name}."
            }
            runCatching { inbox.refresh() }
        }
    }
}

/**
 * Approval Requests, opened from the notification bell: every Ministry Coordinates Tracker link and "Set up my account" request the signed-in person may approve,
 * including the ones put off with "Later" on the prompt. The server lists only requests this person may decide.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkRequestsScreen(onBack: () -> Unit, viewModel: LinkRequestsViewModel = koinViewModel()) {
    val requests by viewModel.requests.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var deciding by remember { mutableStateOf<Pair<PendingLinkRequest, Boolean>?>(null) }
    LaunchedEffect(Unit) { viewModel.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Approval Requests") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = viewModel::refresh, enabled = !loading) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Publishers asking to link the Ministry Coordinates Tracker app, or to set up a GoPreach username. Approve only when you have confirmed it is really them (ask them in person or by phone).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
            if (requests.isEmpty()) item {
                Text(if (loading) "Loading..." else "No requests are waiting for you.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(requests, key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(linkRequestTitle(r), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(linkRequestText(r), style = MaterialTheme.typography.bodyMedium)
                        Text("Requested ${whenText(r.requestedAtMillis)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            TextButton(onClick = { deciding = r to true }) { Text("Approve") }
                            TextButton(onClick = { deciding = r to false }) { Text("Deny", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }

    deciding?.let { (r, approve) ->
        AlertDialog(
            onDismissRequest = { deciding = null },
            title = { Text(if (approve) "Approve this request?" else "Deny this request?") },
            text = {
                Text(
                    if (approve) "${r.name}: " + (if (r.purpose == LinkRequestPurpose.SIGNUP) "they will be able to choose a GoPreach username and password." else "their Ministry Coordinates Tracker app will be linked to their publisher record.")
                    else "${r.name}: nothing is opened. They can ask again later.",
                )
            },
            confirmButton = { TextButton(onClick = { deciding = null; viewModel.decide(r, approve) }) { Text(if (approve) "Approve" else "Deny") } },
            dismissButton = { TextButton(onClick = { deciding = null }) { Text("Cancel") } },
        )
    }
}
