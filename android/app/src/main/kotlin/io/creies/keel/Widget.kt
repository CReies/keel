package io.creies.keel

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.creies.keel.core.language.tr
import io.creies.keel.look.domain.WidgetStyle
import io.creies.keel.transactions.domain.TransactionKind

/** A button of the widget and, in dp, how wide the widget has to be for it to fit. */
private class Button(val id: Int, val icon: Int, val label: Int, val name: String, val from: Float, val intent: (Context) -> Intent)

/** Android picks the largest one that fits: only the width may tell them apart. */
private const val HEIGHT = 40f

/** Between the circles, before each one but the first. */
private val GAPS = listOf(R.id.income_gap, R.id.transfer_gap, R.id.banker_gap)

private val BUTTONS = listOf(
    Button(R.id.expense, R.id.expense_icon, R.id.expense_label, tr("Gasto"), 50f) { recordIntent(it, TransactionKind.Expense) },
    Button(R.id.income, R.id.income_icon, R.id.income_label, tr("Ingreso"), 120f) { recordIntent(it, TransactionKind.Income) },
    Button(R.id.transfer, R.id.transfer_icon, R.id.transfer_label, tr("Transferir"), 190f) { recordIntent(it, TransactionKind.Transfer) },
    Button(R.id.banker, R.id.banker_icon, R.id.banker_label, "Banker", 260f) { Intent(TALK, null, it, MainActivity::class.java) },
)

/** How a style looks, with nothing to tap. */
fun lookOf(context: Context, style: WidgetStyle): RemoteViews {
    // The home screen would write them in the language of the phone, and not in the one of Keel.
    val tray = style.tray ?: return RemoteViews(context.packageName, R.layout.widget_circles).apply { BUTTONS.forEach { setContentDescription(it.id, it.name) } }
    return RemoteViews(context.packageName, R.layout.widget).apply {
        setInt(android.R.id.background, "setBackgroundResource", tray.back)
        BUTTONS.forEachIndexed { i, b ->
            val ink = if (i == 0) tray.onStrong else tray.onPlain
            setTextViewText(b.label, b.name)
            setInt(b.id, "setBackgroundResource", if (i == 0) tray.strong else tray.plain)
            // Android looks the color up again when the wallpaper or the night changes it.
            setColor(b.icon, "setColorFilter", ink)
            setColor(b.label, "setTextColor", ink)
        }
    }
}

/** In dp. Each circle takes as much of its part of the row as an icon of the home screen does. */
fun circleOf(size: SizeF, count: Int): Float = minOf(size.height, if (count == 1) size.width else size.width / count * 0.75f)

private fun viewsOf(context: Context, style: WidgetStyle, size: SizeF) = lookOf(context, style).apply {
    val count = BUTTONS.count { it.from <= size.width }.coerceAtLeast(1)
    BUTTONS.forEachIndexed { i, b ->
        val shown = if (i < count) View.VISIBLE else View.GONE
        setViewVisibility(b.id, shown)
        if (style.tray == null) {
            GAPS.getOrNull(i - 1)?.let { setViewVisibility(it, shown) }
            val side = circleOf(size, count)
            setViewLayoutWidth(b.id, side, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(b.id, side, TypedValue.COMPLEX_UNIT_DIP)
        }
        setOnClickPendingIntent(b.id, PendingIntent.getActivity(context, i, b.intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}

/** For the sizes the home screen says it has, upright and on its side. Until it says them, for any. */
private fun draw(context: Context, manager: AppWidgetManager, id: Int, style: WidgetStyle) {
    val sizes = manager.getAppWidgetOptions(id).getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java).orEmpty()
    manager.updateAppWidget(id, RemoteViews(sizes.distinct().take(8).ifEmpty { BUTTONS.map { SizeF(it.from, HEIGHT) } }.associateWith { viewsOf(context, style, it) }))
}

private val Context.widgetStyle get() = (applicationContext as KeelApp).device.widgetStyle.value

/** On the home screen: one tap to the form. No amounts, since nobody has typed the PIN there. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { draw(context, manager, it, context.widgetStyle) }

    /** It was made larger or smaller. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = draw(context, manager, id, context.widgetStyle)
}

/** Those already on the home screen change right away. */
fun restyleWidgets(context: Context, style: WidgetStyle) {
    val manager = AppWidgetManager.getInstance(context)
    manager.getAppWidgetIds(ComponentName(context, Widget::class.java)).forEach { draw(context, manager, it, style) }
}

fun canPlaceWidget(context: Context): Boolean = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

/** Android asks the user where to leave it. */
fun placeWidget(context: Context): Boolean = AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, Widget::class.java), null, null)
