package io.creies.keel.companion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.creies.keel.R
import io.creies.keel.companion.domain.Extra
import io.creies.keel.companion.domain.FRAME_HEIGHT
import io.creies.keel.companion.domain.FRAME_WIDTH
import io.creies.keel.companion.domain.Frame
import io.creies.keel.companion.domain.Friend
import io.creies.keel.companion.domain.PIXEL
import io.creies.keel.companion.domain.Pet
import io.creies.keel.companion.domain.TALL
import io.creies.keel.companion.domain.WIDE
import io.creies.keel.core.design.theme.isDark
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val EGG_WIDTH = 16
private const val EGG_HEIGHT = 18

/** How many eggs were painted. */
internal const val DIFFERENT = 5

@Composable
internal fun rememberPicture(@DrawableRes id: Int): ImageBitmap? {
    val resources = LocalResources.current
    val picture by produceState<ImageBitmap?>(null, id) { value = withContext(Dispatchers.IO) { ImageBitmap.imageResource(resources, id) } }
    return picture
}

@Composable
internal fun rememberPets() = rememberPicture(if (isDark) R.drawable.companions_dark else R.drawable.companions_light)

/** A piece of a picture, each of its pixels as so many whole ones of the screen, with the middle of its lower edge at `x`, `y`. */
private fun DrawScope.piece(picture: ImageBitmap, from: IntOffset, size: IntSize, x: Float, y: Float, alpha: Float) {
    val pixel = (PIXEL * density).roundToInt().coerceAtLeast(1)
    val shown = IntSize(size.width * pixel, size.height * pixel)
    drawImage(picture, from, size, IntOffset((x - shown.width / 2f).roundToInt(), y.roundToInt() - shown.height), shown, alpha, filterQuality = FilterQuality.None)
}

private fun DrawScope.cell(picture: ImageBitmap, column: Int, row: Int, x: Float, y: Float, direction: Int, alpha: Float) =
    scale(direction.toFloat(), 1f, Offset(x, y)) {
        piece(picture, IntOffset(column * FRAME_WIDTH, row * FRAME_HEIGHT), IntSize(FRAME_WIDTH, FRAME_HEIGHT), x, y, alpha)
    }

internal fun DrawScope.drawFriend(picture: ImageBitmap, friend: Friend, frame: Frame, x: Float, y: Float, direction: Int = 1) = 
    cell(picture, friend.column(frame), friend.row, x, y, direction, 1f)

internal fun DrawScope.drawExtra(picture: ImageBitmap, what: Extra, x: Float, y: Float, direction: Int = 1, alpha: Float = 1f) =
    cell(picture, what.ordinal, Pet.entries.size, x, y, direction, alpha)

internal fun DrawScope.drawEgg(picture: ImageBitmap, which: Int, alpha: Float = 1f) =
    piece(picture, IntOffset(which * EGG_WIDTH, 0), IntSize(EGG_WIDTH, EGG_HEIGHT), size.width / 2, size.height / 2 + EGG_HEIGHT * PIXEL * density / 2, alpha)

/** One of them, quiet. */
@Composable
internal fun Mini(friend: Friend, frame: Frame) {
    val picture = rememberPicture(friend)
    Canvas(Modifier.size(WIDE.dp, TALL.dp)) { if (picture != null) drawFriend(picture, friend, frame, size.width / 2, size.height) }
}
