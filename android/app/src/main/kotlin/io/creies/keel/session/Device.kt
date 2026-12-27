package io.creies.keel.session

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.creies.keel.bank.domain.BankApp
import io.creies.keel.core.network.json
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.WidgetStyle
import io.creies.keel.look.domain.anonymous
import io.creies.keel.people.data.Access
import io.creies.keel.people.domain.Person
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer

enum class ThemeChoice(val label: String) { System("Automático"), Light("Claro"), Dark("Oscuro") }

/** Of who is in, and not of the phone. */
private val PERSONAL = listOf("hidden", "lock", "pin", "pin_failures", "fingerprint", "pie", "reminds", "recorded_in", "banks")

private const val LAST_LOOK = "last_look"
private const val UNKNOWN = "first"

/** Wrong PINs in a row before Keel is closed on this phone. */
private const val PIN_TRIES = 10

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
            chosenBanks.value = BankApp.Known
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

    /** The apps whose notifications are read, and how. Which ones there are on this phone is not told to anyone. */
    private val chosenBanks by lazy {
        val kept = file.getString("banks", null)?.let { runCatching { json.decodeFromString(ListSerializer(BankApp.serializer()), it) }.getOrNull() }
        MutableStateFlow(kept ?: BankApp.Known)
    }
    val banks: StateFlow<List<BankApp>> get() = chosenBanks
    fun setBank(app: BankApp) {
        chosenBanks.update { list -> if (list.any { it.id == app.id }) list.map { if (it.id == app.id) app else it } else list + app }
        file.edit { putString("banks", json.encodeToString(ListSerializer(BankApp.serializer()), chosenBanks.value)) }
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

    /** Whether who keeps the Banker company walks around on this phone. */
    private val walking = MutableStateFlow(file.getBoolean("companion", true))
    val companionOut: StateFlow<Boolean> = walking
    fun setCompanionOut(value: Boolean) {
        walking.value = value
        file.edit { putBoolean("companion", value) }
    }

    /** The day and the eggs, and how many screens were left behind because the next one did not fit in them. */
    private val hiding = MutableStateFlow(file.getString("eggs", null).orEmpty() to file.getInt("eggs_skipped", 0))
    val eggs: StateFlow<Pair<String, Int>> = hiding
    fun setEggs(key: String, skipped: Int) {
        hiding.value = key to skipped
        file.edit {
            putString("eggs", key)
            putInt("eggs_skipped", skipped)
        }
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
