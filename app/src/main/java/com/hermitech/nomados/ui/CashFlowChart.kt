package com.hermitech.nomados.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import com.hermitech.nomados.domain.Money
import com.hermitech.nomados.domain.MonthFlow
import java.time.format.TextStyle
import java.util.Locale

/**
 * Income (green) and spending (blue) side by side for each month, oldest on the left.
 * The whole chart is one accessible element that reads out every month's numbers.
 */
@Composable
fun CashFlowChart(flows: List<MonthFlow>, currency: String) {
    if (flows.isEmpty()) return
    val max = flows.maxOf { maxOf(it.incomeMinor, it.expenseMinor) }.coerceAtLeast(1L)
    val spoken = flows.joinToString("; ") {
        "${it.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}: in ${Money.formatWhole(it.incomeMinor, currency)}, out ${Money.formatWhole(it.expenseMinor, currency)}"
    }
    Canvas(
        Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Income and spending by month. $spoken" }
    ) {
        val slot = size.width / flows.size
        val bar = (slot * 0.32f).coerceAtMost(28.dp.toPx())
        val gap = 3.dp.toPx()
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        flows.forEachIndexed { i, f ->
            val center = slot * i + slot / 2f
            val inH = size.height * f.incomeMinor / max
            val outH = size.height * f.expenseMinor / max
            drawRoundRect(Good, Offset(center - bar - gap / 2, size.height - inH), Size(bar, inH), radius)
            drawRoundRect(Accent, Offset(center + gap / 2, size.height - outH), Size(bar, outH), radius)
        }
        drawLine(PanelHigh, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
    }
    Row(Modifier.fillMaxWidth()) {
        flows.forEach {
            Text(
                it.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendDot(Good, "In")
        LegendDot(Accent, "Out")
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Muted, fontSize = 11.sp)
    }
}
