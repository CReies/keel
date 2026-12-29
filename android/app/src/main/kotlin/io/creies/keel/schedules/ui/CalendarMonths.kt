package io.creies.keel.schedules.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.Session

/** The name of the month between its arrows, as big as it fits in one line. */
@Composable
internal fun MonthTitle(month: String, onMove: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Pictures.Previous, tr("Mes anterior")) { onMove(-1) }
        BasicText(
            monthName(month).capital(),
            Modifier.weight(1f).semantics { heading() },
            MaterialTheme.typography.headlineSmall.copy(color = palette.ink, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 27.sp, stepSize = 1.sp),
        )
        IconAction(Pictures.Next, tr("Mes siguiente")) { onMove(1) }
    }
}

/** Asks for the months beside the shown one, for the days they share. If one fails, the shown month is not affected. */
internal suspend fun refreshBeside(session: Session, month: String) {
    for (m in listOf(monthOffset(month, -1), monthOffset(month, 1))) {
        try {
            session.agenda.refreshMonth(m)
            session.agenda.recorded.refresh(m)
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
        }
    }
}
