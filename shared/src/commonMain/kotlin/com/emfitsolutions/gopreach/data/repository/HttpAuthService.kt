package com.emfitsolutions.gopreach.data.repository

import com.emfitsolutions.gopreach.data.json.DocJson
import com.emfitsolutions.gopreach.platform.KeyValueStores
import com.emfitsolutions.gopreach.platform.edit
import com.emfitsolutions.gopreach.platform.nowMillis
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonPrimitive

private const val PREFS = "gopreach_auth_session"
private const val K_ACCESS = "access"
private const val K_REFRESH = "refresh"
private const val K_EXPIRES = "expiresAt"
private const val K_PERSON = "personId"
private const val K_LAST_SIGN_IN = "lastSignInAt"
private const val K_ENDED = "sessionEndedElsewhere"
private const val K_DEVICE_ID = "deviceId"
private const val K_TRUSTED = "trustedToken"
private const val K_SETUP = "setupTicket"
private const val EARLY_REFRESH_MS = 60_000L

/**
 * GoPreach's own sign-in against the Hostinger API (no Firebase). The phone keeps a short-lived access token and a long-lived,
 * single-use refresh token in encrypted storage, so the person stays signed in across app restarts exactly as Firebase Auth did.
 * The same class serves Android and iOS (Ktor + the shared secure key-value store).
 */
class HttpAuthService(
    private val client: HttpClient,
    private val baseUrl: String,
    stores: KeyValueStores,
    private val scope: CoroutineScope,
    /** What this phone calls itself to the server (shown on the other device); only what the system reports. */
    private val deviceLabel: String? = null,
    /** Full description of this device (model, system, app version) for the device list; [deviceLabel] alone is what older servers read. */
    private val deviceInfo: DeviceInfo? = null,
    /**
     * Called whenever this device is signed out. [endedByServer] is true when the server ended the session (another device, a deleted trusted device, a password change):
     * the app then forgets every saved password. When the person signs out (or the idle timeout does), the fingerprint and PIN sign-ins are kept so the next login works.
     */
    private val onSignedOut: (endedByServer: Boolean) -> Unit = {},
) : AuthService {
    private val prefs by lazy { stores.openSecure(PREFS) }
    private val lock = Mutex()
    private val state = MutableStateFlow<AuthUser?>(null)
    private var started = false

    private fun ensureLoaded() {
        if (started) return
        started = true
        val person = runCatching { prefs.getString(K_PERSON, null) }.getOrNull()
        val refresh = runCatching { prefs.getString(K_REFRESH, null) }.getOrNull()
        if (person != null && refresh != null) state.value = userFor(person, prefs.getLong(K_LAST_SIGN_IN, 0L).takeIf { it > 0L })
    }

    /** A random id of this installation, kept in the encrypted store. It tells devices apart; it is never trusted by itself (trust is a separate, server-issued credential). */
    private fun deviceId(): String = runCatching { prefs.getString(K_DEVICE_ID, null) }.getOrNull()
        ?: kotlin.random.Random.nextBytes(18).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }.also { id -> runCatching { prefs.edit { putString(K_DEVICE_ID, id) } } }

    private fun deviceJson(): kotlinx.serialization.json.JsonElement {
        val d = deviceInfo ?: return JsonPrimitive(deviceLabel ?: "GoPreach app")
        return buildJsonObject {
            put("id", JsonPrimitive(deviceId())); put("name", JsonPrimitive(deviceLabel ?: d.name)); put("type", JsonPrimitive(d.type))
            d.model?.let { put("model", JsonPrimitive(it)) }; d.os?.let { put("os", JsonPrimitive(it)) }
            d.osVersion?.let { put("osVersion", JsonPrimitive(it)) }; d.appVersion?.let { put("appVersion", JsonPrimitive(it)) }
        }
    }

    private fun userFor(personId: String, lastSignIn: Long?) = AuthUser(personId, authEmailFor(personId), lastSignIn)

    override val currentUser: AuthUser? get() { ensureLoaded(); return state.value }

    override fun authState(): Flow<AuthUser?> { ensureLoaded(); return state.asStateFlow() }

    private fun save(reply: JsonObject, signedInNow: Boolean) {
        val personId = reply.string("personId") ?: throw AuthFailure.Other("The server sent no account.")
        val lastSignIn = if (signedInNow) nowMillis() else prefs.getLong(K_LAST_SIGN_IN, 0L)
        prefs.edit {
            putString(K_ACCESS, reply.string("accessToken"))
            putString(K_REFRESH, reply.string("refreshToken"))
            putLong(K_EXPIRES, reply["expiresAt"]?.jsonPrimitive?.long ?: 0L)
            putString(K_PERSON, personId)
            putLong(K_LAST_SIGN_IN, lastSignIn)
        }
        state.value = userFor(personId, lastSignIn.takeIf { it > 0L })
    }

    private fun clear(endedByServer: Boolean) {
        prefs.edit { remove(K_ACCESS); remove(K_REFRESH); remove(K_EXPIRES); remove(K_PERSON); remove(K_LAST_SIGN_IN) }
        // Before the signed-out state is announced: the app forgets its saved passwords and the "signed in" marker, so it really returns to the login screen
        // (a session the server ended must not leave the phone half signed in).
        runCatching { onSignedOut(endedByServer) }
        state.value = null
    }

    override suspend fun signIn(email: String, password: String, endOtherSession: Boolean, approval: LoginRequestTicket?) {
        ensureLoaded()
        val reply = post("/v1/auth/login", buildJsonObject {
            put("email", JsonPrimitive(email)); put("password", JsonPrimitive(password))
            // Only an older server (one that cannot ask the other device) reads this; the current server ignores it for a password sign-in.
            if (endOtherSession) put("endOtherSession", JsonPrimitive(true))
            approval?.let { put("approval", buildJsonObject { put("requestId", JsonPrimitive(it.requestId)); put("pollToken", JsonPrimitive(it.pollToken)) }) }
            put("device", deviceJson())
            runCatching { prefs.getString(K_TRUSTED, null) }.getOrNull()?.let { put("trustedToken", JsonPrimitive(it)) }
        }, token = null)
        if ((reply["twoFactorRequired"] as? JsonPrimitive)?.content == "true") throw AuthFailure.TwoFactorRequired(challengeOf(reply))
        lock.withLock { prefs.edit { remove(K_ENDED) }; save(reply, signedInNow = true) }
    }

    private fun challengeOf(reply: JsonObject): TwoFactorChallenge {
        val methods = reply["methods"] as? JsonObject
        return TwoFactorChallenge(
            challengeId = reply.string("challengeId").orEmpty(), challengeToken = reply.string("challengeToken").orEmpty(),
            expiresAtMillis = (reply["expiresAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
            totp = (methods?.get("totp") as? JsonPrimitive)?.content == "true", recovery = (methods?.get("recovery") as? JsonPrimitive)?.content != "false",
            emailMasked = (methods?.get("email") as? JsonObject)?.string("masked"),
        )
    }

    override suspend fun verifyTwoFactor(challenge: TwoFactorChallenge, kind: SecondFactor, code: String, trustDevice: Boolean) {
        ensureLoaded()
        val reply = post("/v1/auth/2fa/verify", buildJsonObject {
            put("challengeId", JsonPrimitive(challenge.challengeId)); put("challengeToken", JsonPrimitive(challenge.challengeToken))
            put(when (kind) { SecondFactor.AUTHENTICATOR_APP -> "code"; SecondFactor.RECOVERY_CODE -> "recoveryCode"; SecondFactor.EMAIL_CODE -> "emailCode" }, JsonPrimitive(code.trim()))
            if (trustDevice) put("trustDevice", JsonPrimitive(true))
        }, token = null)
        lock.withLock {
            prefs.edit { remove(K_ENDED) }
            save(reply, signedInNow = true)
            reply.string("trustedToken")?.let { t -> prefs.edit { putString(K_TRUSTED, t) } }
        }
    }

    override fun saveTrustedDeviceToken(token: String) { ensureLoaded(); runCatching { prefs.edit { putString(K_TRUSTED, token) } } }
    override fun clearTrustedDeviceToken() { ensureLoaded(); runCatching { prefs.edit { remove(K_TRUSTED) } } }

    override suspend fun sendTwoFactorEmailCode(challenge: TwoFactorChallenge): String =
        post("/v1/auth/2fa/email-code", buildJsonObject { put("challengeId", JsonPrimitive(challenge.challengeId)); put("challengeToken", JsonPrimitive(challenge.challengeToken)) }, token = null)
            .string("masked") ?: challenge.emailMasked.orEmpty()

    private fun ticketBody(t: LoginRequestTicket) = buildJsonObject { put("requestId", JsonPrimitive(t.requestId)); put("pollToken", JsonPrimitive(t.pollToken)) }

    private fun statusOf(reply: JsonObject) = when (reply.string("status")) {
        "pending" -> LoginRequestStatus.PENDING
        "approved" -> LoginRequestStatus.APPROVED
        "denied" -> LoginRequestStatus.DENIED
        else -> LoginRequestStatus.EXPIRED
    }

    override suspend fun loginRequestStatus(ticket: LoginRequestTicket): LoginRequestStatus =
        statusOf(post("/v1/auth/login-requests/status", ticketBody(ticket), token = null))

    override suspend fun sendLoginEmailCode(ticket: LoginRequestTicket): String =
        post("/v1/auth/login-requests/email-code", ticketBody(ticket), token = null).string("masked") ?: ticket.emailMasked.orEmpty()

    override suspend fun verifyLoginEmailCode(ticket: LoginRequestTicket, code: String): LoginRequestStatus =
        statusOf(post("/v1/auth/login-requests/email-verify", buildJsonObject {
            put("requestId", JsonPrimitive(ticket.requestId)); put("pollToken", JsonPrimitive(ticket.pollToken)); put("code", JsonPrimitive(code))
        }, token = null))

    override suspend fun pendingLoginRequests(): List<PendingLoginRequest> {
        val token = idToken(false) ?: return emptyList()
        val reply = try {
            get("/v1/auth/login-requests", token)
        } catch (e: AuthFailure.SessionEnded) {
            // Another device took the account over (the owner approved it): renewing makes the server say so and signs this phone out with the usual explanation.
            idToken(true)
            return emptyList()
        }
        return (reply["requests"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            PendingLoginRequest(
                id = o.string("id") ?: return@mapNotNull null,
                device = o.string("device"), ip = o.string("ip"),
                createdAtMillis = (o["createdAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
                expiresAtMillis = (o["expiresAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
            )
        }
    }

    override suspend fun decideLoginRequest(id: String, approve: Boolean): Boolean {
        val token = idToken(false) ?: return false
        return runCatching { post("/v1/auth/login-requests/$id/" + if (approve) "approve" else "deny", JsonObject(emptyMap()), token); true }.getOrDefault(false)
    }

    // ---- link and sign-up requests an officer approves ----

    override suspend fun pendingLinkRequests(): List<PendingLinkRequest> {
        val token = idToken(false) ?: return emptyList()
        val reply = try {
            get("/v1/companion/link-requests", token)
        } catch (e: AuthFailure.SessionEnded) {
            idToken(true)
            return emptyList()
        }
        return parseLinkRequests(reply)
    }

    override suspend fun decideLinkRequest(id: String, approve: Boolean): Boolean {
        val token = idToken(false) ?: return false
        return runCatching { post("/v1/companion/link-requests/$id/" + if (approve) "approve" else "deny", JsonObject(emptyMap()), token); true }.getOrDefault(false)
    }

    // ---- "Set up my account" ----

    override suspend fun setupFind(firstName: String, middleName: String, lastName: String, suffix: String): List<SetupCandidate> {
        val reply = setupPost("/v1/public/companion/match", buildJsonObject {
            put("firstName", JsonPrimitive(firstName)); put("middleName", JsonPrimitive(middleName)); put("lastName", JsonPrimitive(lastName)); put("suffix", JsonPrimitive(suffix))
        })
        return (reply["candidates"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            SetupCandidate(o.string("ref") ?: return@mapNotNull null, o.string("name").orEmpty(), o.string("congregation"))
        }
    }

    override suspend fun setupRequest(candidate: SetupCandidate): SetupTicket {
        val reply = setupPost("/v1/public/companion/link-request", buildJsonObject {
            put("ref", JsonPrimitive(candidate.ref)); put("device", deviceJson()); put("purpose", JsonPrimitive("signup"))
        })
        val ticket = SetupTicket(
            requestId = reply.string("requestId") ?: throw SetupFailure.Other("The server did not accept the request."),
            pollToken = reply.string("pollToken").orEmpty(),
            expiresAtMillis = (reply["expiresAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
            name = candidate.name, congregation = candidate.congregation,
        )
        runCatching { prefs.edit { putString(K_SETUP, DocJson.encodeToString(JsonObject.serializer(), ticketJson(ticket))) } }
        return ticket
    }

    override suspend fun setupStatus(ticket: SetupTicket): SetupStatus {
        val reply = try {
            setupPost("/v1/public/companion/link-status", setupTicketBody(ticket))
        } catch (e: SetupFailure.Other) {
            return SetupStatus.EXPIRED // 404: unknown or used up
        }
        return when (reply.string("status")) {
            "pending" -> SetupStatus.PENDING
            "approved" -> SetupStatus.APPROVED
            "denied" -> SetupStatus.DENIED
            else -> SetupStatus.EXPIRED
        }
    }

    override suspend fun setupCancel(ticket: SetupTicket) {
        runCatching { setupPost("/v1/public/companion/link-cancel", setupTicketBody(ticket)) }
        forgetSetupTicket()
    }

    override suspend fun setupCreate(ticket: SetupTicket, username: String, password: String) {
        setupPost("/v1/public/companion/signup", buildJsonObject {
            put("requestId", JsonPrimitive(ticket.requestId)); put("pollToken", JsonPrimitive(ticket.pollToken))
            put("username", JsonPrimitive(username)); put("password", JsonPrimitive(password))
        })
        forgetSetupTicket()
    }

    override fun savedSetupTicket(): SetupTicket? = runCatching {
        val o = DocJson.parseToJsonElement(prefs.getString(K_SETUP, null) ?: return null) as? JsonObject ?: return null
        SetupTicket(
            o.string("requestId") ?: return null, o.string("pollToken") ?: return null,
            (o["expiresAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L, o.string("name").orEmpty(), o.string("congregation"),
        )
    }.getOrNull()

    override fun forgetSetupTicket() { runCatching { prefs.edit { remove(K_SETUP) } } }

    private fun ticketJson(t: SetupTicket) = buildJsonObject {
        put("requestId", JsonPrimitive(t.requestId)); put("pollToken", JsonPrimitive(t.pollToken)); put("expiresAt", JsonPrimitive(t.expiresAtMillis))
        put("name", JsonPrimitive(t.name)); t.congregation?.let { put("congregation", JsonPrimitive(it)) }
    }

    private fun setupTicketBody(t: SetupTicket) = buildJsonObject { put("requestId", JsonPrimitive(t.requestId)); put("pollToken", JsonPrimitive(t.pollToken)) }

    /** One public POST of the sign-up flow; every refusal becomes the [SetupFailure] the screen explains. */
    private suspend fun setupPost(path: String, body: JsonObject): JsonObject {
        val response: HttpResponse = try {
            client.post("$baseUrl$path") { contentType(ContentType.Application.Json); setBody(DocJson.encodeToString(JsonObject.serializer(), body)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SetupFailure.Network()
        }
        val json = runCatching { DocJson.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull()
        val code = response.status.value
        if (code in 200..299) return json ?: JsonObject(emptyMap())
        val error = json?.string("error")
        throw when {
            error == "account-exists" -> SetupFailure.AccountExists()
            error == "username-taken" -> SetupFailure.UsernameTaken()
            error == "bad-username" || error == "weak-password" -> SetupFailure.Invalid(json?.string("message") ?: "Check the username and password.")
            error == "not-approved" -> SetupFailure.NotApproved()
            error == "expired-ref" -> SetupFailure.Other("That search is too old. Search for your name again.")
            code == 429 || error == "too-many-requests" -> SetupFailure.TooMany()
            else -> SetupFailure.Other("The server answered $code. Try again later.")
        }
    }

    override fun takeSessionEndedNotice(): Boolean {
        ensureLoaded()
        val ended = runCatching { prefs.getString(K_ENDED, null) != null }.getOrDefault(false)
        if (ended) prefs.edit { remove(K_ENDED) }
        return ended
    }

    override fun signOut() {
        ensureLoaded()
        val refresh = prefs.getString(K_REFRESH, null)
        clear(endedByServer = false)
        if (refresh != null) scope.launch { runCatching { post("/v1/auth/logout", buildJsonObject { put("refreshToken", JsonPrimitive(refresh)) }, token = null) } }
    }

    override suspend fun idToken(force: Boolean): String? = lock.withLock {
        ensureLoaded()
        val access = prefs.getString(K_ACCESS, null)
        val refresh = prefs.getString(K_REFRESH, null) ?: return@withLock null
        if (!force && access != null && prefs.getLong(K_EXPIRES, 0L) - EARLY_REFRESH_MS > nowMillis()) return@withLock access
        try {
            val reply = post("/v1/auth/refresh", buildJsonObject { put("refreshToken", JsonPrimitive(refresh)) }, token = null)
            save(reply, signedInNow = false)
            reply.string("accessToken")
        } catch (e: AuthFailure.SessionEnded) {
            clear(endedByServer = true) // signed out by the server (another device, a deleted trusted device, a password change)
            prefs.edit { putString(K_ENDED, "1") } // the sign-in screen explains why
            null
        } catch (e: AuthFailure.InvalidCredentials) {
            clear(endedByServer = true) // the server no longer knows this session (signed out elsewhere, password changed, account removed)
            null
        }
    }

    override suspend fun reauthenticate(password: String) {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val reply = post("/v1/auth/reauth", buildJsonObject { put("password", JsonPrimitive(password)) }, token)
        lock.withLock { save(reply, signedInNow = false) }
    }

    override suspend fun updatePassword(newPassword: String) {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val reply = post("/v1/auth/password", buildJsonObject { put("newPassword", JsonPrimitive(newPassword)) }, token)
        lock.withLock { save(reply, signedInNow = false) }
    }

    override suspend fun createAccount(email: String, password: String) {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val personId = personIdFromAuthEmail(email) ?: throw AuthFailure.Other("Bad account address.")
        post("/v1/auth/accounts", buildJsonObject { put("personId", JsonPrimitive(personId)); put("password", JsonPrimitive(password)) }, token)
    }

    override suspend fun adminResetPassword(personId: String, newPassword: String) {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        post("/v1/auth/accounts/$personId/password", buildJsonObject { put("password", JsonPrimitive(newPassword)) }, token)
    }

    override suspend fun passkeyLoginOptions(): PasskeyChallenge {
        val reply = post("/v1/auth/passkey/login/options", JsonObject(emptyMap()), token = null)
        val options = reply["options"] ?: throw AuthFailure.Other("The server sent no passkey challenge.")
        return PasskeyChallenge(reply.string("sessionId"), options.toString())
    }

    override suspend fun passkeyLogin(sessionId: String, responseJson: String, endOtherSession: Boolean): String? {
        ensureLoaded()
        val response = DocJson.parseToJsonElement(responseJson)
        val reply = post("/v1/auth/passkey/login/verify", buildJsonObject {
            put("sessionId", JsonPrimitive(sessionId)); put("response", response); put("endOtherSession", JsonPrimitive(endOtherSession))
            put("device", deviceJson())
        }, token = null)
        lock.withLock { save(reply, signedInNow = true) }
        return reply.string("username")
    }

    override suspend fun passkeyRegisterOptions(): String {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val reply = post("/v1/auth/passkey/register/options", JsonObject(emptyMap()), token)
        return (reply["options"] ?: throw AuthFailure.Other("The server sent no passkey options.")).toString()
    }

    override suspend fun passkeyRegister(responseJson: String, name: String) {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val response = DocJson.parseToJsonElement(responseJson)
        post("/v1/auth/passkey/register/verify", buildJsonObject { put("response", response); put("name", JsonPrimitive(name)) }, token)
    }

    override suspend fun passkeyList(): List<PasskeyInfo> {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val reply = post("/v1/auth/passkey/list", JsonObject(emptyMap()), token)
        return (reply["passkeys"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            PasskeyInfo(
                id = o.string("id") ?: return@mapNotNull null,
                name = o.string("name") ?: "Passkey",
                createdAt = (o["createdAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
                lastUsedAt = (o["lastUsedAt"] as? JsonPrimitive)?.content?.toLongOrNull(),
            )
        }
    }

    override suspend fun passkeyDelete(id: String): Boolean {
        val token = idToken(false) ?: throw AuthFailure.InvalidUser()
        val reply = post("/v1/auth/passkey/delete", buildJsonObject { put("id", JsonPrimitive(id)) }, token)
        return (reply["ok"] as? JsonPrimitive)?.content == "true"
    }

    private suspend fun get(path: String, token: String): JsonObject {
        val response: HttpResponse = try {
            client.get("$baseUrl$path") { header(HttpHeaders.Authorization, "Bearer $token") }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { throw AuthFailure.Network(e) }
        val json = runCatching { DocJson.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull()
        if (response.status.value in 200..299) return json ?: JsonObject(emptyMap())
        throw if (response.status.value == 401) AuthFailure.SessionEnded() else AuthFailure.Other("Request failed (${response.status.value}).")
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** One POST; maps every failure to an [AuthFailure]. Returns the reply's JSON object. */
    private suspend fun post(path: String, body: JsonObject, token: String?): JsonObject {
        val response: HttpResponse = try {
            client.post("$baseUrl$path") {
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(DocJson.encodeToString(JsonObject.serializer(), body))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AuthFailure.Network(e)
        }
        val text = response.bodyAsText()
        val json = runCatching { DocJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
        val code = response.status.value
        if (code in 200..299) return json ?: JsonObject(emptyMap())
        val error = json?.string("error")
        throw when {
            code == 401 && error == "session-ended" -> AuthFailure.SessionEnded()
            code == 401 && error == "invalid-challenge" -> AuthFailure.ChallengeExpired()
            code == 401 && error == "invalid-code" -> AuthFailure.InvalidCode((json?.get("triesLeft") as? JsonPrimitive)?.content?.toIntOrNull())
            code == 401 -> AuthFailure.InvalidCredentials()
            code == 409 && error == "session-active" -> AuthFailure.SessionActive(ActiveSessionInfo(
                json?.string("device"), (json?.get("lastActiveAt") as? JsonPrimitive)?.content?.toLongOrNull(),
                request = json?.string("requestId")?.let { id ->
                    LoginRequestTicket(
                        id, json.string("pollToken").orEmpty(), (json["expiresAt"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
                        ((json["methods"] as? JsonObject)?.get("email") as? JsonObject)?.string("masked"),
                    )
                },
            ))
            code == 429 && error == "too-many-tries" -> AuthFailure.ChallengeExpired()
            code == 429 -> AuthFailure.TooManyRequests()
            code == 404 && error == "invalid-user" -> AuthFailure.InvalidUser()
            code == 403 && error == "requires-recent-login" -> AuthFailure.Other("For security, please sign in again before changing your password.")
            code == 400 && error == "weak-password" -> AuthFailure.Other("The password is too weak. Use at least 6 characters.")
            code == 409 -> AuthFailure.Other("An account for this person already exists.")
            code == 403 && error == "Not allowed" -> AuthFailure.Other("You are not allowed to manage this account.")
            code == 404 && error == "invalid-user" -> AuthFailure.Other("This person has no sign-in account yet.")
            code == 404 -> AuthFailure.Other("The server does not support this yet. It needs the latest server update.")
            code == 503 && error == "passkeys-not-configured" -> AuthFailure.Other("Passkeys aren't set up on the server yet.")
            code == 400 && (error == "not-verified" || error == "challenge-expired") -> AuthFailure.Other("That passkey could not be verified. Please try again.")
            code == 503 -> AuthFailure.Other("Sign-in is not available right now. Please try again later.")
            else -> AuthFailure.Other("Sign-in failed (${code}).")
        }
    }
}

/** GET /v1/companion/link-requests: the requests this person may approve. */
internal fun parseLinkRequests(reply: JsonObject): List<PendingLinkRequest> =
    (reply["requests"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { element ->
        val o = element as? JsonObject ?: return@mapNotNull null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun l(k: String) = (o[k] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
        PendingLinkRequest(
            id = s("id") ?: return@mapNotNull null, personId = s("personId").orEmpty(), name = s("name").orEmpty(), congregation = s("congregation"),
            purpose = if (s("purpose") == "signup") LinkRequestPurpose.SIGNUP else LinkRequestPurpose.COMPANION,
            device = s("device"), requestedAtMillis = l("requestedAt"), expiresAtMillis = l("expiresAt"), self = (o["self"] as? JsonPrimitive)?.content == "true",
        )
    }
