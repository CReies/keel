package io.creies.keel.companion.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.Pet
import io.creies.keel.companion.domain.addRim
import io.creies.keel.core.design.theme.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** `null` if it cannot be drawn. */
internal fun pictureOf(pet: OwnPet): Bitmap? {
    val bytes = runCatching { Base64.decode(pet.picture, Base64.DEFAULT) }.getOrNull() ?: return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

private fun Bitmap.rimmed(): Bitmap {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    addRim(pixels, width)
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

/** The picture where this one is drawn, for the page as it is now. */
@Composable
internal fun rememberPicture(friend: Friend): ImageBitmap? = when (friend) {
    is Pet -> rememberPets()
    is OwnPet -> {
        val dark = isDark
        val picture by produceState<ImageBitmap?>(null, friend.picture, dark) {
            value = withContext(Dispatchers.Default) { pictureOf(friend)?.let { if (dark) it.rimmed() else it }?.asImageBitmap() }
        }
        picture
    }
}
