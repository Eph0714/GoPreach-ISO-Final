package com.emfitsolutions.gopreach.ui.screens.login

import android.content.Context
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.R
import com.emfitsolutions.gopreach.data.passkey.PasskeyClient
import com.emfitsolutions.gopreach.data.repository.ActiveSessionInfo
import com.emfitsolutions.gopreach.data.repository.AuthRepository
import com.emfitsolutions.gopreach.data.repository.AuthResult
import com.emfitsolutions.gopreach.data.repository.CredentialStore
import com.emfitsolutions.gopreach.data.repository.LoginRequestStatus
import com.emfitsolutions.gopreach.data.repository.LoginRequestTicket
import com.emfitsolutions.gopreach.data.repository.QuickLoginCheck
import com.emfitsolutions.gopreach.data.repository.QuickLoginMethod
import com.emfitsolutions.gopreach.data.repository.QuickLoginStore
import com.emfitsolutions.gopreach.data.sync.ConnectivityObserver
import com.emfitsolutions.gopreach.data.sync.SyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AuthDebug"

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val rememberMe: Boolean = false,
    /** The password box holds a remembered password GoPreach filled in: it stays masked and cannot be shown. */
    val passwordRemembered: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** Set once sign-in succeeds; the nav layer reacts to this to route the user
     * on to either the forced-password-change flow or their home screen. */
    val requiresPasswordChange: Boolean? = null,
    val signedIn: Boolean = false,
    /** The user explicitly set up biometric login for GoPreach on this device. Distinct from
     * the device merely having a fingerprint/face — "Login with Biometrics" is always shown,
     * but only signs in when this is true. */
    val biometricEnrolled: Boolean = false,
    /** PIN / Pattern were set up on this device by the user (the buttons are only listed for a method that is set up; nothing is ever enrolled automatically). */
    val pinEnrolled: Boolean = false,
    val patternEnrolled: Boolean = false,
    /** "Biometric Login Not Set Up" message after tapping the button without enrolling. */
    val showBiometricNotSetUp: Boolean = false,
    /** A title + message dialog: PIN/Pattern/Passkey tapped without being set up, or a method turned off. */
    val notice: Pair<String, String>? = null,
    /** The PIN/Pattern sign-in dialog that's open, if any, with the last attempt's outcome. */
    val quickLoginMethod: QuickLoginMethod? = null,
    val quickLoginError: String? = null,
    val quickLoginLockedMs: Long = 0L,
    /** The server confirmed this account is signed in on another device: the "Account Already Active" dialog asks before ending that session. */
    val activeSession: ActiveSessionInfo? = null,
    /** The account is signed in elsewhere and this device is waiting for that device (or an e-mail code) to approve it. */
    val approval: ApprovalUi? = null,
    /** The password was right but the account has two-factor sign-in: the verification dialog is open. */
    val twoFactor: TwoFactorUi? = null,
)

/** What the two-factor dialog shows: which methods this account offers, the last error, and whether an e-mail code was sent. */
data class TwoFactorUi(
    val totp: Boolean,
    val recovery: Boolean,
    val emailMasked: String?,
    val busy: Boolean = false,
    val error: String? = null,
    val emailSent: Boolean = false,
)

/** What the "Waiting for approval" dialog shows. [message] is the current state in plain words; [emailMasked] is null when no code can be e-mailed. */
data class ApprovalUi(
    val device: String?,
    val emailMasked: String?,
    val message: String,
    val codeSent: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
)

/** What to repeat if the person agrees to end the other session. */
private sealed interface PendingSignIn {
    data class Password(val username: String, val password: String, val viaBiometric: Boolean) : PendingSignIn
    data object Passkey : PendingSignIn
}

class LoginViewModel(
    private val authRepository: AuthRepository,
    private val credentialStore: CredentialStore,
    private val quickLoginStore: QuickLoginStore,
    private val connectivityObserver: ConnectivityObserver,
    private val syncScheduler: SyncScheduler,
    private val biometricEnrollmentOffer: BiometricEnrollmentOffer,
    private val pendingLoginNotice: PendingLoginNotice,
    private val context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    /** The remembered accounts' usernames (not secrets). A password stays in the secure
     * store and is only read once the typed username matches one of these. */
    private var rememberedUsernames: Set<String> = emptySet()

    /** The password we filled in from the remembered login while it is still in the field untouched,
     * so it can be taken back out if the username is edited to something else. */
    private var filledPassword: String? = null
    private var passwordAutoFilled: Boolean
        get() = filledPassword != null
        set(value) {
            if (!value) filledPassword = null
            _uiState.update { it.copy(passwordRemembered = filledPassword != null) }
        }

    private var pendingSignIn: PendingSignIn? = null
    private var approvalTicket: LoginRequestTicket? = null
    private var approvalJob: kotlinx.coroutines.Job? = null

    /**
     * The password was right but another device holds the account: this device never takes the session over by itself. It waits (asking the signed-in
     * device "Is this you?" through the server), and only an APPROVED request lets the same password sign-in go through. Nothing is approved by silence:
     * when the request runs out, the sign-in is simply refused.
     */
    private fun beginApproval(ticket: LoginRequestTicket, other: ActiveSessionInfo, username: String, password: String, viaBiometric: Boolean) {
        approvalTicket = ticket
        _uiState.update { it.copy(isLoading = false, activeSession = null, approval = ApprovalUi(other.device, ticket.emailMasked, "Waiting for your other device to approve this sign-in\u2026")) }
        approvalJob?.cancel()
        approvalJob = viewModelScope.launch {
            while (true) {
                if (System.currentTimeMillis() > ticket.expiresAtMillis) { endApproval("The request expired. Nobody approved it, so you were not signed in.") ; return@launch }
                when (authRepository.loginRequestStatus(ticket)) {
                    LoginRequestStatus.APPROVED -> { onApproved(username, password, viaBiometric); return@launch }
                    LoginRequestStatus.DENIED -> { endApproval("The sign-in was denied on your other device."); return@launch }
                    LoginRequestStatus.EXPIRED -> { endApproval("The request expired. Nobody approved it, so you were not signed in."); return@launch }
                    LoginRequestStatus.PENDING -> kotlinx.coroutines.delay(3000)
                }
            }
        }
    }

    private fun onApproved(username: String, password: String, viaBiometric: Boolean) {
        val ticket = approvalTicket
        approvalTicket = null
        pendingSignIn = null
        _uiState.update { it.copy(approval = null) }
        performSignIn(username, password, viaBiometric, approval = ticket)
    }

    private fun endApproval(message: String) {
        approvalTicket = null
        pendingSignIn = null
        _uiState.update { it.copy(approval = null, isLoading = false, errorMessage = message, password = if (passwordAutoFilled) it.password else "") }
    }

    /** "Cancel" while waiting: the request is simply abandoned (it expires on the server). */
    fun cancelApproval() {
        approvalJob?.cancel()
        endApproval("Sign-in cancelled.")
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun sendApprovalEmailCode() {
        val ticket = approvalTicket ?: return
        _uiState.update { s -> s.copy(approval = s.approval?.copy(busy = true, error = null)) }
        viewModelScope.launch {
            authRepository.sendLoginEmailCode(ticket)
                .onSuccess { masked -> _uiState.update { s -> s.copy(approval = s.approval?.copy(busy = false, codeSent = true, message = "A code was sent to $masked. Enter it below.")) } }
                .onFailure { _uiState.update { s -> s.copy(approval = s.approval?.copy(busy = false, error = "The code could not be sent right now. Wait a minute and try again, or approve on your other device.")) } }
        }
    }

    fun verifyApprovalEmailCode(code: String) {
        val ticket = approvalTicket ?: return
        val pending = pendingSignIn as? PendingSignIn.Password ?: return
        _uiState.update { s -> s.copy(approval = s.approval?.copy(busy = true, error = null)) }
        viewModelScope.launch {
            authRepository.verifyLoginEmailCode(ticket, code.trim())
                .onSuccess { status ->
                    if (status == LoginRequestStatus.APPROVED) { approvalJob?.cancel(); onApproved(pending.username, pending.password, pending.viaBiometric) }
                    else _uiState.update { s -> s.copy(approval = s.approval?.copy(busy = false, error = "That code was not accepted.")) }
                }
                .onFailure { _uiState.update { s -> s.copy(approval = s.approval?.copy(busy = false, error = "That code is wrong or has expired.")) } }
        }
    }


    init {
        // CredentialStore is backed by EncryptedSharedPreferences, which can throw on a
        // Keystore failure — a "remember me" convenience must never take down the login
        // screen, so every read is guarded and the worst case is a blank form.
        rememberedUsernames = runCatching { credentialStore.rememberedUsernames() }
            .onFailure { Log.e(TAG, "Failed to read remembered usernames: ${it::class.simpleName}") }
            .getOrDefault(emptySet())
        val enrolled = runCatching { credentialStore.isBiometricEnrolled() }.getOrDefault(false)
        // Username first: nothing saved is shown when the screen opens (after a logout, a session expiry or a fresh launch). The person types the username; only a
        // username that matches a remembered one ticks "Remember me" and fills in its password, masked (see [onUsernameChange]). The password always starts empty.
        _uiState.update {
            it.copy(
                username = "",
                password = "",
                rememberMe = false,
                biometricEnrolled = enrolled,
                pinEnrolled = runCatching { quickLoginStore.isEnrolled(QuickLoginMethod.PIN) }.getOrDefault(false),
                patternEnrolled = runCatching { quickLoginStore.isEnrolled(QuickLoginMethod.PATTERN) }.getOrDefault(false),
                // e.g. "Account Setup Complete" right after the first-time setup signed the user out.
                notice = pendingLoginNotice.take()
                    ?: if (runCatching { authRepository.takeSessionEndedNotice() }.getOrDefault(false)) {
                        "Session Ended" to "Your session has ended because this account was signed in on another device."
                    } else null,
            )
        }
    }

    /** Back from "Set up my account": the new username is filled in and the person types the password they just chose. */
    fun onAccountSetUp(username: String) {
        onUsernameChange(username)
        _uiState.update { it.copy(password = "", notice = "Username ready" to "Sign in with $username and the password you just chose.") }
    }

    fun onUsernameChange(value: String) {
        val before = _uiState.value
        val changedAccount = value.trim() != before.username.trim()
        // A different username never keeps what was typed (or filled in) for the previous one.
        _uiState.update { it.copy(username = value, errorMessage = null, password = if (changedAccount) "" else it.password) }
        if (changedAccount) passwordAutoFilled = false
        // Case-sensitive: "Ana" is not "ana", so a different spelling never brings back the remembered password.
        val matches = value.trim().isNotEmpty() && value.trim() in rememberedUsernames
        // "Remember me" is shown ticked only for the account this device remembered, once its username has been typed.
        if (changedAccount) _uiState.update { it.copy(rememberMe = matches) }
        val current = _uiState.value
        if (matches && current.password.isEmpty()) {
            // Only the remembered account's own username unlocks the saved password.
            val saved = runCatching { credentialStore.rememberedPasswordFor(value) }.getOrNull()
            if (saved != null) {
                filledPassword = saved
                _uiState.update { it.copy(password = saved, passwordRemembered = true) }
            }
        } else if (!matches && passwordAutoFilled) {
            passwordAutoFilled = false
            _uiState.update { it.copy(password = "") }
        }
    }

    fun onPasswordChange(value: String) {
        val filled = filledPassword
        // Editing a filled-in password starts it over: it is never revealed or partly kept (only what was typed after it).
        val next = if (filled != null && value != filled) (if (value.startsWith(filled)) value.removePrefix(filled) else "") else value
        if (filled != null && value != filled) passwordAutoFilled = false
        _uiState.update { it.copy(password = next, errorMessage = null) }
    }

    /** Unticking "Remember me" forgets the typed account's remembered password at once (other accounts stay). */
    fun onRememberMeChange(value: Boolean) {
        _uiState.update { it.copy(rememberMe = value) }
        if (value) return
        val username = _uiState.value.username.trim()
        if (username in rememberedUsernames) {
            runCatching { credentialStore.forget(username) }.onFailure { Log.e(TAG, "Failed to forget remembered login: ${it::class.simpleName}") }
            rememberedUsernames = rememberedUsernames - username
        }
        if (passwordAutoFilled) {
            passwordAutoFilled = false
            _uiState.update { it.copy(password = "") }
        }
    }

    fun signIn() {
        val state = _uiState.value
        // The ViewModel is the one place every entry point funnels through, so "never start a
        // second sign-in while one is already running" belongs here, not in each caller.
        if (state.isLoading) return
        val username = state.username.trim()
        val password = state.password
        val validationError = when {
            username.isBlank() && password.isBlank() -> context.getString(R.string.login_error_missing_fields)
            username.isBlank() -> context.getString(R.string.login_error_missing_username)
            password.isBlank() -> context.getString(R.string.login_error_missing_password)
            else -> null
        }
        Log.d(TAG, "Username validation result: ${if (username.isBlank()) "MISSING" else "OK"}")
        Log.d(TAG, "Password validation result: ${if (password.isBlank()) "MISSING" else "OK"}")
        if (validationError != null) {
            _uiState.update { it.copy(errorMessage = validationError) }
            return
        }
        performSignIn(username, password, viaBiometric = false)
    }

    /** "Login with Biometrics" tapped. Returns true only when the biometric prompt should be shown:
     * biometric login must have been enrolled for GoPreach first, and the device must still have a
     * biometric. Otherwise nothing is authenticated and the user is told why. */
    fun onBiometricButtonClick(deviceHasBiometrics: Boolean): Boolean {
        if (_uiState.value.isLoading) return false
        val enrolled = runCatching { credentialStore.isBiometricEnrolled() }.getOrDefault(false)
        _uiState.update { it.copy(biometricEnrolled = enrolled) }
        if (!enrolled) {
            _uiState.update { it.copy(showBiometricNotSetUp = true) }
            return false
        }
        if (!deviceHasBiometrics) {
            _uiState.update { it.copy(errorMessage = "This device has no fingerprint, face or screen lock set up.") }
            return false
        }
        return true
    }

    fun dismissBiometricNotSetUp() = _uiState.update { it.copy(showBiometricNotSetUp = false) }

    /** "Login with PIN/Pattern" tapped: sign-in is only offered once that method was set up on this device. */
    fun onQuickLoginClick(method: QuickLoginMethod) {
        if (_uiState.value.isLoading) return
        val enrolled = runCatching { quickLoginStore.isEnrolled(method) }.getOrDefault(false)
        if (!enrolled) {
            val message = when (method) {
                QuickLoginMethod.PIN -> "Please log in using your username and password first, then create a PIN in Account Settings."
                QuickLoginMethod.PATTERN -> "Please log in using your username and password first, then create a Pattern in Account Settings."
            }
            _uiState.update { it.copy(notice = "${method.label} Login Not Set Up" to message) }
            return
        }
        _uiState.update {
            it.copy(
                quickLoginMethod = method,
                quickLoginError = null,
                quickLoginLockedMs = runCatching { quickLoginStore.lockRemainingMs(method) }.getOrDefault(0L),
            )
        }
    }

    /**
     * "Login with Passkey": the system passkey sheet lists the passkeys saved for GoPreach on this phone; the one picked is checked by the
     * server, which signs the person in to their own account. [activityContext] must be the Activity (the sheet is shown over it); it is only
     * used for this one call and not kept.
     */
    fun onPasskeyClick(activityContext: Context, endOtherSession: Boolean = false) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                if (!connectivityObserver.isOnline()) {
                    _uiState.update { it.copy(isLoading = false, errorMessage = "Passkey sign-in needs an internet connection. Use your username and password to sign in offline.") }
                    return@launch
                }
                when (val result = authRepository.signInWithPasskey(endOtherSession) { options -> PasskeyClient.get(activityContext, options) }) {
                    is AuthResult.Success -> {
                        syncScheduler.triggerSyncIfOnline()
                        _uiState.update { it.copy(isLoading = false, signedIn = true, requiresPasswordChange = result.requiresPasswordChange) }
                    }
                    is AuthResult.Error -> {
                        if (result.activeSession != null) pendingSignIn = PendingSignIn.Passkey
                        _uiState.update { it.copy(isLoading = false, errorMessage = if (result.activeSession != null) null else result.message, activeSession = result.activeSession) }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected passkey error: ${e::class.simpleName}")
                _uiState.update { it.copy(isLoading = false, errorMessage = "Something went wrong. Please try again.") }
            }
        }
    }

    /** Whose account a PIN/Pattern would sign in — shown in the dialog so it's clear who is signing in. */
    fun quickLoginUsername(method: QuickLoginMethod): String? = runCatching { quickLoginStore.username(method) }.getOrNull()

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }
    fun dismissQuickLogin() = _uiState.update { it.copy(quickLoginMethod = null, quickLoginError = null, quickLoginLockedMs = 0L) }

    /** A PIN/Pattern was entered. A correct one runs the normal server-verified sign-in with the account's own
     * credentials; a wrong one counts toward a temporary lock. */
    fun onQuickLoginSecret(method: QuickLoginMethod, secret: String) {
        if (_uiState.value.isLoading) return
        when (val check = runCatching { quickLoginStore.verify(method, secret) }.getOrDefault(QuickLoginCheck.NotSetUp)) {
            is QuickLoginCheck.Success -> {
                dismissQuickLogin()
                performSignIn(check.username, check.password, viaBiometric = true)
            }
            is QuickLoginCheck.Wrong -> _uiState.update {
                it.copy(quickLoginError = "Wrong ${method.label}. ${check.attemptsBeforeLock} ${if (check.attemptsBeforeLock == 1) "try" else "tries"} left before a short lock.")
            }
            is QuickLoginCheck.Locked -> _uiState.update { it.copy(quickLoginError = null, quickLoginLockedMs = check.remainingMs) }
            QuickLoginCheck.Disabled -> _uiState.update {
                it.copy(
                    pinEnrolled = if (method == QuickLoginMethod.PIN) false else it.pinEnrolled,
                    patternEnrolled = if (method == QuickLoginMethod.PATTERN) false else it.patternEnrolled,
                    quickLoginMethod = null,
                    quickLoginError = null,
                    quickLoginLockedMs = 0L,
                    notice = "${method.label} Login Turned Off" to "Too many wrong tries. Please log in with your username and password, then set up your ${method.label} again.",
                )
            }
            QuickLoginCheck.NotSetUp -> _uiState.update { it.copy(quickLoginMethod = null, notice = "${method.label} Login Not Set Up" to "Please log in using your username and password first.") }
        }
    }

    /** Invoked after [androidx.biometric.BiometricPrompt] reports success — only then is the
     * enrolled credential read, and the normal sign-in runs with it. */
    fun onBiometricAuthSucceeded() {
        if (_uiState.value.isLoading) return
        val saved = runCatching { credentialStore.readBiometric() }.getOrNull() ?: run {
            _uiState.update { it.copy(errorMessage = context.getString(R.string.login_error_no_saved_credential)) }
            return
        }
        performSignIn(saved.first, saved.second, viaBiometric = true)
    }

    fun onBiometricError(message: String) = _uiState.update { it.copy(errorMessage = message) }

    /** "Offline Login" spec §1 — no network means Firebase's own sign-in call
     * can't be made at all (it always requires a round trip; there's no offline
     * path in the SDK), so this checks connectivity first and, when offline,
     * verifies against the locally-hashed credential saved by this device's
     * last successful *online* sign-in instead — see
     * [AuthRepository.offlineSignIn]. "Remember me"'s saved pair is unrelated
     * (that's for the optional biometric shortcut) and isn't touched here. */
    /** "Cancel" on the Account Already Active dialog: nothing was changed on the server, the other session stays. */
    fun cancelEndOtherSession() {
        pendingSignIn = null
        _uiState.update { it.copy(activeSession = null, password = if (passwordAutoFilled) it.password else "") }
    }

    /** "End Other Session and Continue": repeats the sign-in that was just checked, this time telling the server to end the other session first. */
    fun confirmEndOtherSession(activityContext: Context) {
        val pending = pendingSignIn ?: return
        if (_uiState.value.isLoading) return
        pendingSignIn = null
        _uiState.update { it.copy(activeSession = null) }
        when (pending) {
            is PendingSignIn.Password -> performSignIn(pending.username, pending.password, pending.viaBiometric, endOtherSession = true)
            PendingSignIn.Passkey -> onPasskeyClick(activityContext, endOtherSession = true)
        }
    }

    private fun performSignIn(username: String, password: String, viaBiometric: Boolean, endOtherSession: Boolean = false, approval: LoginRequestTicket? = null) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            // Bug fix ("Never allow: Infinite Loading, Frozen Login Button") —
            // a try/finally around the whole request, not just a when-branch
            // on the two AuthResult cases: [AuthRepository.signIn]/
            // [offlineSignIn] already guarantee they never throw, but
            // [connectivityObserver.isOnline] itself is a plain
            // ConnectivityManager call outside that guarantee, and this
            // finally block is what makes "isLoading always ends up false
            // again" true regardless of what actually goes wrong, not just
            // for the two outcomes this function already anticipated.
            try {
                val online = connectivityObserver.isOnline()
                Log.d(TAG, "Database/API connection result: ${if (online) "ONLINE" else "OFFLINE"}")
                val result = if (online) authRepository.signIn(username, password, endOtherSession, approval) else authRepository.offlineSignIn(username, password)
                when (result) {
                    is AuthResult.Success -> {
                        onAuthSuccess(result, username, password, viaBiometric)
                    }
                    is AuthResult.Error -> {
                        Log.d(TAG, "Authentication result: FAILED")
                        val challenge = result.twoFactor
                        if (challenge != null) {
                            beginTwoFactor(challenge, username, password, viaBiometric)
                            return@launch
                        }
                        if (result.activeSession != null) {
                            // Only a server-confirmed live session on another device asks first; the password is kept in memory just to repeat this sign-in.
                            pendingSignIn = PendingSignIn.Password(username, password, viaBiometric)
                            val activeInfo = result.activeSession!!
                            val ticket = activeInfo.request
                            if (ticket != null) beginApproval(ticket, activeInfo, username, password, viaBiometric)
                            else _uiState.update { it.copy(isLoading = false, activeSession = result.activeSession) }
                            return@launch
                        }
                        if (viaBiometric && result.message.contains("Invalid username or password", ignoreCase = true)) {
                            // The saved password no longer works (it was changed elsewhere): drop every saved
                            // unlock so nothing keeps trying a stale password, and ask for a fresh set-up.
                            runCatching { credentialStore.clearBiometric(); quickLoginStore.disableAll() }
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    biometricEnrolled = false,
                                    pinEnrolled = false,
                                    patternEnrolled = false,
                                    notice = "Login Methods Turned Off" to "Your saved sign-in is out of date, so PIN, Pattern and Biometrics were turned off. Please log in with your username and password and set them up again.",
                                )
                            }
                            return@launch
                        }
                        if (!viaBiometric && passwordAutoFilled && result.message.contains("Invalid username or password", ignoreCase = true)) {
                            // The remembered password no longer works (changed elsewhere): it is forgotten, so it is not filled in again.
                            runCatching { credentialStore.forget(username) }
                            rememberedUsernames = rememberedUsernames - username
                            passwordAutoFilled = false
                            _uiState.update { it.copy(password = "", rememberMe = false) }
                        }
                        _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected login error: ${e::class.simpleName}")
                _uiState.update { it.copy(isLoading = false, errorMessage = "Something went wrong. Please try again.") }
            }
        }
    }

    /** Everything that follows a successful sign-in, whether the password alone or the password and a second factor completed it. */
    private suspend fun onAuthSuccess(result: AuthResult.Success, username: String, password: String, viaBiometric: Boolean) {
        Log.d(TAG, "Authentication result: SUCCESS")
        // Bug fix: a real, successful sign-in must never be
        // reported as a failure just because the "Remember
        // me" convenience write afterward hit a Keystore
        // error — this is a non-essential side effect of an
        // otherwise-complete login, so it's caught and
        // logged, not allowed to fall through to this
        // function's own catch block below and overwrite a
        // real success with an error message.
        runCatching {
            // A biometric sign-in leaves the Remember Login choice alone.
            if (viaBiometric) return@runCatching
            // Only this account changes: other remembered accounts stay as they are.
            if (_uiState.value.rememberMe) {
                credentialStore.save(username, password)
                rememberedUsernames = rememberedUsernames + username
            } else {
                credentialStore.forget(username)
                rememberedUsernames = rememberedUsernames - username
            }
        }.onFailure { Log.e(TAG, "Failed to update saved credential: ${it::class.simpleName}") }
        // "Automatically start synchronization when... the user
        // logs in" — this device may have pending writes queued
        // from a previous session (or simply hasn't had a
        // connectivity transition since launch, so
        // SyncScheduler's own automatic triggers never fired
        // yet); a fresh login is a natural moment to flush
        // rather than waiting on the 15-minute periodic floor.
        syncScheduler.triggerSyncIfOnline()
        // After a password sign-in, offer (never silently do) biometric login — only if the
        // device has a biometric, it isn't already enrolled for this account, and the user
        // hasn't said "not now". The offer is shown from the nav graph, since the login
        // screen itself goes away as soon as the session is signed in.
        val offer = !viaBiometric && !result.requiresPasswordChange && runCatching {
            deviceCanAuthenticate(context) &&
                !credentialStore.biometricOfferDeclined() &&
                !(credentialStore.isBiometricEnrolled() && credentialStore.biometricUsername().equals(username, ignoreCase = true))
        }.getOrDefault(false)
        if (offer) biometricEnrollmentOffer.offer(username, password)
        _uiState.update {
            it.copy(isLoading = false, signedIn = true, requiresPasswordChange = result.requiresPasswordChange)
        }
    }

    // ---- Two-factor sign-in: the password was right, the account asks for a code before anything is signed in ----
    private var twoFactorChallenge: com.emfitsolutions.gopreach.data.repository.TwoFactorChallenge? = null
    private var twoFactorCredentials: Triple<String, String, Boolean>? = null

    private fun beginTwoFactor(challenge: com.emfitsolutions.gopreach.data.repository.TwoFactorChallenge, username: String, password: String, viaBiometric: Boolean) {
        twoFactorChallenge = challenge
        twoFactorCredentials = Triple(username, password, viaBiometric)
        _uiState.update { it.copy(isLoading = false, errorMessage = null, twoFactor = TwoFactorUi(challenge.totp, challenge.recovery, challenge.emailMasked)) }
    }

    /** Leaves the verification dialog; nothing was signed in, so only the typed password is forgotten. */
    fun cancelTwoFactor() {
        twoFactorChallenge = null
        twoFactorCredentials = null
        _uiState.update { it.copy(twoFactor = null, isLoading = false, password = if (passwordAutoFilled) it.password else "") }
    }

    fun sendTwoFactorEmail() {
        val challenge = twoFactorChallenge ?: return
        _uiState.update { s -> s.copy(twoFactor = s.twoFactor?.copy(busy = true, error = null)) }
        viewModelScope.launch {
            authRepository.sendTwoFactorEmailCode(challenge)
                .onSuccess { _uiState.update { s -> s.copy(twoFactor = s.twoFactor?.copy(busy = false, emailSent = true)) } }
                .onFailure { _uiState.update { s -> s.copy(twoFactor = s.twoFactor?.copy(busy = false, error = "A code could not be sent right now. Use your authenticator app or a recovery code.")) } }
        }
    }

    fun verifyTwoFactor(kind: com.emfitsolutions.gopreach.data.repository.SecondFactor, code: String, trustDevice: Boolean) {
        val challenge = twoFactorChallenge ?: return
        val (username, password, viaBiometric) = twoFactorCredentials ?: return
        if (code.isBlank() || _uiState.value.twoFactor?.busy == true) return
        _uiState.update { s -> s.copy(twoFactor = s.twoFactor?.copy(busy = true, error = null)) }
        viewModelScope.launch {
            try {
                when (val result = authRepository.completeTwoFactor(username, password, challenge, kind, code, trustDevice)) {
                    is AuthResult.Success -> {
                        twoFactorChallenge = null
                        twoFactorCredentials = null
                        _uiState.update { it.copy(twoFactor = null) }
                        onAuthSuccess(result, username, password, viaBiometric)
                    }
                    is AuthResult.Error -> {
                        // An expired or used-up challenge ends the dialog; a wrong code keeps it open for another try.
                        val ended = result.message.contains("expired", ignoreCase = true)
                        if (ended) cancelTwoFactor()
                        _uiState.update { s -> if (ended) s.copy(errorMessage = result.message) else s.copy(twoFactor = s.twoFactor?.copy(busy = false, error = result.message)) }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected two-factor error: ${e::class.simpleName}")
                _uiState.update { s -> s.copy(twoFactor = s.twoFactor?.copy(busy = false, error = "Something went wrong. Please try again.")) }
            }
        }
    }
    fun consumeNavigationEvent() {
        _uiState.update { it.copy(signedIn = false, requiresPasswordChange = null) }
    }
}
