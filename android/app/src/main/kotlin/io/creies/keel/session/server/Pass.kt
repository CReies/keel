package io.creies.keel.session.server

import io.creies.keel.core.network.Credentials
import io.creies.keel.people.domain.Person
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What a session gets in with. Its key never changes: what one person started does not go on as another. */
class Pass(override val address: String, person: Person?, open: () -> String?) : Credentials {
    /** Opened once: the secure chip takes a moment. */
    override val token: String? by lazy(open)

    internal val known = MutableStateFlow(person)

    /** `null` until Keel tells who it is, if the session comes from a version with a single user. */
    val person: StateFlow<Person?> = known
    override val user get() = known.value?.id
}

/** Whether who gets in is who was here before. The versions with a single user only had the administrator. */
fun isSamePerson(last: String?, wasUsed: Boolean, now: Person): Boolean = if (last != null) last == now.id else wasUsed && now.admin
