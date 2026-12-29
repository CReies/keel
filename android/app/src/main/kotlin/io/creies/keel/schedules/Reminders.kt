package io.creies.keel.schedules

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.creies.keel.KeelApp
import io.creies.keel.MainActivity
import io.creies.keel.R
import io.creies.keel.app.LocalGate
import io.creies.keel.bank.OWNER
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.format.format
import io.creies.keel.core.format.untilHour
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarSource
import io.creies.keel.schedules.domain.Reminder
import io.creies.keel.session.LocalSession
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch

const val DUE = "io.creies.keel.DUE"
private const val SOURCE = "source"
private const val ID = "id"

private const val CHANNEL = "dues"
private const val WORK = "reminders"
/** To tell them apart from those of the bank. */
private const val KIND = 2
private const val MORNING = 8
/** The one that gathers several. */
private const val TOGETHER = "dues"

private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

fun canRemind(context: Context): Boolean =
    manager(context).run { areNotificationsEnabled() && getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE }

/** One for each morning: asking for it again does not repeat it. */
fun remindLater(context: Context) {
    val (day, wait) = untilHour(MORNING)
    val work = OneTimeWorkRequestBuilder<RemindWorker>().setInitialDelay(wait, TimeUnit.MILLISECONDS).addTag(WORK).build()
    WorkManager.getInstance(context).enqueueUniqueWork("$WORK $day", ExistingWorkPolicy.KEEP, work)
}

fun stopReminding(context: Context) {
    WorkManager.getInstance(context).cancelAllWorkByTag(WORK)
}

class RemindWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val session = (applicationContext as KeelApp).session
        if (!session.isIn || !session.device.reminds.value) return Result.success()
        remindLater(applicationContext)
        session.reminders.remind()
        return Result.success()
    }
}

/** The one of the day before becomes the one of the same day. */
private fun tagOf(i: CalendarItem) = "due ${i.source} ${i.id} ${i.date}"

fun reminderTitle(r: Reminder): String {
    val what = if (r.item.source == CalendarSource.Card) tr("el pago de {name}", "name" to r.item.name) else r.item.name
    return if (r.day == tr("Ayer")) tr("Ayer venció {name}", "name" to what) else tr("{day} vence {name}", "day" to r.day, "name" to what)
}

fun tellDues(context: Context, list: List<Reminder>, hidden: Boolean, owner: String?) {
    if (!canRemind(context)) return
    manager(context).createNotificationChannel(NotificationChannel(CHANNEL, tr("Pagos que vencen"), NotificationManager.IMPORTANCE_DEFAULT))
    fun builder(tag: String, open: Intent) = Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.notice)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentIntent(PendingIntent.getActivity(context, tag.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .setGroup(TOGETHER)
        .setAutoCancel(true)
    if (list.size > 1) {
        // Without one of ours, Android gathers them under one that only opens the first screen.
        val all = builder(TOGETHER, Intent(DUE, null, context, MainActivity::class.java).putExtra(OWNER, owner)).setContentTitle(tr("{count} pagos por vencer", "count" to list.size)).setGroupSummary(true)
        manager(context).notify(TOGETHER, KIND, all.build())
    }
    for (r in list) {
        val i = r.item
        val tag = tagOf(i)
        val open = Intent(DUE, null, context, MainActivity::class.java).putExtra(SOURCE, i.source.name).putExtra(ID, i.id).putExtra(OWNER, owner)
        val amount = format(i.amount, i.currency).let { if (i.source == CalendarSource.Card) tr("Mínimo: {amount}", "amount" to it) else it }
        val what = builder(tag, open).setContentTitle(reminderTitle(r)).setContentText(if (hidden) tr("Tócalo para verlo") else amount)
        manager(context).notify(tag, KIND, what.build())
    }
}

/** Already paid, here or elsewhere: its reminder is no longer needed. */
fun untellPaid(context: Context, open: List<Reminder>) {
    val tags = open.mapTo(HashSet()) { tagOf(it.item) }
    // Removing the one that gathers them would take the others with it.
    if (tags.isNotEmpty()) tags += TOGETHER
    manager(context).activeNotifications.filter { it.id == KIND && it.tag !in tags }.forEach { manager(context).cancel(it.tag, KIND) }
}

/** The screen a reminder opens: its own or, for several, the calendar. */
fun placeOf(intent: Intent): Place {
    val id = intent.getStringExtra(ID)
    val source = CalendarSource.entries.find { it.name == intent.getStringExtra(SOURCE) }
    return (if (id != null && source != null) placeOf(source, id) else null) ?: Place.Calendar
}

fun placeOf(source: CalendarSource, id: String): Place = when (source) {
    CalendarSource.Card -> Place.CardPage(id)
    CalendarSource.Schedule -> Place.SchedulePage(id)
    CalendarSource.Loan -> Place.LoanPage(id)
    CalendarSource.Cdt -> Place.CdtPage(id)
}

/** Whether Android lets Keel notify, and how to ask for it. */
@Composable
private fun rememberPermission(onAnswer: (Boolean) -> Unit = {}): Pair<Boolean, () -> Unit> {
    val session = LocalSession.current
    val gate = LocalGate.current
    val context = LocalContext.current
    fun tells() = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var told by remember { mutableStateOf(tells()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { told = tells() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        told = yes
        if (yes) session.scope.launch { session.reminders.later() } else session.notices.say(tr("Android no lo permitió. Actívalo en los ajustes de la app."))
        onAnswer(yes)
    }
    return told to {
        gate.isOutOnPurpose = true
        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Next to what has to be paid, until the user answers. */
@Composable
fun OfferReminders(modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val reminds by session.device.reminds.collectAsState()
    val (told, ask) = rememberPermission { yes -> if (!yes) session.device.setReminds(false) }
    if (!reminds || told) return
    Action(tr("Avisarme el día antes"), modifier.testTag("offer-reminders"), onClick = ask)
}

@Composable
fun ReminderSettings() {
    val session = LocalSession.current
    val reminds by session.device.reminds.collectAsState()
    val (told, ask) = rememberPermission()
    Check(tr("Avisarme antes de que venza un pago"), reminds, Modifier.testTag("reminds")) { on ->
        session.device.setReminds(on)
        session.scope.launch { session.reminders.later() }
        if (on && !told) ask()
    }
    Muted(tr("En la mañana, el día antes y el mismo día. De las tarjetas, también si se pasó la fecha. No te avisa de lo que se registra solo ni de lo que se carga a una tarjeta."))
    if (reminds && !told) {
        Text(tr("Falta el permiso de Android para avisarte."))
        Action(tr("Permitir que me avise"), look = Look.Strong, onClick = ask)
    }
}
