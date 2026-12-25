package io.creies.keel.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.creies.keel.navigation.Place
import io.creies.keel.transactions.domain.TransactionKind

val LocalGate = staticCompositionLocalOf<Gate> { error("without the activity") }

/** When the form was asked for, on the clock that starts with the phone, and for what. */
class ToRecord(val since: Long, val kind: TransactionKind)

/** What the screens need to know of the activity. */
class Gate {
    var isOpen by mutableStateOf(false)

    /** The form was asked for from the icon or the widget. */
    var wantsToRecord by mutableStateOf<ToRecord?>(null)

    var wantsToTalk by mutableStateOf(false)

    /** The notification of the bank that was tapped. */
    var wantsToReview by mutableStateOf<String?>(null)

    /** The reminder of a payment that was tapped. */
    var wantsToPay by mutableStateOf<Place?>(null)

    /** To dress it with the season. Not known until it changes: the first screen does not need it. */
    var day by mutableStateOf<String?>(null)

    /** The camera or the gallery were opened from here: coming back is not coming from outside. */
    var isOutOnPurpose = false

    /** What was tapped is of who was in. Recording and talking are for anyone. */
    fun forget() {
        wantsToReview = null
        wantsToPay = null
    }
}
