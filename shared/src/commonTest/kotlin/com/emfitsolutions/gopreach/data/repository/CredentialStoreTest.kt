package com.emfitsolutions.gopreach.data.repository

import com.emfitsolutions.gopreach.platform.KeyValueEditor
import com.emfitsolutions.gopreach.platform.KeyValueStore
import com.emfitsolutions.gopreach.platform.KeyValueStores
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Remember me" — several accounts, each password only for its own username, and nothing lost or left stale. */
class CredentialStoreTest {

    private class Memory : KeyValueStore {
        val values = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, default: Set<String>?) = values[key] as? Set<String> ?: default
        override fun edit(): KeyValueEditor = object : KeyValueEditor {
            override fun putString(key: String, value: String?) = apply { values[key] = value }
            override fun putInt(key: String, value: Int) = apply { values[key] = value }
            override fun putLong(key: String, value: Long) = apply { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { values[key] = value }
            override fun putStringSet(key: String, value: Set<String>?) = apply { values[key] = value }
            override fun remove(key: String) = apply { values.remove(key) }
            override fun apply() = Unit
        }
    }

    private class Stores(val secure: Memory = Memory()) : KeyValueStores {
        override fun open(name: String): KeyValueStore = Memory()
        override fun openSecure(name: String): KeyValueStore = secure
    }

    @Test fun severalAccountsEachFilledInOnlyForItsOwnUsername() {
        val store = CredentialStore(Stores())
        store.save("juan.dc", "JuanPass1")
        store.save("ana", "AnaPass22")
        assertEquals(setOf("juan.dc", "ana"), store.rememberedUsernames())
        assertEquals("JuanPass1", store.rememberedPasswordFor(" juan.dc "))
        assertEquals("AnaPass22", store.rememberedPasswordFor("ana"))
        assertNull(store.rememberedPasswordFor("Ana"), "capital letters must match exactly")
        assertNull(store.rememberedPasswordFor("pedro"))
        assertNull(store.rememberedPasswordFor(""))

        store.save("ana", "NewAnaPass") // signing in again with Remember me replaces that account's password only
        assertEquals("NewAnaPass", store.rememberedPasswordFor("ana"))
        assertEquals("JuanPass1", store.rememberedPasswordFor("juan.dc"))
    }

    @Test fun forgettingOneAccountKeepsTheOthers() {
        val store = CredentialStore(Stores())
        store.save("juan.dc", "JuanPass1")
        store.save("ana", "AnaPass22")
        store.forget("ana")
        assertNull(store.rememberedPasswordFor("ana"))
        assertEquals(setOf("juan.dc"), store.rememberedUsernames())
        assertEquals("JuanPass1", store.rememberedPasswordFor("juan.dc"))
    }

    @Test fun aSessionEndedByTheServerForgetsEveryPasswordButTheBiometricChoiceStays() {
        val secure = Memory()
        val store = CredentialStore(Stores(secure))
        store.save("juan.dc", "JuanPass1")
        store.save("ana", "AnaPass22")
        store.saveBiometric("juan.dc", "JuanPass1")
        store.setBiometricOfferDeclined(true)
        store.forgetPasswords()
        assertTrue(store.rememberedUsernames().isEmpty())
        assertNull(store.rememberedPasswordFor("ana"))
        assertFalse(store.isBiometricEnrolled())
        assertTrue(store.biometricOfferDeclined())
        assertTrue(secure.values.values.none { it == "JuanPass1" || it == "AnaPass22" }, "no password is left behind")
    }

    @Test fun clearRememberedLeavesBiometricLogin() {
        val store = CredentialStore(Stores())
        store.save("juan.dc", "JuanPass1")
        store.saveBiometric("juan.dc", "JuanPass1")
        store.clearRemembered()
        assertTrue(store.rememberedUsernames().isEmpty())
        assertTrue(store.isBiometricEnrolled())
    }

    @Test fun theOneAccountAnOlderVersionRememberedIsKept() {
        val secure = Memory()
        secure.values["username"] = "juan.dc"
        secure.values["password"] = "JuanPass1"
        val store = CredentialStore(Stores(secure))
        assertEquals(setOf("juan.dc"), store.rememberedUsernames())
        assertEquals("JuanPass1", store.rememberedPasswordFor("juan.dc"))
        assertFalse("username" in secure.values || "password" in secure.values, "moved to the per-account keys")
        store.save("ana", "AnaPass22")
        assertEquals(setOf("juan.dc", "ana"), store.rememberedUsernames())
    }

    @Test fun anOlderUsernameWithoutAPasswordIsNotRemembered() {
        val secure = Memory()
        secure.values["username"] = "juan.dc"
        val store = CredentialStore(Stores(secure))
        assertTrue(store.rememberedUsernames().isEmpty())
        assertNull(store.rememberedPasswordFor("juan.dc"))
    }
}
