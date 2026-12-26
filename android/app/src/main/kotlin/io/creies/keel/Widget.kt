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
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import io.creies.keel.transactions.domain.TransactionKind

/** The colors of the row of buttons. The first one stands out. */
class Tray(@param:DrawableRes val back: Int, @param:DrawableRes val strong: Int, @param:DrawableRes val plain: Int, @param:ColorRes val onStrong: Int, @param:ColorRes val onPlain: Int)

/** Without a tray, loose circles. */
enum class WidgetStyle(val label: String, val help: String, val tray: Tray?) {
    Keel("Keel", "Los colores de la app", Tray(R.drawable.widget_back, R.drawable.widget_strong, R.drawable.widget_plain, R.color.on_accent, R.color.ink)),
    Circles("Círculos", "Como los iconos de tu celular, con los colores de tu fondo y sin texto", null),
    Phone("Colores del celular", "Una fila con los colores de tu fondo", Tray(R.drawable.widget_phone_back, R.drawable.widget_phone_strong, R.drawable.widget_phone_plain, R.color.phone_back, R.color.phone_front)),
    Black("Negro y rojo", "Igual de día y de noche", Tray(R.drawable.widget_black_back, R.drawable.widget_black_strong, R.drawable.widget_black_plain, R.color.white, R.color.white)),
}

/** A button of the widget and, in dp, how wide the widget has to be for it to fit. */
private class Button(val id: Int, val icon: Int, val label: Int, val from: Float, val intent: (Context) -> Intent)

/** Android picks the largest one that fits: only the width may tell them apart. */
private const val HEIGHT = 40f

/** Between the circles, before each one but the first. */
private val GAPS = listOf(R.id.income_gap, R.id.transfer_gap, R.id.banker_gap)

private val BUTTONS = listOf(
    Button(R.id.expense, R.id.expense_icon, R.id.expense_label, 50f) { recordIntent(it, TransactionKind.Expense) },
    Button(R.id.income, R.id.income_icon, R.id.income_label, 120f) { recordIntent(it, TransactionKind.Income) },
    Button(R.id.transfer, R.id.transfer_icon, R.id.transfer_label, 190f) { recordIntent(it, TransactionKind.Transfer) },
    Button(R.id.banker, R.id.banker_icon, R.id.banker_label, 260f) { Intent(TALK, null, it, MainActivity::class.java) },
)

/** How a style looks, with nothing to tap. */
fun lookOf(context: Context, style: WidgetStyle): RemoteViews {
    val tray = style.tray ?: return RemoteViews(context.packageName, R.layout.widget_circles)
    return RemoteViews(context.packageName, R.layout.widget).apply {
        setInt(android.R.id.background, "setBackgroundResource", tray.back)
        BUTTONS.forEachIndexed { i, b ->
            val ink = if (i == 0) tray.onStrong else tray.onPlain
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
