package com.emfitsolutions.gopreach.data.repository

import com.emfitsolutions.gopreach.platform.KeyValueStores
import com.emfitsolutions.gopreach.platform.nowMillis


/**
 * Secure on-device storage for the two opt-in sign-in conveniences, each kept
 * separate from the other and from the active session:
 *
 *  - **Remember Login** — the username/password pairs behind the "Remember me" checkbox, one per
 *    account (several can be remembered). The login screen never shows them on open; a password is
 *    only filled in once its own username has been typed ([rememberedPasswordFor]).
 *  - **Biometric login** — a pair saved only when the user explicitly enrolled biometric
 *    login for this device (after signing in with a password, or from Settings). A
 *    biometric prompt gates reading it; [isBiometricEnrolled] is what distinguishes
 *    "this device has biometrics" from "the user set up biometric login for GoPreach".
 *
 * Backed by [EncryptedSharedPreferences] (AES-256, key material in the Android Keystore),
 * never plain SharedPreferences. Nothing here is ever logged.
 */
class CredentialStore(private val stores: KeyValueStores) {

    private val prefs by lazy { stores.openSecure(PREFS_NAME) }

    // --- Remember Login ---------------------------------------------------------

    /**
     * "Remember me" keeps each account's username and password in the encrypted store; several accounts can be remembered on one device.
     * The login screen opens EMPTY and shows none of them: a password is only read back ([rememberedPasswordFor]) once its own username has
     * been typed, and it never signs in by itself.
     */
    fun save(username: String, password: String) {
        val name = username.trim()
        if (name.isEmpty()) return
        migrateSingleLogin()
        prefs.edit()
            .putStringSet(KEY_ACCOUNTS, rememberedUsernames() + name)
            .putString(passwordKey(name), password)
            .apply()
    }

    /** Forgets one remembered account; the others stay. */
    fun forget(username: String) {
        val name = username.trim()
        migrateSingleLogin()
        prefs.edit()
            .putStringSet(KEY_ACCOUNTS, rememberedUsernames() - name)
            .remove(passwordKey(name))
            .apply()
    }

    /** An older version kept the remembered password too: drop it. */
    fun dropRememberedPassword() {
        prefs.edit().remove(KEY_PASSWORD).apply()
    }

    /**
     * A session the server ended forgets every saved PASSWORD on this device (every remembered one and the biometric one).
     */
    fun forgetPasswords() {
        val editor = prefs.edit().remove(KEY_USERNAME).remove(KEY_PASSWORD).remove(KEY_BIO_USERNAME).remove(KEY_BIO_PASSWORD)
        for (name in rememberedUsernames()) editor.remove(passwordKey(name))
        editor.remove(KEY_ACCOUNTS).apply()
    }

    /** Forgets every remembered login — a biometric enrollment is untouched. */
    fun clearRemembered() {
        val editor = prefs.edit().remove(KEY_USERNAME).remove(KEY_PASSWORD)
        for (name in rememberedUsernames()) editor.remove(passwordKey(name))
        editor.remove(KEY_ACCOUNTS).apply()
    }

    /** The remembered usernames (not secrets) — what the login screen matches typing against. */
    fun rememberedUsernames(): Set<String> {
        migrateSingleLogin()
        return prefs.getStringSet(KEY_ACCOUNTS, null).orEmpty()
    }

    /** The most recently stored single account (kept for callers that only need one). */
    fun rememberedUsername(): String? = rememberedUsernames().firstOrNull()

    /** The remembered password for [username], or null if that account isn't remembered. */
    fun rememberedPasswordFor(username: String): String? {
        val name = username.trim() // the username must match exactly, capital letters included
        if (name.isEmpty() || name !in rememberedUsernames()) return null
        return prefs.getString(passwordKey(name), null)
    }

    /** Versions up to 1.169.79 remembered one account under fixed keys: it becomes the first entry of the list. */
    private fun migrateSingleLogin() {
        val name = prefs.getString(KEY_USERNAME, null) ?: return
        val password = prefs.getString(KEY_PASSWORD, null)
        val editor = prefs.edit().remove(KEY_USERNAME).remove(KEY_PASSWORD)
        if (password != null && name.isNotBlank()) {
            editor.putStringSet(KEY_ACCOUNTS, prefs.getStringSet(KEY_ACCOUNTS, null).orEmpty() + name)
                .putString(passwordKey(name), password)
        }
        editor.apply()
    }

    private fun passwordKey(username: String) = KEY_ACCOUNT_PASSWORD_PREFIX + username

    // --- Biometric login --------------------------------------------------------

    fun saveBiometric(username: String, password: String) {
        prefs.edit().putString(KEY_BIO_USERNAME, username).putString(KEY_BIO_PASSWORD, password).apply()
    }

    fun clearBiometric() {
        prefs.edit().remove(KEY_BIO_USERNAME).remove(KEY_BIO_PASSWORD).apply()
    }

    /** Set when the user taps "Not now" on the post-login offer, so it isn't repeated every sign-in. */
    fun biometricOfferDeclined(): Boolean = prefs.getBoolean(KEY_BIO_DECLINED, false)

    fun setBiometricOfferDeclined(declined: Boolean) {
        prefs.edit().putBoolean(KEY_BIO_DECLINED, declined).apply()
    }

    fun isBiometricEnrolled(): Boolean =
        prefs.getString(KEY_BIO_USERNAME, null) != null && prefs.getString(KEY_BIO_PASSWORD, null) != null

    fun biometricUsername(): String? = prefs.getString(KEY_BIO_USERNAME, null)

    /** Only call after the biometric prompt has succeeded. */
    fun readBiometric(): Pair<String, String>? {
        val username = prefs.getString(KEY_BIO_USERNAME, null)
        val password = prefs.getString(KEY_BIO_PASSWORD, null)
        return if (username != null && password != null) username to password else null
    }

    companion object {
        private const val PREFS_NAME = "gopreach_credentials"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_ACCOUNTS = "rememberedAccounts"
        private const val KEY_ACCOUNT_PASSWORD_PREFIX = "rememberedPassword."
        private const val KEY_BIO_USERNAME = "biometricUsername"
        private const val KEY_BIO_PASSWORD = "biometricPassword"
        private const val KEY_BIO_DECLINED = "biometricOfferDeclined"
    }
}
