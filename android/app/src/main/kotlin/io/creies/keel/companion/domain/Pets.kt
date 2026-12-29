package io.creies.keel.companion.domain

import io.creies.keel.core.language.tr

enum class Kind { Dog, Cat, Dragon }

/** Who Keel has to keep the Banker company. The web has the same ones, in `companions.ts`. */
enum class Pet(override val id: String, override val label: String, kind: Kind) : Friend {
    Mutt("mutt", tr("Criollo"), Kind.Dog),
    Collie("collie", tr("Border collie"), Kind.Dog),
    Tabby("tabby", tr("Atigrado"), Kind.Cat),
    Calico("calico", tr("Carey"), Kind.Cat),
    Siamese("siamese", tr("Siamés"), Kind.Cat),
    Dragon("dragon", tr("Dragón"), Kind.Dragon),
    ;

    override val says = wordsOf(kind)
    override val pace = Pace.Walks
    override val gives = if (kind == Kind.Dragon) Gift.Fire else Gift.Hearts
    override val row get() = ordinal
    override fun column(frame: Frame) = frame.ordinal
}

/** Of a frame, in its pixels. */
const val FRAME_WIDTH = 32
const val FRAME_HEIGHT = 26

/** One after another in the picture, a row for each pet. `web/scripts/companions.ts` draws them in this order. */
enum class Frame { Walk0, Walk1, Walk2, Walk3, Run0, Run1, Sit0, Sit1, Blink, Talk, Think, Sleep0, Sleep1, Held0, Held1, Fall, Happy, Squat, Roar }

/** Under them all, what they leave behind. */
enum class Extra { Poop, Fire0, Fire1, Heart, Sleepy, Spark }

/** Each pixel of the drawings, in `dp`. */
const val PIXEL = 2
const val WIDE = FRAME_WIDTH * PIXEL
const val TALL = FRAME_HEIGHT * PIXEL

enum class State { Walk, Run, Fall, Sit, Lie, Squat, Poke, Held }
enum class Mood { Calm, Thinking, Asking, Happy }

/** Which picture it has: `clock` is since it is in that state and `age` since it is there. */
fun frameOf(state: State, clock: Double, age: Double, breathesFire: Boolean, mood: Mood, isTalking: Boolean, isStill: Boolean): Frame {
    fun every(rate: Int, vararg frames: Frame) = frames[((clock * rate).toLong() % frames.size).toInt()]
    return when (state) {
        State.Walk -> every(8, Frame.Walk0, Frame.Walk1, Frame.Walk2, Frame.Walk3)
        State.Run -> every(12, Frame.Run0, Frame.Run1)
        State.Fall -> Frame.Fall
        State.Squat -> Frame.Squat
        State.Held -> every(7, Frame.Held0, Frame.Held1)
        State.Lie -> every(1, Frame.Sleep0, Frame.Sleep1)
        State.Poke -> if (breathesFire) Frame.Roar else Frame.Happy
        State.Sit -> when {
            isStill -> Frame.Sit0
            mood == Mood.Thinking -> Frame.Think
            isTalking -> every(6, Frame.Talk, Frame.Sit0)
            age % 3.7 < 0.14 -> Frame.Blink
            else -> every(2, Frame.Sit0, Frame.Sit0, Frame.Sit0, Frame.Sit1)
        }
    }
}
