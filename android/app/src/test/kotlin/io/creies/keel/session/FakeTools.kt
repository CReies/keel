package io.creies.keel.session

import io.creies.keel.session.form.Submit
import io.creies.keel.session.form.Tools
import io.creies.keel.session.form.Writer
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.Said
import io.creies.keel.session.screen.Tasks
import io.creies.keel.session.server.Link
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** What the session gives to a model, without a phone: everything happens at once, and what is told stays here. */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeTools : TestWatcher() {
    private val main = UnconfinedTestDispatcher()
    val scope = CoroutineScope(main)
    val link = MutableStateFlow(Link())
    val told = mutableListOf<Said>()
    val said get() = told.map { it.text }
    val ends = mutableListOf<String>()

    /** How many times something may have changed, and what ended the session. */
    var synced = 0
    val failures = mutableListOf<String>()
    private val notices = Notices(null)
    val writer = Writer(scope, notices, onFailure = { failures += it.code }, onDone = { synced++ })
    val tools = Tools(link, writer, notices)

    override fun starting(d: Description) {
        Dispatchers.setMain(main)
        scope.launch { notices.all.collect { told += it } }
    }

    override fun finished(d: Description) {
        scope.cancel()
        Dispatchers.resetMain()
    }

    /** As the screen does while it is there. */
    fun watch(submit: Submit) = scope.launch { submit.outcomes.collect { ends += it.name } }
    fun watch(tasks: Tasks) = scope.launch { tasks.ends.collect { ends += if (it.isDone) it.task else "not ${it.task}" } }

    /** What waits a little, as while typing. */
    fun advanceUntilIdle() = main.scheduler.advanceUntilIdle()

    /** Whoever tapped «Deshacer». */
    fun undo(text: String) = writer.act { told.last { it.text == text }.undo!!() }
}
