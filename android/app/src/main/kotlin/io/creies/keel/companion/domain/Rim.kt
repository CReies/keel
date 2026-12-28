package io.creies.keel.companion.domain

/** The same one that those of Keel have on a dark page. `RIMS` of `web/scripts/companion-art.ts`. */
const val PALE = 0xffefe9da.toInt()

/** Draws an edge around what there is. Each drawing has its own: it does not touch the next one. */
fun addRim(pixels: IntArray, width: Int) {
    val isFull = BooleanArray(pixels.size) { pixels[it] ushr 24 > 127 }
    fun has(i: Int) = isFull.getOrElse(i) { false }
    for (i in pixels.indices) {
        if (isFull[i]) continue
        val column = i % width % FRAME_WIDTH
        val isBeside = (column > 0 && has(i - 1)) || (column < FRAME_WIDTH - 1 && has(i + 1))
        if (isBeside || has(i - width) || has(i + width)) pixels[i] = PALE
    }
}
