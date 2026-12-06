package com.emfitsolutions.gopreach.data.repository

import com.emfitsolutions.gopreach.data.model.Person
import com.emfitsolutions.gopreach.data.sync.RemoteCollections
import com.emfitsolutions.gopreach.platform.Log
import com.emfitsolutions.gopreach.platform.nowMillis
import com.emfitsolutions.gopreach.data.model.PasswordResetRequest
import com.emfitsolutions.gopreach.data.model.RoleAssignment
import com.emfitsolutions.gopreach.data.model.RoleType
import com.emfitsolutions.gopreach.domain.CredentialGenerator
import com.emfitsolutions.gopreach.domain.PermissionChecker
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/** "Fix the Login API and Database Errors... Display user-friendly messages...
 * Do not expose database errors directly to users" — every real failure mode
 * [AuthRepository.signIn] can hit, mapped to the exact wording the audit
 * spec's own examples use, instead of surfacing a raw Firebase exception
 * message (which can be a technical string, or occasionally null) straight to
 * the Login screen. Centralized here so both [AuthRepository.signIn] and
 * [AuthRepository.createSecondaryAuthAccount]'s callers could reuse the same
 * mapping if a future auth entry point needs it. */
private const val SIGN_IN_TIMEOUT_MS = 15_000L
/** Longer than a password sign-in: it includes the time the person spends on the system passkey sheet. */
private const val PASSKEY_TIMEOUT_MS = 120_000L

/** Thrown by a platform passkey manager when the person backs out or has no usable passkey; the message is shown as-is. */
class PasskeyCancelled(message: String) : Exception(message)
private fun friendlyAuthErrorMessage(e: Throwable): String = when (e) {
    is TimeoutCancellationException -> "Connection timeout. Please check your internet connection and try again."
    is AuthFailure.Network -> "No internet connection. Please check your connection and try again."
    is AuthFailure.TooManyRequests -> "Too many attempts. Please wait a moment and try again."
    is AuthFailure.InvalidCredentials, is AuthFailure.InvalidUser -> "Invalid username or password."
    else -> "Server temporarily unavailable. Please try again later."
}

sealed class AuthResult {
    data class Success(val person: Person, val requiresPasswordChange: Boolean) : AuthResult()
    /** [activeSession] is set only when the server confirmed that the account is signed in on another device: the screen then asks before ending it. */
    data class Error(val message: String, val activeSession: ActiveSessionInfo? = null, val twoFactor: TwoFactorChallenge? = null) : AuthResult()
}

data class TempCredentials(
    val username: String,
    val temporaryPassword: String,
    val shareableLink: String,
    val personId: String = "",
)

/**
 * Firebase Auth wiring for spec §4.5 (first-login/temp-credential flow) and §5.1/5.2
 * (username+password login, forgot password). See [authEmailFor] for how a
 * username-based login maps onto Firebase's email-based accounts.
 */
class AuthRepository(
    private val auth: AuthService,
    private val remote: RemoteCollections,
    private val personRepository: PersonRepository,
    private val roleAssignmentRepository: RoleAssignmentRepository,
    private val auditLogRepository: AuditLogRepository,
    private val offlineAuthStore: OfflineAuthStore,
    private val offlineSessionMarker: OfflineSessionMarker,
    private val syncEngine: com.emfitsolutions.gopreach.data.sync.SyncEngine,
    private val accountStatuses: AccountStatusRepository,
) {
    private companion object {
        /** "ADD LOGIN DEBUGGING... DO NOT LOG: Passwords, Tokens, Password
         * Hashes, Secrets" — every log line below reports only
         * booleans/counts, never a username, password, Firebase ID token,
         * or [Person.username]. */
        const val TAG = "AuthDebug"
    }

    private val _signInEvents = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits once for every successful sign-in (password, remembered, biometric, offline), so the session timer starts a fresh idle window. */
    val signInEvents: kotlinx.coroutines.flow.SharedFlow<Unit> = _signInEvents

    val currentPersonId: String?
        get() = personIdFromAuthEmail(auth.currentUser?.email) ?: offlineSessionMarker.personId.value

    suspend fun findPersonByUsername(username: String): Person? =
        remote.findFirst("people", "username", username, Person::class)

    /** True once if this device was just signed out because the account signed in somewhere else. */
    fun takeSessionEndedNotice(): Boolean = auth.takeSessionEndedNotice()

    suspend fun loginRequestStatus(ticket: LoginRequestTicket): LoginRequestStatus = runCatching { auth.loginRequestStatus(ticket) }.getOrDefault(LoginRequestStatus.PENDING)
    suspend fun sendLoginEmailCode(ticket: LoginRequestTicket): Result<String> = runCatching { auth.sendLoginEmailCode(ticket) }
    suspend fun verifyLoginEmailCode(ticket: LoginRequestTicket, code: String): Result<LoginRequestStatus> = runCatching { auth.verifyLoginEmailCode(ticket, code) }
    suspend fun pendingLoginRequests(): List<PendingLoginRequest> = runCatching { auth.pendingLoginRequests() }.getOrDefault(emptyList())
    suspend fun decideLoginRequest(id: String, approve: Boolean): Boolean = auth.decideLoginRequest(id, approve)

    /** Ministry Coordinates Tracker links and GoPreach sign-ups this person may approve. Never throws (offline: none shown). */
    suspend fun pendingLinkRequests(): List<PendingLinkRequest> = runCatching { auth.pendingLinkRequests() }.getOrDefault(emptyList())
    suspend fun decideLinkRequest(id: String, approve: Boolean): Boolean = runCatching { auth.decideLinkRequest(id, approve) }.getOrDefault(false)

    // "Set up my account": a publisher record without a username asks an officer, then chooses a username and password (then signs in normally).
    suspend fun setupFind(firstName: String, middleName: String, lastName: String, suffix: String) = auth.setupFind(firstName, middleName, lastName, suffix)
    suspend fun setupRequest(candidate: SetupCandidate) = auth.setupRequest(candidate)
    suspend fun setupStatus(ticket: SetupTicket) = auth.setupStatus(ticket)
    suspend fun setupCancel(ticket: SetupTicket) = auth.setupCancel(ticket)
    suspend fun setupCreate(ticket: SetupTicket, username: String, password: String) = auth.setupCreate(ticket, username, password)
    fun savedSetupTicket(): SetupTicket? = auth.savedSetupTicket()
    fun forgetSetupTicket() = auth.forgetSetupTicket()

    suspend fun signIn(username: String, password: String, endOtherSession: Boolean = false, approval: LoginRequestTicket? = null): AuthResult {
        Log.d(TAG, "Login request started")
        return try {
            withTimeout(SIGN_IN_TIMEOUT_MS) { signInInternal(username, password, endOtherSession, approval) }
        } catch (e: AuthFailure.TwoFactorRequired) {
            // The password was right; the second factor decides. Nothing is signed in yet.
            AuthResult.Error("Enter your verification code to finish signing in.", twoFactor = e.challenge)
        } catch (e: AuthFailure.SessionActive) {
            AuthResult.Error("This account is already signed in on another device.", e.session)
        } catch (e: Exception) {
            // Bug fix — "the application must never remain stuck": this used to
            // only wrap the Firebase Auth call itself in try/catch. A timeout,
            // or any exception from findPersonByUsername/roleAssignmentRepository
            // (both plain Firestore/Room reads with their own failure modes —
            // a dropped connection mid-query, a security-rules rejection, ...)
            // used to propagate straight out of this function uncaught, which
            // left [com.emfitsolutions.gopreach.ui.screens.login.LoginViewModel]
            // with an exception thrown out of its own coroutine — the "infinite
            // loading" bug the login audit spec calls out by name, since nothing
            // downstream of a truly *uncaught* exception ever gets to flip
            // isLoading back to false. Every path through this function now
            // always returns a normal [AuthResult] instead.
            Log.e(TAG, "Login request failed: ${e::class.simpleName}")
            AuthResult.Error(friendlyAuthErrorMessage(e))
        }
    }

    /**
     * Passkey sign-in. [getAssertion] is the phone's passkey manager: it receives the server's challenge options (JSON) and returns the signed
     * answer (JSON), or throws [PasskeyCancelled] if the person backs out / has no passkey. After the server accepts it the account is signed in
     * exactly like a password sign-in (same deactivated-account check, caches and audit entry); no password verifier is saved, as none was typed.
     */
    suspend fun signInWithPasskey(endOtherSession: Boolean = false, getAssertion: suspend (optionsJson: String) -> String): AuthResult {
        return try {
            withTimeout(PASSKEY_TIMEOUT_MS) {
                val challenge = auth.passkeyLoginOptions()
                val answer = getAssertion(challenge.optionsJson)
                val sessionId = challenge.sessionId ?: return@withTimeout AuthResult.Error("The server sent no passkey session.")
                val username = auth.passkeyLogin(sessionId, answer, endOtherSession)
                val person = username?.let { findPersonByUsername(it) }
                    ?: run { auth.signOut(); return@withTimeout AuthResult.Error("This passkey's account could not be found.") }
                val roleAssignments = roleAssignmentRepository.observeForPerson(person.id).first()
                if (!PermissionChecker.isAccountUsable(person, roleAssignments)) {
                    auth.signOut()
                    return@withTimeout AuthResult.Error("This account has been deactivated. Contact your administrator.")
                }
                personRepository.cacheFromServer(person)
                offlineSessionMarker.save(person.id)
                _signInEvents.tryEmit(Unit)
                auditLogRepository.log(actorPersonId = person.id, action = "SIGN_IN")
                AuthResult.Success(person, requiresPasswordChange = person.isTemporaryCredential)
            }
        } catch (e: AuthFailure.SessionActive) {
            AuthResult.Error("This account is already signed in on another device.", e.session)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            AuthResult.Error("Passkey sign-in took too long. Please try again.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: PasskeyCancelled) {
            AuthResult.Error(e.message ?: "Passkey sign-in was cancelled.")
        } catch (e: Exception) {
            Log.e(TAG, "Passkey sign-in failed: ${e::class.simpleName}")
            AuthResult.Error(if (e is AuthFailure.InvalidCredentials) "That passkey wasn't accepted. Use your username and password instead." else friendlyAuthErrorMessage(e))
        }
    }

    /** Adds a passkey to the signed-in account. [createCredential] is the phone's passkey manager (options JSON in, response JSON out). Returns an error message, or null on success. */
    suspend fun addPasskey(name: String, createCredential: suspend (optionsJson: String) -> String): String? = try {
        val response = createCredential(auth.passkeyRegisterOptions())
        auth.passkeyRegister(response, name)
        null
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: PasskeyCancelled) {
        e.message ?: "Passkey set-up was cancelled."
    } catch (e: Exception) {
        Log.e(TAG, "Adding a passkey failed: ${e::class.simpleName}")
        friendlyAuthErrorMessage(e)
    }

    suspend fun passkeys(): Result<List<PasskeyInfo>> = runCatching { auth.passkeyList() }

    suspend fun removePasskey(id: String): Boolean = runCatching { auth.passkeyDelete(id) }.getOrDefault(false)

    private suspend fun signInInternal(username: String, password: String, endOtherSession: Boolean, approval: LoginRequestTicket? = null): AuthResult {
        // The first request after the server has been idle can reach it while it is still starting up: try the lookup once more
        // before reporting "Server temporarily unavailable" (the second try used to succeed when the person tapped Sign in again).
        val person = try {
            findPersonByUsername(username)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "User lookup failed, retrying once: ${e::class.simpleName}")
            kotlinx.coroutines.delay(1_500)
            findPersonByUsername(username)
        }
        Log.d(TAG, "User found: ${person != null}")
        if (person == null) return AuthResult.Error("Invalid username or password.")
        // Spec §9: a deactivated/suspended account must never sign in again,
        // regardless of what its RoleAssignments say — checked *before* touching
        // Firebase Auth so a disabled account doesn't even get to try.
        // "CREATING PUBLISHER" spec: a Removed Publisher (with no other Admin
        // role) is blocked the same way — see PermissionChecker's two-arg
        // isAccountUsable overload.
        val roleAssignments = roleAssignmentRepository.observeForPerson(person.id).first()
        Log.d(TAG, "Roles found: ${roleAssignments.size}")
        if (!PermissionChecker.isAccountUsable(person, roleAssignments)) {
            Log.d(TAG, "Account usable: FALSE")
            return AuthResult.Error("This account has been deactivated. Contact your administrator.")
        }
        auth.signIn(authEmailFor(person.id), password, endOtherSession, approval)
        Log.d(TAG, "Password verified: TRUE")
        return finishSignIn(person, username, password)
    }

    /**
     * The second step of a sign-in with two-factor: answers the [challenge] a password sign-in left, then finishes exactly like a password sign-in.
     * [password] is only used for the offline verifier (never stored in clear).
     */
    suspend fun completeTwoFactor(username: String, password: String, challenge: TwoFactorChallenge, kind: SecondFactor, code: String, trustDevice: Boolean): AuthResult = try {
        withTimeout(SIGN_IN_TIMEOUT_MS) {
            val person = findPersonByUsername(username) ?: return@withTimeout AuthResult.Error("Invalid username or password.")
            auth.verifyTwoFactor(challenge, kind, code, trustDevice)
            finishSignIn(person, username, password)
        }
    } catch (e: AuthFailure.InvalidCode) {
        AuthResult.Error("That code is not right." + (e.triesLeft?.let { " You can try $it more time(s)." } ?: ""))
    } catch (e: AuthFailure.ChallengeExpired) {
        AuthResult.Error("Your sign-in expired. Please sign in again.")
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Two-factor verification failed: ${e::class.simpleName}")
        AuthResult.Error(friendlyAuthErrorMessage(e))
    }

    /** E-mails the sign-in code to the confirmed recovery address; returns the masked address. */
    suspend fun sendTwoFactorEmailCode(challenge: TwoFactorChallenge): Result<String> = runCatching { auth.sendTwoFactorEmailCode(challenge) }

    /** What follows a verified sign-in, however it was verified: caches, offline verifier, session marker, audit entry. */
    private suspend fun finishSignIn(person: Person, username: String, password: String): AuthResult {
        // Cache-only: a stale pre-sign-in snapshot must never get queued as a
        // pending upload here (see PersonRepository.cacheFromServer's doc
        // comment) — it would race, and could clobber, UserSession
        // .syncActiveRoleContext's own write of activeCongregationId/
        // activeAdminRole for this same session.
        // A different person than the one this device last synced for: the previous account's downloaded copy goes and the download restarts (see SyncEngine.claimCacheFor). Never blocks sign-in.
        accountStatuses.clear() // the previous account's password-status list never shows to the next one
        runCatching { syncEngine.claimCacheFor(person.id) }.onFailure { Log.e(TAG, "Account switch bookkeeping failed: ${it::class.simpleName}") }
        personRepository.cacheFromServer(person)
        // "Offline Login" spec §1-§2: securely cache a hashed verifier for this
        // exact username/password (never the password itself) so a later
        // sign-in attempt with no network can still be verified — see
        // [offlineSignIn]. Independent of the "Remember me" checkbox, which is
        // a separate, opt-in biometric-unlock convenience.
        //
        // Deliberately non-fatal: this is a side effect of an already-
        // successful Firebase sign-in, backed by the same
        // EncryptedSharedPreferences mechanism that can throw on a Keystore
        // failure (see LoginViewModel's own doc comment on this) — a glitch
        // here must never turn a real, successful login into a reported
        // failure, it just means offline sign-in won't be available later.
        runCatching { offlineAuthStore.saveVerifier(username, password, person.id) }
            .onFailure { Log.e(TAG, "Failed to save offline verifier: ${it::class.simpleName}") }
        offlineSessionMarker.save(person.id)
        _signInEvents.tryEmit(Unit)
        auditLogRepository.log(actorPersonId = person.id, action = "SIGN_IN")
        Log.d(TAG, "Navigation result: SUCCESS")
        return AuthResult.Success(person, requiresPasswordChange = person.isTemporaryCredential)
    }

    /** "Offline Login" spec §1 — used instead of [signIn] whenever the device has
     * no network connection. Verifies the entered password against the hashed
     * verifier saved by the most recent successful *online* [signIn] on this
     * device (never touches the network, never compares a stored plaintext
     * password), then grants access using whatever Person/RoleAssignment data is
     * already cached locally from that prior session (spec §1: "the user's last
     * synchronized permissions and scope") — see [OfflineSessionMarker] for how
     * this makes [UserSession] treat the app as signed in without
     * `FirebaseAuth.currentUser`, which Firebase's SDK has no offline path to
     * populate. */
    suspend fun offlineSignIn(username: String, password: String): AuthResult {
        return try {
            Log.d(TAG, "Login request started (offline)")
            val personId = offlineAuthStore.verify(username, password)
            Log.d(TAG, "Password verified: ${personId != null}")
            if (personId == null) {
                // Bug fix — distinguish "you've never signed in successfully
                // on this exact device before" (there's nothing to verify
                // against at all) from "wrong password for a device that
                // does have a cached sign-in" — these used to both show the
                // same "Invalid username or password.", which reads as a
                // typo when the real problem is "you need one online
                // sign-in first."
                return if (offlineAuthStore.hasSavedVerifierFor(username)) {
                    AuthResult.Error("Invalid username or password.")
                } else {
                    AuthResult.Error("No internet connection, and no offline sign-in is available yet for this account on this device. Connect to the internet at least once, then try again.")
                }
            }
            val person = personRepository.get(personId)
                ?: return AuthResult.Error("No local data available for this account yet. Connect to the internet at least once, then try again.")
            val roleAssignments = roleAssignmentRepository.observeForPerson(personId).first()
            Log.d(TAG, "Roles found: ${roleAssignments.size}")
            if (!PermissionChecker.isAccountUsable(person, roleAssignments)) {
                return AuthResult.Error("This account has been deactivated. Contact your administrator.")
            }
            offlineSessionMarker.save(personId)
            _signInEvents.tryEmit(Unit)
            Log.d(TAG, "Navigation result: SUCCESS (offline)")
            AuthResult.Success(person, requiresPasswordChange = person.isTemporaryCredential)
        } catch (e: Exception) {
            // Same "must never remain stuck" guarantee as signIn() —
            // offlineSignIn touches no network, but Room/
            // EncryptedSharedPreferences reads can still fail (e.g. a
            // Keystore error on a very old/misbehaving device).
            Log.e(TAG, "Offline login request failed: ${e::class.simpleName}")
            AuthResult.Error("Couldn't sign in. Please try again.")
        }
    }

    fun signOut() {
        auth.signOut()
        offlineSessionMarker.clear()
    }

    /**
     * Creates a Person + RoleAssignment with single-use temp credentials (spec
     * §4.2-4.4). Uses a throwaway secondary [FirebaseApp] instance to create the new
     * Auth account so it never disturbs [enrollingPersonId]'s active session — the
     * client SDK otherwise signs you in as whichever user you just created.
     */
    suspend fun createAccountWithTempCredentials(
        person: Person,
        roleAssignment: (personId: String) -> RoleAssignment,
        enrollingPersonId: String,
        /** Pre-generated by a caller that must claim something (a Circuit Code) for the account before it exists. */
        personId: String = CredentialGenerator.newPersonId(),
    ): TempCredentials {
        val username = uniqueUsername(CredentialGenerator.baseUsername(person.firstName, person.lastName))
        val tempPassword = CredentialGenerator.temporaryPassword()

        createSecondaryAuthAccount(personId, tempPassword)

        val finalPerson = person.copy(
            id = personId,
            username = username,
            isTemporaryCredential = true,
            temporaryPassword = tempPassword,
            createdAt = nowMillis(),
            createdByPersonId = enrollingPersonId,
        )
        // saveNow, not save: this document must exist on the server the
        // instant this function returns, not whenever someone next taps
        // "Sync to Server" — the very first thing a freshly enrolled user
        // does is sign in, almost always on a different device than the one
        // that enrolled them, and sign-in looks this up straight from
        // Firestore (see findPersonByUsername). Safe to do synchronously
        // here specifically because createSecondaryAuthAccount above already
        // proved this device is online right now. See
        // OfflineFirestoreRepository.saveNow's doc comment for the full story
        // of the login failure this fixes.
        personRepository.saveNow(finalPerson)
        val assignment = roleAssignment(personId)
        roleAssignmentRepository.saveNow(assignment)
        val actionRole = when (val type = assignment.resolvedRoleType()) {
            is RoleType.Admin -> type.role.name
            is RoleType.Publisher -> "PUBLISHER"
        }
        auditLogRepository.log(
            actorPersonId = enrollingPersonId,
            action = "ENROLL_$actionRole",
            targetType = "Person",
            targetId = personId,
            congregationId = assignment.congregationId,
        )

        return TempCredentials(
            username = username,
            temporaryPassword = tempPassword,
            shareableLink = CredentialGenerator.shareableSetupLink(username, tempPassword),
            personId = personId,
        )
    }

    /** True if no Person already uses [username] (case-insensitive) — the check the Circuit Overseer
     * form runs before it tries to create anything. [exceptPersonId] lets an edit keep its own name. */
    suspend fun isUsernameAvailable(username: String, exceptPersonId: String? = null): Boolean {
        val wanted = username.trim()
        if (wanted.isEmpty()) return false
        val remoteHit = findPersonByUsername(wanted)
        if (remoteHit != null && remoteHit.id != exceptPersonId) return false
        return personRepository.observeAll().first()
            .none { it.id != exceptPersonId && it.username.equals(wanted, ignoreCase = true) }
    }

    private suspend fun createSecondaryAuthAccount(personId: String, tempPassword: String) {
        withTimeout(SIGN_IN_TIMEOUT_MS) { auth.createAccount(authEmailFor(personId), tempPassword) }
    }

    private suspend fun uniqueUsername(base: String): String {
        if (findPersonByUsername(base) == null) return base
        var suffix = 1
        while (findPersonByUsername("$base$suffix") != null) suffix++
        return "$base$suffix"
    }

    /** Spec §4.5 step 2-3: mandatory username+password change on first login, then
     * re-login with the new credentials — this only updates Auth + the Person
     * record and signs the user out; the caller navigates back to Login. */
    suspend fun forcedPasswordChange(newUsername: String, newPassword: String): AuthResult {
        val user = auth.currentUser
            ?: return AuthResult.Error("Session expired — please log in again.")
        val personId = personIdFromAuthEmail(user.email)
            ?: return AuthResult.Error("Session expired — please log in again.")
        val existing = findPersonByUsername(newUsername)
        if (existing != null && existing.id != personId) {
            return AuthResult.Error("That username is already taken.")
        }
        val person = personRepository.get(personId)
            ?: return AuthResult.Error("Account record not found.")
        return try {
            auth.updatePassword(newPassword)
            val updated = person.copy(username = newUsername, isTemporaryCredential = false, temporaryPassword = null)
            personRepository.save(updated) // local cache + offline queue, for consistency with the rest of the app
            // The queued write above happens asynchronously in the background — if it
            // hasn't landed by the time we sign out below, the write loses its
            // authenticated session and gets permanently stuck retrying against
            // security rules that require auth (confirmed by hand: race reproduces
            // every time otherwise). So also write synchronously, here, before
            // signing out — Firestore's native .set(pojo) skips the @DocumentId
            // field automatically, unlike the offline queue's Gson-based path.
            remote.pushNow("people", personId, updated)
            auth.signOut()
            AuthResult.Success(updated, requiresPasswordChange = false)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't update your credentials.")
        }
    }

    // --- First-time Publisher setup (change credentials -> verify details -> optional login methods -> re-login) ---

    /** Step 1 of the Publisher wizard: the Publisher picks their own username and password. Unlike
     * [forcedPasswordChange] this keeps the session open for the next steps and does NOT mark the account as
     * finished: the temporary password stops working now (the Auth password changes and the stored copy is
     * erased), but [Person.isTemporaryCredential] stays true until the re-login proves the new credentials. */
    suspend fun changeCredentialsKeepingSession(newUsername: String, newPassword: String): AuthResult {
        val user = auth.currentUser ?: return AuthResult.Error("Session expired — please log in again.")
        val personId = personIdFromAuthEmail(user.email) ?: return AuthResult.Error("Session expired — please log in again.")
        val existing = findPersonByUsername(newUsername)
        if (existing != null && existing.id != personId) return AuthResult.Error("That username is already taken.")
        val person = personRepository.get(personId) ?: return AuthResult.Error("Account record not found.")
        return try {
            auth.updatePassword(newPassword)
            val updated = person.copy(username = newUsername, temporaryPassword = null)
            // Synchronous as well as queued: the new username must exist on the server before anyone signs in with it.
            remote.pushNow("people", personId, updated)
            personRepository.cacheFromServer(updated)
            AuthResult.Success(updated, requiresPasswordChange = true)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't update your credentials.")
        }
    }

    /** Step 3: the Publisher explicitly confirmed their (possibly corrected) details. Saves them and stamps
     * [Person.setupConfirmedAt]; the very next step is the mandatory sign-out and re-login. */
    suspend fun confirmFirstLoginProfile(person: Person): AuthResult {
        val personId = currentPersonId ?: return AuthResult.Error("Session expired — please log in again.")
        if (person.id != personId) return AuthResult.Error("Account mismatch — please log in again.")
        return try {
            val confirmed = person.copy(setupConfirmedAt = nowMillis())
            remote.pushNow("people", personId, confirmed)
            personRepository.cacheFromServer(confirmed)
            AuthResult.Success(confirmed, requiresPasswordChange = true)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't save your information. Check your connection and try again.")
        }
    }

    /** When this device last signed in to the server with a password (not a token refresh), or null if there is no
     * server session (offline). Compared with [Person.setupConfirmedAt] to tell the required re-login apart from the
     * wizard's own session. */
    fun lastSignInAtMillis(): Long? = auth.currentUser?.lastSignInAtMillis

    /** The Publisher signed in again with their new credentials: setup is finished. */
    suspend fun completeFirstLogin(): AuthResult {
        val personId = currentPersonId ?: return AuthResult.Error("Session expired — please log in again.")
        val person = personRepository.get(personId) ?: return AuthResult.Error("Account record not found.")
        return try {
            val done = person.copy(isTemporaryCredential = false, temporaryPassword = null, setupCompletedAt = nowMillis())
            remote.pushNow("people", personId, done)
            personRepository.cacheFromServer(done)
            auditLogRepository.log(actorPersonId = personId, action = "COMPLETE_FIRST_LOGIN_SETUP")
            AuthResult.Success(done, requiresPasswordChange = false)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't finish setup. Check your connection and try again.")
        }
    }

    /** Re-proves the signed-in user's identity with their *current* password —
     * required before either self-service credential change below, per spec §1
     * ("Require the current password before changing the username" / entering
     * current password to change it). Firebase's own reauthenticate() is what
     * actually verifies it against the securely-hashed credential; nothing here
     * ever sees or compares a stored password itself.
     *
     * Bug fix: this used to blanket-catch every exception here as "Current
     * password is incorrect" — including a dropped network connection or
     * Firebase's own too-many-attempts throttling, neither of which means the
     * password was wrong. That produced exactly the confusing "incorrect
     * password" report even when the user typed it correctly. Only an actual
     * [FirebaseAuthInvalidCredentialsException] means the credential itself was
     * rejected; every other failure now surfaces its real cause instead. */
    /** Confirms the signed-in user's password — used before enabling biometric login in Settings. */
    suspend fun verifyCurrentPassword(password: String): Result<Unit> = reauthenticate(password)

    private suspend fun reauthenticate(currentPassword: String): Result<Unit> {
        if (auth.currentUser?.email == null) return Result.failure(IllegalStateException("Session expired — please log in again."))
        return try {
            auth.reauthenticate(currentPassword)
            Result.success(Unit)
        } catch (e: AuthFailure.InvalidCredentials) {
            Result.failure(IllegalStateException("Current password is incorrect."))
        } catch (e: AuthFailure.Network) {
            Result.failure(IllegalStateException("No internet connection. Check your network and try again."))
        } catch (e: AuthFailure.TooManyRequests) {
            Result.failure(IllegalStateException("Too many attempts. Please wait a moment and try again."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Couldn't verify your current password. Please try again."))
        }
    }

    /** Super-Admin (or any signed-in user) changing their own username (spec §1).
     * Firebase Auth's own address is keyed by personId, not username (see
     * [authEmailFor]), so this never touches Auth itself — only [Person.username]
     * and, unlike a password change, doesn't require a fresh login afterward. */
    suspend fun changeUsername(newUsername: String, currentPassword: String): AuthResult {
        val personId = currentPersonId ?: return AuthResult.Error("Session expired — please log in again.")
        reauthenticate(currentPassword).onFailure { return AuthResult.Error(it.message ?: "Current password is incorrect.") }
        val trimmed = newUsername.trim()
        if (trimmed.isBlank()) return AuthResult.Error("Username cannot be blank.")
        val existing = findPersonByUsername(trimmed)
        if (existing != null && existing.id != personId) return AuthResult.Error("That username is already taken.")
        val person = personRepository.get(personId) ?: return AuthResult.Error("Account record not found.")
        return try {
            val previousUsername = person.username
            val updated = person.copy(username = trimmed)
            personRepository.save(updated)
            remote.pushNow("people", personId, updated)
            auditLogRepository.log(
                actorPersonId = personId,
                action = "CHANGE_OWN_USERNAME",
                targetType = "Person",
                targetId = personId,
                details = "username: \"$previousUsername\" -> \"$trimmed\"",
            )
            AuthResult.Success(updated, requiresPasswordChange = false)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't update your username.")
        }
    }

    /** Super-Admin (or any signed-in user) changing their own password (spec §1).
     * `FirebaseAuth.updatePassword` is Firebase's own hashed-credential update —
     * this app never stores or hashes a login password itself. Signs the user
     * out afterward so they must log back in with the new password, matching
     * spec §1's "require the Super-Admin to log in again". */
    suspend fun changePassword(currentPassword: String, newPassword: String): AuthResult {
        val personId = currentPersonId ?: return AuthResult.Error("Session expired — please log in again.")
        if (newPassword.length < 6) return AuthResult.Error("New password must be at least 6 characters.")
        reauthenticate(currentPassword).onFailure { return AuthResult.Error(it.message ?: "Current password is incorrect.") }
        val user = auth.currentUser ?: return AuthResult.Error("Session expired — please log in again.")
        return try {
            auth.updatePassword(newPassword)
            auditLogRepository.log(actorPersonId = personId, action = "CHANGE_OWN_PASSWORD", targetType = "Person", targetId = personId)
            auth.signOut()
            AuthResult.Success(personRepository.get(personId) ?: Person(id = personId), requiresPasswordChange = false)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't update your password.")
        }
    }

    /** Account Management spec §7 — an authorized admin changing *someone
     * else's* username. No [reauthenticate] (the acting admin's own signed-in
     * session already proves who they are; only a person changing their own
     * credentials needs to re-prove their password, same distinction
     * [changeUsername] above draws for self-service). The caller (the
     * ViewModel behind Account Management) is responsible for having already
     * checked [com.emfitsolutions.gopreach.domain.PermissionChecker.canManageCredentialsFor]
     * — this method itself never signs anyone out, matching spec §7's steps
     * (validate, check uniqueness, save, audit-log) with no forced re-login. */
    suspend fun adminChangeUsername(
        targetPersonId: String,
        newUsername: String,
        actingPersonId: String,
    ): AuthResult {
        val trimmed = newUsername.trim()
        if (trimmed.isBlank()) return AuthResult.Error("Username cannot be blank.")
        val target = personRepository.get(targetPersonId) ?: return AuthResult.Error("Account not found.")
        val existing = findPersonByUsername(trimmed)
        if (existing != null && existing.id != targetPersonId) return AuthResult.Error("That username is already taken.")
        return try {
            val previousUsername = target.username
            val updated = target.copy(username = trimmed)
            personRepository.save(updated)
            remote.pushNow("people", targetPersonId, updated)
            auditLogRepository.log(
                actorPersonId = actingPersonId,
                action = "ACCOUNT_MGMT_USERNAME_CHANGE",
                targetType = "Person",
                targetId = targetPersonId,
                congregationId = target.activeCongregationId,
                details = "username: \"$previousUsername\" -> \"$trimmed\"",
            )
            AuthResult.Success(updated, requiresPasswordChange = false)
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Couldn't update that account's username.")
        }
    }

    /**
     * Sets a new temporary password for someone who forgot theirs. The server checks that the caller may manage that person's credentials; the password
     * is kept on the person's record (as at enrollment) until they choose their own at the next sign-in, and is returned so the admin can hand it over.
     * A password the person chose themselves is never readable.
     */
    /** [keepReadable] false (a Super Admin's reset): the temporary password is shown once and never kept on the person's record. [reason] goes into the audit entry (never the password). */
    suspend fun adminResetPassword(targetPersonId: String, actingPersonId: String, keepReadable: Boolean = true, reason: String? = null, chosenPassword: String? = null): Result<String> {
        val target = personRepository.get(targetPersonId) ?: return Result.failure(IllegalStateException("Account not found."))
        // The admin may type the temporary password (at least 6 characters); left empty, a random one is made.
        val typed = chosenPassword?.takeIf { it.isNotBlank() }
        if (typed != null && typed.length !in 6..200) return Result.failure(IllegalArgumentException("The password must have 6 to 200 characters."))
        val password = typed ?: CredentialGenerator.temporaryPassword()
        return try {
            auth.adminResetPassword(targetPersonId, password)
            val updated = target.copy(isTemporaryCredential = true, temporaryPassword = if (keepReadable) password else null)
            personRepository.save(updated)
            remote.pushNow("people", targetPersonId, updated)
            auditLogRepository.log(
                actorPersonId = actingPersonId,
                action = "ACCOUNT_MGMT_PASSWORD_RESET",
                targetType = "Person",
                targetId = targetPersonId,
                congregationId = target.activeCongregationId,
                details = "temporary password set (the password itself is never recorded)" + (reason?.trim()?.takeIf { it.isNotEmpty() }?.let { " (reason: $it)" } ?: ""),
            )
            Result.success(password)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: AuthFailure) {
            Result.failure(IllegalStateException(e.message ?: "Could not reset the password."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Spec §4.5 step 4: lost credentials are recovered from whoever enrolled the
     * person, not a self-service email link (email is optional on [Person]). */
    suspend fun requestPasswordReset(username: String) {
        val person = runCatching { findPersonByUsername(username) }.getOrNull()
        val request = PasswordResetRequest(
            requestedUsername = username,
            personId = person?.id,
            targetPersonId = person?.createdByPersonId,
            requestedAt = nowMillis(),
        )
        val id = remote.newId("passwordResetRequests")
        remote.pushNow("passwordResetRequests", id, request.copy(id = id))
    }
}
