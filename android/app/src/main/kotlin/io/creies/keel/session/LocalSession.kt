package io.creies.keel.session

import androidx.compose.runtime.staticCompositionLocalOf

val LocalSession = staticCompositionLocalOf<Session> { error("without a session") }
