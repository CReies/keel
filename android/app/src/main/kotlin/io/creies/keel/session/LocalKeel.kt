package io.creies.keel.session

import androidx.compose.runtime.staticCompositionLocalOf
import io.creies.keel.Keel

val LocalKeel = staticCompositionLocalOf<Keel> { error("without Keel") }
