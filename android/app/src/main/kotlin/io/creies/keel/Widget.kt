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
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import io.creies.keel.api.TransactionKind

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

private fun viewsOf(context: Context, style: WidgetStyle, width: Float) = lookOf(context, style).apply {
    BUTTONS.forEachIndexed { i, b ->
        setViewVisibility(b.id, if (b.from <= width) View.VISIBLE else View.GONE)
        setOnClickPendingIntent(b.id, PendingIntent.getActivity(context, i, b.intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}

private fun draw(context: Context, manager: AppWidgetManager, ids: IntArray, style: WidgetStyle) =
    manager.updateAppWidget(ids, RemoteViews(BUTTONS.associate { SizeF(it.from, HEIGHT) to viewsOf(context, style, it.from) }))

/** On the home screen: one tap to the form. No amounts, since nobody has typed the PIN there. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        draw(context, manager, ids, (context.applicationContext as KeelApp).keel.device.widgetStyle.value)
}

/** Those already on the home screen change right away. */
fun restyleWidgets(context: Context, style: WidgetStyle) {
    val manager = AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(ComponentName(context, Widget::class.java))
    if (ids.isNotEmpty()) draw(context, manager, ids, style)
}

fun canPlaceWidget(context: Context): Boolean = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

/** Android asks the user where to leave it. */
fun placeWidget(context: Context): Boolean = AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, Widget::class.java), null, null)
