package com.emfitsolutions.gopreach.ui.screens.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.data.repository.AuthRepository
import com.emfitsolutions.gopreach.data.repository.SetupCandidate
import com.emfitsolutions.gopreach.data.repository.SetupFailure
import com.emfitsolutions.gopreach.data.repository.SetupStatus
import com.emfitsolutions.gopreach.data.repository.SetupTicket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where "Set up my account" is. */
enum class AccountSetupStep { FIND, WAITING, ENDED, CREATE, DONE }

data class AccountSetupUiState(
    val step: AccountSetupStep = AccountSetupStep.FIND,
    val firstName: String = "",
    val middleName: String = "",
    val lastName: String = "",
    val suffix: String = "",
    /** null: not searched yet. */
    val candidates: List<SetupCandidate>? = null,
    val picked: SetupCandidate? = null,
    val ticket: SetupTicket? = null,
    /** Why the request ended (denied or expired), shown on [AccountSetupStep.ENDED]. */
    val endedMessage: String? = null,
    val username: String = "",
    val password: String = "",
    val confirm: String = "",
    val busy: Boolean = false,
    val error: String? = null,
)

/**
 * "First time? Set up my account" on the sign-in screen, for a publisher who has a publisher record in GoPreach but no username yet ("Scenario A").
 * The person finds their own record by name, an officer of their congregation (or their FS Group's Overseer / Servant / Assistant) approves the request,
 * then the person chooses a username and password and signs in with them normally. A matching name never creates anything by itself.
 */
class AccountSetupViewModel(private val authRepository: AuthRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(AccountSetupUiState())
    val uiState: StateFlow<AccountSetupUiState> = _uiState.asStateFlow()
    private var polling: Job? = null

    init {
        // A request sent earlier (the app was closed while waiting) carries on where it was.
        authRepository.savedSetupTicket()?.let { t ->
            _uiState.update { it.copy(step = AccountSetupStep.WAITING, ticket = t) }
            startPolling()
        }
    }

    fun onFirstName(v: String) = _uiState.update { it.copy(firstName = v, candidates = null, picked = null, error = null) }
    fun onMiddleName(v: String) = _uiState.update { it.copy(middleName = v, candidates = null, picked = null, error = null) }
    fun onLastName(v: String) = _uiState.update { it.copy(lastName = v, candidates = null, picked = null, error = null) }
    fun onSuffix(v: String) = _uiState.update { it.copy(suffix = v, candidates = null, picked = null, error = null) }
    fun pick(c: SetupCandidate) = _uiState.update { it.copy(picked = c, error = null) }
    fun onUsername(v: String) = _uiState.update { it.copy(username = v, error = null) }
    fun onPassword(v: String) = _uiState.update { it.copy(password = v, error = null) }
    fun onConfirm(v: String) = _uiState.update { it.copy(confirm = v, error = null) }

    private fun fail(e: Throwable) {
        if (e is CancellationException) throw e
        _uiState.update { it.copy(busy = false, error = (e as? SetupFailure)?.message ?: "Something went wrong. Try again.") }
    }

    fun search() {
        val s = _uiState.value
        if (s.busy) return
        if (s.firstName.isBlank() || s.lastName.isBlank()) {
            _uiState.update { it.copy(error = "Enter your first and last name.") }
            return
        }
        _uiState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val found = authRepository.setupFind(s.firstName.trim(), s.middleName.trim(), s.lastName.trim(), s.suffix.trim())
                _uiState.update { it.copy(busy = false, candidates = found, picked = found.singleOrNull()) }
            } catch (e: Throwable) { fail(e) }
        }
    }

    fun sendRequest() {
        val c = _uiState.value.picked ?: return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val t = authRepository.setupRequest(c)
                _uiState.update { it.copy(busy = false, step = AccountSetupStep.WAITING, ticket = t) }
                startPolling()
            } catch (e: Throwable) { fail(e) }
        }
    }

    /** While this screen is open the app asks every 20 seconds; "Check now" asks at once. */
    private fun startPolling() {
        polling?.cancel()
        polling = viewModelScope.launch {
            while (true) {
                if (!check()) break
                delay(20_000)
            }
        }
    }

    fun checkNow() { viewModelScope.launch { check() } }

    /** True while still waiting. */
    private suspend fun check(): Boolean {
        val t = _uiState.value.ticket ?: return false
        if (_uiState.value.step != AccountSetupStep.WAITING) return false
        val status = try { authRepository.setupStatus(t) } catch (e: CancellationException) { throw e } catch (_: Throwable) { return true } // offline: keep waiting
        return when (status) {
            SetupStatus.PENDING -> true
            SetupStatus.APPROVED -> { _uiState.update { it.copy(step = AccountSetupStep.CREATE, error = null) }; false }
            SetupStatus.DENIED -> { end("Your request was not approved. Ask the Secretary or your FS Group Overseer about your publisher record."); false }
            SetupStatus.EXPIRED -> { end("Your request expired or was already used. Send a new one."); false }
        }
    }

    private fun end(message: String) {
        authRepository.forgetSetupTicket()
        _uiState.update { it.copy(step = AccountSetupStep.ENDED, endedMessage = message, ticket = null) }
    }

    fun cancelRequest() {
        val t = _uiState.value.ticket
        polling?.cancel()
        viewModelScope.launch {
            if (t != null) runCatching { authRepository.setupCancel(t) }
            _uiState.value = AccountSetupUiState()
        }
    }

    fun startAgain() {
        polling?.cancel()
        authRepository.forgetSetupTicket()
        _uiState.value = AccountSetupUiState()
    }

    fun create() {
        val s = _uiState.value
        val t = s.ticket ?: return
        if (s.busy) return
        val username = s.username.trim()
        val problem = when {
            !Regex("^[A-Za-z0-9._-]{3,40}$").matches(username) -> "A username has 3 to 40 letters, numbers, dots, dashes or underscores."
            s.password.length < 8 || !s.password.any { it.isLetter() } || !s.password.any { it.isDigit() } -> "Use at least 8 characters with a letter and a number."
            s.password != s.confirm -> "The passwords do not match."
            else -> null
        }
        if (problem != null) {
            _uiState.update { it.copy(error = problem) }
            return
        }
        _uiState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                authRepository.setupCreate(t, username, s.password)
                _uiState.update { it.copy(busy = false, step = AccountSetupStep.DONE, password = "", confirm = "") }
            } catch (e: SetupFailure.NotApproved) {
                end("This request can no longer be used. Send a new one.")
                _uiState.update { it.copy(busy = false) }
            } catch (e: Throwable) { fail(e) }
        }
    }
}
