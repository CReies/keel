package io.creies.keel

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.creies.keel.api.TransactionKind

/** A button of the widget and, in dp, how wide the widget has to be for it to fit. */
private class Button(val id: Int, val from: Float, val intent: (Context) -> Intent)

/** Android picks the largest one that fits: only the width may tell them apart. */
private const val HEIGHT = 40f

private val BUTTONS = listOf(
    Button(R.id.expense, 50f) { recordIntent(it, TransactionKind.Expense) },
    Button(R.id.income, 120f) { recordIntent(it, TransactionKind.Income) },
    Button(R.id.transfer, 190f) { recordIntent(it, TransactionKind.Transfer) },
    Button(R.id.banker, 260f) { Intent(TALK, null, it, MainActivity::class.java) },
)

/** On the home screen: one tap to the form. No amounts, since nobody has typed the PIN there. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, RemoteViews(BUTTONS.associate { SizeF(it.from, HEIGHT) to viewsOf(context, it.from) }))
    }

    private fun viewsOf(context: Context, width: Float) = RemoteViews(context.packageName, R.layout.widget).apply {
        BUTTONS.forEachIndexed { i, b ->
            setViewVisibility(b.id, if (b.from <= width) View.VISIBLE else View.GONE)
            setOnClickPendingIntent(b.id, PendingIntent.getActivity(context, i, b.intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
    }
}

fun canPlaceWidget(context: Context): Boolean = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

/** Android asks the user where to leave it. */
fun placeWidget(context: Context): Boolean = AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, Widget::class.java), null, null)
