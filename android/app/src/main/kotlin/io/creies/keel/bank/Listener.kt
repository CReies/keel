package io.creies.keel.bank

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.creies.keel.KeelApp
import io.creies.keel.MainActivity
import io.creies.keel.R
import io.creies.keel.bank.domain.Movement
import io.creies.keel.bank.domain.Notice
import io.creies.keel.bank.domain.asked
import io.creies.keel.bank.domain.of
import io.creies.keel.bank.domain.said
import io.creies.keel.bank.domain.tidyPlace
import io.creies.keel.core.format.format
import io.creies.keel.core.language.tr
import kotlinx.coroutines.launch

const val REVIEW = "io.creies.keel.REVIEW"
const val NOTICE = "notice"
/** Whose it is: someone else may be in by the time it is tapped. */
const val OWNER = "owner"
private const val REVIEWS = "review"
private const val SAVED = "saved"

private fun component(context: Context) = ComponentName(context, Listener::class.java)
private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

/** Android hands over every notification of the phone. Those of any other app are dropped here, without opening them. */
class Listener : NotificationListenerService() {
    /** Also what was already on the screen, since who is in got in. */
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::take)
    }

    override fun onNotificationPosted(n: StatusBarNotification) = take(n)

    private fun take(n: StatusBarNotification) {
        val session = (application as KeelApp).session
        val app = session.device.banks.value.of(n.packageName) ?: return
        if (n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (!session.isIn || !session.device.reads.value || n.postTime < session.device.readsSince) return
        val extras = n.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        session.scope.launch { session.bank.arrived(n.key, app, title, text, n.postTime) }
    }

    companion object {
        fun isAllowed(context: Context) = manager(context).isNotificationListenerAccessGranted(component(context))

        /** The page of Android where the user allows it, or stops allowing it. */
        fun settings(context: Context): Intent = Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())

        /** Some phones stop listening when they save battery. */
        fun wake(context: Context) {
            if (isAllowed(context)) requestRebind(component(context))
        }
    }
}

/** «Deshacer», on the notification of what was recorded without asking. */
class Undo : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(NOTICE) ?: return
        val session = (context.applicationContext as KeelApp).session
        if (!session.isIn || !session.isOwn(intent.getStringExtra(OWNER))) return
        val going = goAsync()
        session.scope.launch {
            try {
                session.bank.undo(id)
            } finally {
                going.finish()
            }
        }
    }
}

/** Without permission to notify, nothing is recorded without asking: the user would not find out. */
fun canTell(context: Context): Boolean {
    val manager = manager(context)
    return manager.areNotificationsEnabled() && manager.getNotificationChannel(SAVED)?.importance != NotificationManager.IMPORTANCE_NONE
}

private fun builder(context: Context, n: Notice, owner: String?, channel: String, name: String): Notification.Builder {
    // Silent: the bank already made its sound.
    manager(context).createNotificationChannel(NotificationChannel(channel, name, NotificationManager.IMPORTANCE_LOW))
    val open = Intent(REVIEW, null, context, MainActivity::class.java).putExtra(NOTICE, n.id).putExtra(OWNER, owner)
    return Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.notice)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentIntent(PendingIntent.getActivity(context, n.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .setAutoCancel(true)
        .setWhen(n.at)
}

/** Tapping it opens the Banker, to explain it, or the form if the place is already known. */
fun tell(context: Context, n: Notice, m: Movement, isKnown: Boolean, hidden: Boolean, owner: String?) {
    if (!manager(context).areNotificationsEnabled()) return
    val place = tidyPlace(m.place).ifEmpty { m.source }
    val what = builder(context, n, owner, REVIEWS, tr("Por revisar"))
        .setContentTitle(if (isKnown) tr("{count} por revisar", "count" to m.said) else tr("¿Qué fue {asked}?", "asked" to m.asked))
        .setContentText(if (hidden) place else "$place, ${format(m.amount, m.currency)}")
    manager(context).notify(n.id, 1, what.build())
}

/** Always, also with the app open: nobody confirmed it. */
fun tellSaved(context: Context, n: Notice, m: Movement, description: String, hidden: Boolean, owner: String?) {
    val name = description.ifEmpty { tidyPlace(m.place) }
    val undo = PendingIntent.getBroadcast(context, n.id.hashCode(), Intent(context, Undo::class.java).putExtra(NOTICE, n.id).putExtra(OWNER, owner), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val what = builder(context, n, owner, SAVED, tr("Guardados solos"))
        .setContentTitle(tr("{said} guardado: {name}", "said" to m.said, "name" to name))
        .setContentText(if (hidden) tidyPlace(m.place) else tr("{section} en {currency}", "section" to format(m.amount, m.currency), "currency" to tidyPlace(m.place)))
        .addAction(Notification.Action.Builder(null, tr("Deshacer"), undo).setAuthenticationRequired(true).build())
    manager(context).notify(n.id, 1, what.build())
}

fun untell(context: Context, id: String) = manager(context).cancel(id, 1)
fun untellAll(context: Context) = manager(context).cancelAll()
