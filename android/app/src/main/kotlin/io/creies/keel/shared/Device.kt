package io.creies.keel.shared

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.creies.keel.api.Credentials
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeChoice(val label: String) { System("Automático"), Light("Claro"), Dark("Oscuro") }

/** Preferences of this phone, where Keel is and the key to get in. */
class Device(context: Context) : Credentials {
    private val file: SharedPreferences = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    override val address: String? get() = file.getString("address", null)

    /** Opened once: the secure chip takes a moment. */
    @Volatile
    private var opened: String? = null
    override val token: String?
        get() = opened ?: synchronized(this) {
            opened ?: file.getString("token", null)?.let { runCatching { Seal.open(it) }.getOrNull() }?.also { opened = it }
        }

    private val loggedIn = MutableStateFlow(file.contains("token"))
    val isLoggedIn: StateFlow<Boolean> = loggedIn

    fun logIn(address: String, token: String) {
        val sealed = Seal.close(token)
        opened = token
        file.edit(commit = true) {
            putString("address", address)
            putString("token", sealed)
        }
        loggedIn.value = true
    }

    /** The address stays, to get in again with the password only. */
    fun logOut() {
        opened = null
        file.edit(commit = true) { remove("token") }
        loggedIn.value = false
    }

    private val hiddenAmounts = MutableStateFlow(file.getBoolean("hidden", false))
    val hidden: StateFlow<Boolean> = hiddenAmounts
    fun hide(value: Boolean) {
        hiddenAmounts.value = value
        file.edit { putBoolean("hidden", value) }
    }

    private val chosenTheme = MutableStateFlow(ThemeChoice.entries.firstOrNull { it.name == file.getString("theme", null) } ?: ThemeChoice.System)
    val theme: StateFlow<ThemeChoice> = chosenTheme
    fun setTheme(value: ThemeChoice) {
        chosenTheme.value = value
        file.edit { putString("theme", value.name) }
    }

    private val locked = MutableStateFlow(file.getBoolean("lock", true))
    val asksToOpen: StateFlow<Boolean> = locked
    fun setAsksToOpen(value: Boolean) {
        locked.value = value
        file.edit { putBoolean("lock", value) }
    }

    /** How long the last expense took, in milliseconds. Zero if none has been recorded. */
    private val recording = MutableStateFlow(file.getLong("recorded_in", 0))
    val recordedIn: StateFlow<Long> = recording
    fun setRecordedIn(value: Long) {
        recording.value = value
        file.edit { putLong("recorded_in", value) }
    }
}

/** Encrypts with a key that never leaves the secure hardware of the phone. */
private object Seal {
    private const val STORE = "AndroidKeyStore"
    private const val NAME = "session"
    private const val MODE = "AES/GCM/NoPadding"
    private const val IV = 12

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(NAME, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    fun close(text: String): String {
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun open(sealed: String): String {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV)) }
        return String(cipher.doFinal(bytes, IV, bytes.size - IV))
    }
}
