package io.creies.keel.core.design.effects

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics

/** What something is for whoever walks over the page or hides in it: it has an edge to stand on, or it is only drawn. Nobody is told about it. */
enum class Solid { Card, Line, Drawing, /** Where it is written to the Banker. */ Seat }

val SolidKey = SemanticsPropertyKey<Solid>("Solid")

fun Modifier.solid(what: Solid) = semantics { this[SolidKey] = what }
