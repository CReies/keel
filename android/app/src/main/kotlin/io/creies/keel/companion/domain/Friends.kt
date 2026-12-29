package io.creies.keel.companion.domain

import io.creies.keel.core.language.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How it would rather go around. */
@Serializable
enum class Pace {
    @SerialName("walks") Walks,
    @SerialName("runs") Runs,
}

/** What leaves it when it is touched: which drawing, and how high. */
@Serializable
enum class Gift(val label: String, val drawing: Extra, val up: Double) {
    @SerialName("hearts") Hearts(tr("corazones"), Extra.Heart, 58.0),
    @SerialName("fire") Fire(tr("fuego"), Extra.Fire0, 26.0),
    @SerialName("sparks") Sparks(tr("chispas"), Extra.Spark, 58.0),
}

/** Somebody who can keep the Banker company: one of Keel, or one that the person brought. */
sealed interface Friend {
    val id: String
    val label: String

    /** What it answers. The first one, more often. */
    val says: List<String>
    val pace: Pace
    val gives: Gift

    /** Where a drawing is in the picture of whoever it is of. */
    fun column(frame: Frame): Int
    val row: Int
}

/** One that the person brought: only they have it. As in `web/src/api/types`. */
@Serializable
data class OwnPet(
    override val id: String,
    @SerialName("name") override val label: String,
    val version: String,
    val author: String,
    val description: String,
    override val says: List<String>,
    override val pace: Pace,
    override val gives: Gift,
    /** What each drawing of its picture is. */
    val frames: List<String>,
    /** For each frame that Keel knows, in its order, which of the drawings is seen. */
    val cells: List<Int>,
    /** A PNG in base64. */
    val picture: String,
) : Friend {
    override val row get() = 0
    override fun column(frame: Frame) = cells.getOrElse(frame.ordinal) { 0 }

    /** The same, as this version of Keel knows them. */
    val drawn get() = frames.mapNotNull { name -> Frame.entries.find { it.name.equals(name, ignoreCase = true) } }

    fun about(): String {
        val end = if (description.lastOrNull()?.let { it in ".!?…" } != false) "" else "."
        return "$description$end ${tr("Contesta «{says}» y suelta {gift}.", "says" to says.firstOrNull().orEmpty(), "gift" to gives.label)}".trim()
    }
}

/** What would be added from a file, and the version it would replace. */
@Serializable
data class PetPreview(val companion: OwnPet, val replaces: String?)

/** Those that a person brings are named like this, and Keel never calls one of its own so. */
fun isOwn(id: String) = id.startsWith("own-")

val Frame.label get() = when (this) {
    Frame.Walk0 -> tr("Camina 1")
    Frame.Walk1 -> tr("Camina 2")
    Frame.Walk2 -> tr("Camina 3")
    Frame.Walk3 -> tr("Camina 4")
    Frame.Run0 -> tr("Corre 1")
    Frame.Run1 -> tr("Corre 2")
    Frame.Sit0 -> tr("Sentada")
    Frame.Sit1 -> tr("Sentada 2")
    Frame.Blink -> tr("Parpadea")
    Frame.Talk -> tr("Habla")
    Frame.Think -> tr("Piensa")
    Frame.Sleep0 -> tr("Dormida")
    Frame.Sleep1 -> tr("Dormida 2")
    Frame.Held0 -> tr("Alzada 1")
    Frame.Held1 -> tr("Alzada 2")
    Frame.Fall -> tr("Salta")
    Frame.Happy -> tr("Feliz")
    Frame.Squat -> tr("Agachada")
    Frame.Roar -> tr("Ruge")
}
