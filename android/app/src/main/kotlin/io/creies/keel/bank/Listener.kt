package io.creies.keel.bank

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.creies.keel.KeelApp
import io.creies.keel.MainActivity
import io.creies.keel.R
import io.creies.keel.api.TransactionKind
import io.creies.keel.shared.format
import kotlinx.coroutines.launch

const val REVIEW = "io.creies.keel.REVIEW"
const val NOTICE = "notice"
private const val CHANNEL = "review"

private fun component(context: Context) = ComponentName(context, Listener::class.java)
private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

/** Android hands over every notification of the phone. Those of any other app are dropped here, without opening them. */
class Listener : NotificationListenerService() {
    /** Also what was already on the screen. */
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::take)
    }

    override fun onNotificationPosted(n: StatusBarNotification) = take(n)

    private fun take(n: StatusBarNotification) {
        val app = BankApp.of(n.packageName) ?: return
        if (n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val keel = (application as KeelApp).keel
        if (!keel.device.isLoggedIn.value) return
        val extras = n.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        keel.scope.launch {
            val new = keel.inbox.add(n.key, app, title, text, n.postTime) ?: return@launch
            val told = new.read()
            // With the app on the screen it is already in sight. What is not understood does not interrupt.
            if (told is Told.Moved && !keel.isOnScreen) tell(this@Listener, new, told.movement, keel.device.hidden.value)
        }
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

/** Silent: the bank already made its sound. Tapping it opens the form, filled in. */
private fun tell(context: Context, n: Notice, m: Movement, hidden: Boolean) {
    val manager = manager(context)
    if (!manager.areNotificationsEnabled()) return
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Por revisar", NotificationManager.IMPORTANCE_LOW))
    val open = Intent(REVIEW, null, context, MainActivity::class.java).putExtra(NOTICE, n.id)
    val place = tidyPlace(m.place).ifEmpty { m.source }
    manager.notify(
        n.id, 1,
        Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.notice)
            .setContentTitle(if (m.kind == TransactionKind.Income) "Ingreso por revisar" else if (m.refund) "Devolución por revisar" else "Gasto por revisar")
            .setContentText(if (hidden) place else "$place, ${format(m.amount, m.currency)}")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(context, n.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .setWhen(n.at)
            .build(),
    )
}

fun untell(context: Context, id: String) = manager(context).cancel(id, 1)
fun untellAll(context: Context) = manager(context).cancelAll()
