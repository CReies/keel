package io.creies.keel.shared

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.creies.keel.WidgetStyle
import io.creies.keel.api.Access
import io.creies.keel.api.Credentials
import io.creies.keel.api.Person
import io.creies.keel.api.json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeChoice(val label: String) { System("Automático"), Light("Claro"), Dark("Oscuro") }

/** Of who is in, and not of the phone. */
private val PERSONAL = listOf("hidden", "lock", "pin", "pin_failures", "fingerprint", "pie", "reminds", "recorded_in")

private const val LAST_LOOK = "last_look"
private const val UNKNOWN = "first"

/** Wrong PINs in a row before Keel is closed on this phone. */
private const val PIN_TRIES = 10

/** What a session gets in with. Its key never changes: what one person started does not go on as another. */
class Pass(override val address: String, person: Person?, open: () -> String?) : Credentials {
    /** Opened once: the secure chip takes a moment. */
    override val token: String? by lazy(open)

    internal val known = MutableStateFlow(person)

    /** `null` until Keel tells who it is, if the session comes from a version with a single user. */
    val person: StateFlow<Person?> = known
    override val user get() = known.value?.id
}

/** Whether who gets in is who was here before. The versions with a single user only had the administrator. */
fun isSamePerson(last: String?, wasUsed: Boolean, now: Person): Boolean = if (last != null) last == now.id else wasUsed && now.admin

/** Preferences of this phone, where Keel is and the key to get in. */
class Device(context: Context) {
    private val file: SharedPreferences = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    val address: String? get() = file.getString("address", null)

    /** The session there is, if any. */
    fun pass(): Pass? {
        val sealed = file.getString("token", null) ?: return null
        val person = file.getString("person", null)?.let { Person(it, file.getString("name", null).orEmpty(), file.getBoolean("admin", false)) }
        return Pass(address ?: return null, person) { runCatching { Seal.open(sealed) }.getOrNull() }
    }

    /** With someone else, what was only of the last one starts over. How the phone looks stays. */
    fun logIn(e: Access): Pass {
        val sealed = Seal.close(e.token)
        val stays = isSamePerson(file.getString("last", null), file.contains("address"), e.person)
        file.edit(commit = true) {
            if (!stays) PERSONAL.forEach { remove(it) }
            putString("address", e.address)
            putString("token", sealed)
            put(e.person)
            putBoolean("reads", stays && reading.value)
            // What the banks said before is not of this session.
            putLong("reads_since", System.currentTimeMillis())
        }
        if (!stays) {
            hiddenAmounts.value = false
            locked.value = true
            withPin.value = false
            withFingerprint.value = false
            pieChart.value = true
            reminding.value = true
            recording.value = 0
            reading.value = false
        }
        return Pass(e.address, e.person) { e.token }
    }

    /** Its name may change, here or elsewhere. */
    fun know(pass: Pass, person: Person) {
        file.edit(commit = true) {
            put(person)
            putBoolean("reads", reading.value)
            // What was chosen before knowing who it was.
            if (pass.user == null) file.getString(keyOf(pass), null)?.let {
                putString("look-${person.id}", it)
                remove(keyOf(pass))
            }
        }
        pass.known.value = person
    }

    private fun SharedPreferences.Editor.put(p: Person) {
        putString("person", p.id)
        putString("name", p.name)
        putBoolean("admin", p.admin)
        putString("last", p.id)
    }

    /** The address stays, to get in again with the name and the password only. So does how it was seen, without saying whose it was. */
    fun logOut(look: LookState) = file.edit(commit = true) {
        listOf("token", "person", "name", "admin").forEach { remove(it) }
        putString(LAST_LOOK, json.encodeToString(LookState.serializer(), look.anonymous()))
    }

    /** Of each person who uses this phone, or the last one seen while nobody is in. */
    fun look(pass: Pass?): LookState {
        val kept = file.getString(if (pass == null) LAST_LOOK else keyOf(pass), null) ?: return LookState()
        return runCatching { json.decodeFromString(LookState.serializer(), kept) }.getOrDefault(LookState())
    }

    fun keepLook(pass: Pass, look: LookState) = file.edit { putString(keyOf(pass), json.encodeToString(LookState.serializer(), look)) }

    private fun keyOf(pass: Pass) = "look-${pass.user ?: UNKNOWN}"

    /**
     * Whether who is in wants the notifications of the banks read. The permission of Android is of the phone, and stays when someone else gets in.
     * The versions with a single user only had the permission.
     */
    private val reading = MutableStateFlow(file.getBoolean("reads", file.contains("address") && !file.contains("last")))
    val reads: StateFlow<Boolean> = reading
    fun setReads(value: Boolean) {
        reading.value = value
        file.edit { putBoolean("reads", value) }
    }

    /** Those from before, in milliseconds, are not of who is in. */
    val readsSince: Long get() = file.getLong("reads_since", 0)

    /** Rebinding the listener must not bring back old bank notifications. */
    fun forgetEarlierNotices() = file.edit(commit = true) { putLong("reads_since", System.currentTimeMillis()) }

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

    /** What moves in the background, and what greets when Keel opens. */
    private val moving = MutableStateFlow(file.getBoolean("effects", true))
    val effects: StateFlow<Boolean> = moving
    fun setEffects(value: Boolean) {
        moving.value = value
        file.edit { putBoolean("effects", value) }
    }

    /** Whether they stop with the battery saver. */
    private val sparing = MutableStateFlow(file.getBoolean("effects_saver", true))
    val effectsSpare: StateFlow<Boolean> = sparing
    fun setEffectsSpare(value: Boolean) {
        sparing.value = value
        file.edit { putBoolean("effects_saver", value) }
    }

    private val chosenWidget = MutableStateFlow(WidgetStyle.entries.firstOrNull { it.name == file.getString("widget", null) } ?: WidgetStyle.Keel)
    val widgetStyle: StateFlow<WidgetStyle> = chosenWidget
    fun setWidgetStyle(value: WidgetStyle) {
        chosenWidget.value = value
        file.edit { putString("widget", value.name) }
    }

    private val locked = MutableStateFlow(file.getBoolean("lock", true))
    val asksToOpen: StateFlow<Boolean> = locked
    fun setAsksToOpen(value: Boolean) {
        locked.value = value
        file.edit { putBoolean("lock", value) }
    }

    private val withPin = MutableStateFlow(file.contains("pin"))
    val hasPin: StateFlow<Boolean> = withPin
    private val withFingerprint = MutableStateFlow(file.getBoolean("fingerprint", false))
    val fingerprint: StateFlow<Boolean> = withFingerprint

    /** The secure chip takes a moment: not for the main thread. The same goes for [checkPin]. */
    fun setPin(pin: String) {
        val sealed = Seal.close(pin)
        file.edit(commit = true) {
            putString("pin", sealed)
            remove("pin_failures")
        }
        withPin.value = true
    }

    /** `null` if it is right; otherwise, how many tries are left. They are counted before looking, so closing the app does not save one. */
    @Synchronized
    fun checkPin(pin: String): Int? {
        val failures = file.getInt("pin_failures", 0) + 1
        file.edit(commit = true) { putInt("pin_failures", failures) }
        val right = file.getString("pin", null)?.let { runCatching { Seal.open(it) }.getOrNull() }
        if (failures > PIN_TRIES || pin != right) return (PIN_TRIES - failures).coerceAtLeast(0)
        file.edit { remove("pin_failures") }
        return null
    }

    fun clearPin() {
        file.edit(commit = true) {
            remove("pin")
            remove("pin_failures")
            remove("fingerprint")
        }
        withPin.value = false
        withFingerprint.value = false
    }

    fun setFingerprint(value: Boolean) {
        withFingerprint.value = value
        file.edit { putBoolean("fingerprint", value) }
    }

    private val pieChart = MutableStateFlow(file.getBoolean("pie", true))
    val pie: StateFlow<Boolean> = pieChart
    fun setPie(value: Boolean) {
        pieChart.value = value
        file.edit { putBoolean("pie", value) }
    }

    /** Whether it reminds of what has to be paid. */
    private val reminding = MutableStateFlow(file.getBoolean("reminds", true))
    val reminds: StateFlow<Boolean> = reminding
    fun setReminds(value: Boolean) {
        reminding.value = value
        file.edit { putBoolean("reminds", value) }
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
