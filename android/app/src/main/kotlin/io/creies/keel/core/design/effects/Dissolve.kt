package io.creies.keel.core.design.effects

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.core.animation.doOnEnd
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** What is on screen now fades over whatever comes next. Nothing is kept ready for this: it costs only when it is used. */
suspend fun Window.dissolve(millis: Int) {
    val view = decorView
    // Whoever asked Android for no animations does not wait for this one.
    if (view.width == 0 || view.height == 0 || !ValueAnimator.areAnimatorsEnabled()) return
    val before = photo() ?: return
    val veil = before.toDrawable(context.resources).apply { setBounds(0, 0, view.width, view.height) }
    view.overlay.add(veil)
    ValueAnimator.ofInt(255, 0).apply {
        duration = millis.toLong()
        addUpdateListener { veil.alpha = it.animatedValue as Int }
        doOnEnd { view.overlay.remove(veil) }
        start()
    }
}

private suspend fun Window.photo(): Bitmap? {
    val picture = createBitmap(decorView.width, decorView.height)
    val taken = suspendCancellableCoroutine { c ->
        try {
            PixelCopy.request(this, picture, { c.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            // The window is leaving.
            c.resume(false)
        }
    }
    return picture.takeIf { taken }
}
