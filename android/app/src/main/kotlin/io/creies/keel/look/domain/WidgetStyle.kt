package io.creies.keel.look.domain

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import io.creies.keel.R
import io.creies.keel.core.language.tr

/** The colors of the row of buttons. The first one stands out. */
class Tray(@param:DrawableRes val back: Int, @param:DrawableRes val strong: Int, @param:DrawableRes val plain: Int, @param:ColorRes val onStrong: Int, @param:ColorRes val onPlain: Int)

/** Without a tray, loose circles. */
enum class WidgetStyle(val label: String, val help: String, val tray: Tray?) {
    Keel("Keel", tr("Los colores de la app"), Tray(R.drawable.widget_back, R.drawable.widget_strong, R.drawable.widget_plain, R.color.on_accent, R.color.ink)),
    Circles(tr("Círculos"), tr("Como los iconos de tu celular, con los colores de tu fondo y sin texto"), null),
    Phone(tr("Colores del celular"), tr("Una fila con los colores de tu fondo"), Tray(R.drawable.widget_phone_back, R.drawable.widget_phone_strong, R.drawable.widget_phone_plain, R.color.phone_back, R.color.phone_front)),
    Black(tr("Negro y rojo"), tr("Igual de día y de noche"), Tray(R.drawable.widget_black_back, R.drawable.widget_black_strong, R.drawable.widget_black_plain, R.color.white, R.color.white)),
}
