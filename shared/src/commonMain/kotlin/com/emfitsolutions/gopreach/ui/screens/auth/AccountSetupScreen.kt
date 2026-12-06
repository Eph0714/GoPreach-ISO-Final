package com.emfitsolutions.gopreach.ui.screens.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/**
 * "Set up my account": a publisher with a publisher record but no GoPreach username asks an officer to confirm it is them, then chooses a username and password.
 * [onDone] gets the new username (the sign-in screen fills it in; the person signs in with the new password).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSetupScreen(
    onBack: () -> Unit,
    onDone: (username: String) -> Unit,
    viewModel: AccountSetupViewModel = koinViewModel(),
) {
    val s by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Set Up My Account") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (s.step) {
                AccountSetupStep.FIND -> FindStep(s, viewModel)
                AccountSetupStep.WAITING -> WaitingStep(s, viewModel)
                AccountSetupStep.ENDED -> {
                    Text(s.endedMessage.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = viewModel::startAgain, modifier = Modifier.fillMaxWidth()) { Text("Start Again") }
                    TextButton(onClick = onBack) { Text("Back to Login") }
                }
                AccountSetupStep.CREATE -> CreateStep(s, viewModel)
                AccountSetupStep.DONE -> {
                    Text("Your username is ready", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Sign in with ${s.username.trim()} and the password you chose. The same sign-in works in the Ministry Coordinates Tracker app.", style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = { onDone(s.username.trim()) }, modifier = Modifier.fillMaxWidth()) { Text("Go to Sign In") }
                }
            }
            s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun FindStep(s: AccountSetupUiState, vm: AccountSetupViewModel) {
    Text(
        "For publishers who are already in GoPreach but have no username yet. Type your name exactly as your congregation registered it. " +
            "A matching name does not open anything by itself: an officer of your congregation (the Secretary, an Admin, or your FS Group Overseer) must confirm it is you.",
        style = MaterialTheme.typography.bodyMedium,
    )
    val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false)
    OutlinedTextField(s.firstName, vm::onFirstName, label = { Text("First name") }, singleLine = true, keyboardOptions = words, enabled = !s.busy, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(s.middleName, vm::onMiddleName, label = { Text("Middle name (optional)") }, singleLine = true, keyboardOptions = words, enabled = !s.busy, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(s.lastName, vm::onLastName, label = { Text("Last name") }, singleLine = true, keyboardOptions = words, enabled = !s.busy, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(s.suffix, vm::onSuffix, label = { Text("Suffix, e.g. Jr. (optional)") }, singleLine = true, keyboardOptions = words, enabled = !s.busy, modifier = Modifier.fillMaxWidth())
    Button(onClick = vm::search, enabled = !s.busy, modifier = Modifier.fillMaxWidth()) {
        if (s.busy) CircularProgressIndicator(Modifier.size(18.dp).padding(end = 8.dp), strokeWidth = 2.dp)
        Text("Find My Publisher Record")
    }
    val found = s.candidates ?: return
    if (found.isEmpty()) {
        Text(
            "No publisher record with this name was found. Check the spelling, or ask your congregation Secretary to register you in GoPreach first.",
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    Text(if (found.size == 1) "Publisher record found" else "${found.size} publishers have this name: choose your congregation", style = MaterialTheme.typography.titleMedium)
    found.forEach { c ->
        Row(Modifier.fillMaxWidth().clickable { vm.pick(c) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = s.picked == c, onClick = { vm.pick(c) })
            Column {
                Text(c.name, fontWeight = FontWeight.SemiBold)
                Text(c.congregation ?: "Congregation not set", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Button(onClick = vm::sendRequest, enabled = !s.busy && s.picked != null, modifier = Modifier.fillMaxWidth()) { Text("Ask an Officer to Approve") }
}

@Composable
private fun WaitingStep(s: AccountSetupUiState, vm: AccountSetupViewModel) {
    val t = s.ticket ?: return
    Text("Waiting for approval", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
        "Your request to set up a username for ${t.name}${t.congregation?.let { " ($it)" } ?: ""} was sent. " +
            "Ask your FS Group Overseer, the Secretary or a congregation Admin to approve it in GoPreach. You can close the app: the request waits up to 7 days, and this screen picks it up again.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = vm::checkNow, modifier = Modifier.fillMaxWidth()) { Text("Check Now") }
    OutlinedButton(onClick = vm::cancelRequest, modifier = Modifier.fillMaxWidth()) { Text("Cancel Request") }
}

@Composable
private fun CreateStep(s: AccountSetupUiState, vm: AccountSetupViewModel) {
    Text("Approved. Choose your sign-in", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text("This username and password will work in GoPreach and in the Ministry Coordinates Tracker app.", style = MaterialTheme.typography.bodyMedium)
    // A "visible password" keyboard: no auto-spacing after a dot ("user.test" must stay one word), see ForgotPasswordScreen.
    OutlinedTextField(
        s.username, vm::onUsername, label = { Text("Username") }, singleLine = true, enabled = !s.busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        s.password, vm::onPassword, label = { Text("Password") }, singleLine = true, enabled = !s.busy, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        s.confirm, vm::onConfirm, label = { Text("Confirm password") }, singleLine = true, enabled = !s.busy, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(),
    )
    Text("At least 8 characters, with a letter and a number.", style = MaterialTheme.typography.bodySmall)
    Button(onClick = vm::create, enabled = !s.busy, modifier = Modifier.fillMaxWidth()) {
        if (s.busy) CircularProgressIndicator(Modifier.size(18.dp).padding(end = 8.dp), strokeWidth = 2.dp)
        Text("Create My Username")
    }
}
