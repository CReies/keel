package io.creies.keel.companion.ui

import androidx.compose.runtime.Composable
import io.creies.keel.companion.data.Companions
import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.PetPreview
import io.creies.keel.companion.domain.chosen
import io.creies.keel.companion.domain.company
import io.creies.keel.core.files.readUpTo
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.look.data.Dresser
import io.creies.keel.look.data.Wardrobe
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** What Keel accepts. */
private const val MAX_FILE = 9_000_000

class ChosenPet(val file: ByteArray, val preview: PetPreview)

class OwnPetsModel(private val companions: Companions, private val wardrobe: Wardrobe, private val dresser: Dresser, private val notices: Notices) : ScreenModel() {
    private val current = MutableStateFlow<ChosenPet?>(null)
    val shown: StateFlow<ChosenPet?> = current

    fun close() {
        current.value = null
    }

    /** Keel reads its card. Only here it is known whether its picture can be drawn. */
    suspend fun choose(open: () -> InputStream?) = withContext(Dispatchers.IO) {
        val file = runCatching { open()?.use { it.readUpTo(MAX_FILE) } }.getOrNull() ?: throw ApiError(ErrorDetail("plugin_damaged"))
        val preview = companions.preview(file)
        if (pictureOf(preview.companion) == null) throw ApiError(ErrorDetail("plugin_damaged"))
        current.value = ChosenPet(file, preview)
    }

    /** Whoever brings one wants it with them. */
    suspend fun add(pet: ChosenPet) {
        val added = companions.add(pet.file)
        dresser.change(chosen(wardrobe.look.value.company.name.orEmpty(), added.id))
        notices.say(tr("{name} ya te acompaña", "name" to added.label))
    }

    suspend fun remove(pet: OwnPet) {
        companions.remove(pet)
        notices.say(tr("{name} se quitó", "name" to pet.label))
    }
}

@Composable
internal fun ownPetsModel() = screenModel { OwnPetsModel(companions, wardrobe, dresser, notices) }
