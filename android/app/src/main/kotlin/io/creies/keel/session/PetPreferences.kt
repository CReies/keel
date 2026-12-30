package io.creies.keel.session

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What this phone remembers of who keeps the Banker company, and of the eggs it comes from. */
class PetPreferences internal constructor(private val file: SharedPreferences) {
    /** Whether it walks around on this phone. */
    private val walking = MutableStateFlow(file.getBoolean("companion", true))
    val isOut: StateFlow<Boolean> = walking
    fun setOut(value: Boolean) {
        walking.value = value
        file.edit { putBoolean("companion", value) }
    }

    /** Whether they already know how to put it away. */
    val knowsDoor get() = file.getBoolean("companion_door", false)
    fun learnDoor() = file.edit { putBoolean("companion_door", true) }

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
}
