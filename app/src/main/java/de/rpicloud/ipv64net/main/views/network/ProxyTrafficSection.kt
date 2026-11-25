package de.rpicloud.ipv64net.main.views.network

import de.rpicloud.ipv64net.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.rpicloud.ipv64net.helper.formatBytes
import de.rpicloud.ipv64net.main.views.FormDropdown
import de.rpicloud.ipv64net.main.views.common.ExpandableListGroup
import de.rpicloud.ipv64net.ui.theme.chartPalette
import de.sr.ipv64.IPv64Exception
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RANGES = listOf("24 h" to 24, "7 d" to 168)

/**
 * Proxy64 "Requests and traffic": eine Gruppe für alle Proxy-Nodes (Auswahl bei mehreren), gestapelte Anfragen je
 * Stunde und Download/Upload. Lädt nur im aufgeklappten Zustand; ein Fehler bleibt in dieser Gruppe ([refresh] lädt neu).
 */
@Composable
internal fun ProxyTrafficGroup(nodeIds: List<String>, refresh: Int) {
    val ctx = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(true) }
    var rangeIdx by rememberSaveable { mutableIntStateOf(0) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val nodeId = picked?.takeIf { it in nodeIds } ?: nodeIds.firstOrNull() ?: return
    var points by remember(nodeId) { mutableStateOf<List<ProxyStats.Point>?>(null) }
    var error by remember(nodeId) { mutableStateOf<String?>(null) }

    LaunchedEffect(nodeId, expanded, rangeIdx, refresh) {
        if (!expanded) return@LaunchedEffect
        val hours = RANGES[rangeIdx].second
        val node = nodeOf(ctx, nodeId)
        if (node == null) { error = ctx.getString(R.string.net_node_no_access); return@LaunchedEffect }
        try {
            points = ProxyStats.series(ProxyStats.parseRows(node.proxy.stats(hours = hours)), hours)
            error = null
        } catch (e: IPv64Exception) {
            error = localNodeError(e).second
        }
    }

    ExpandableListGroup(
        title = stringResource(R.string.net_pt_title), expanded = expanded, onToggle = { expanded = !expanded }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Always shown: with one node it still names the node the chart belongs to
            FormDropdown(
                label = stringResource(R.string.net_node), value = nodeId, options = nodeIds,
                labelOf = { LocalNodeStore.name(ctx, it) ?: it }, onSelect = { picked = it }
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                RANGES.forEachIndexed { i, (label, _) ->
                    SegmentedButton(
                        selected = rangeIdx == i, onClick = { rangeIdx = i },
                        shape = SegmentedButtonDefaults.itemShape(i, RANGES.size)
                    ) { Text(label) }
                }
            }
            val pts = points
            when {
                error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                pts == null -> Text(stringResource(R.string.net_loading), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                pts.all { it.requests == 0.0 && it.blocked == 0.0 && it.bytes == 0.0 && it.up == 0.0 } ->
                    Text(stringResource(R.string.net_pt_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> ProxyTrafficCharts(pts)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProxyTrafficCharts(pts: List<ProxyStats.Point>) {
    val palette = chartPalette()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.labelSmall
    val fmt = remember(pts.size) { localeFormat(if (pts.size <= 24) "jm" else "dMMjm") }
    // Eine Auswahl für beide Diagramme
    var selected by remember(pts) { mutableStateOf<Int?>(null) }
    val sel = selected?.takeIf { it in pts.indices }?.let { pts[it] }
    val head = sel?.let { fmt.format(Date(it.time)) + " · " }.orEmpty()
    val answered = stringResource(R.string.net_pt_answered)
    val rejected = stringResource(R.string.net_pt_rejected)
    val requestSeries = listOf(
        Triple(answered, palette.categorical(0), ProxyStats.Point::ok), Triple("4xx", palette.baseline.copy(alpha = 0.6f), ProxyStats.Point::c4),
        Triple("5xx", palette.categorical(3), ProxyStats.Point::err), Triple(rejected, palette.categorical(7), ProxyStats.Point::blocked),
        Triple("Honeypot", palette.categorical(6), ProxyStats.Point::decoy)
    ).filter { (name, _, v) -> name == answered || name == rejected || pts.any { v(it) > 0 } }
    val down = palette.categorical(2)
    val up = palette.categorical(5)
    val pick = Modifier.pointerInput(pts) {
        detectTapGestures { pos -> val i = (pos.x / size.width * pts.size).toInt().coerceIn(0, pts.size - 1); selected = if (selected == i) null else i }
    }.pointerInput(pts) {
        detectHorizontalDragGestures { c, _ -> selected = (c.position.x / size.width * pts.size).toInt().coerceIn(0, pts.size - 1) }
    }

    Text(
        sel?.let { s -> head + requestSeries.joinToString(" · ") { (n, _, v) -> "$n ${v(s).toLong()}" } + " · ${stringResource(R.string.net_pt_total)} ${s.requests.toLong()}" }
            ?: stringResource(R.string.net_pt_touch),
        style = small, color = if (sel == null) muted else MaterialTheme.colorScheme.onSurface, minLines = 2, maxLines = 3
    )
    Canvas(Modifier.fillMaxWidth().height(120.dp).then(pick)) {
        val n = pts.size
        val max = pts.maxOf { p -> requestSeries.sumOf { (_, _, v) -> v(p) } }.coerceAtLeast(1.0)
        drawLine(palette.baseline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        val slot = size.width / n
        val barW = (slot - 1.dp.toPx()).coerceAtLeast(1f)
        pts.forEachIndexed { i, p ->
            var y = size.height
            val dim = if (sel != null && sel !== p) 0.4f else 1f
            requestSeries.forEach { (_, color, v) ->
                val h = (v(p) / max * size.height).toFloat()
                if (h > 0f) drawRect(color.copy(alpha = color.alpha * dim), Offset(i * slot + (slot - barW) / 2f, y - h), Size(barW, h))
                y -= h
            }
        }
    }
    Legend(requestSeries.map { it.first to it.second })

    Text(
        sel?.let { head + stringResource(R.string.net_pt_dl_ul, it.bytes.toLong().formatBytes(), it.up.toLong().formatBytes()) } ?: stringResource(R.string.net_pt_touch),
        style = small, color = if (sel == null) muted else MaterialTheme.colorScheme.onSurface, minLines = 1, maxLines = 2
    )
    Canvas(Modifier.fillMaxWidth().height(100.dp).then(pick)) {
        val n = pts.size
        val max = pts.maxOf { maxOf(it.bytes, it.up) }.coerceAtLeast(1.0)
        drawLine(palette.baseline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        fun x(i: Int) = size.width * (i + 0.5f) / n
        fun line(color: Color, dashed: Boolean, v: (ProxyStats.Point) -> Double) {
            val path = Path()
            pts.forEachIndexed { i, p ->
                val y = size.height * (1f - (v(p) / max).toFloat())
                if (i == 0) path.moveTo(x(i), y) else path.lineTo(x(i), y)
            }
            drawPath(path, color, style = Stroke(2.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        }
        selected?.takeIf { it in pts.indices }?.let { drawLine(palette.baseline, Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
        line(down, false) { it.bytes }
        line(up, true) { it.up }
    }
    Legend(listOf(stringResource(R.string.net_pt_download) to down, stringResource(R.string.net_pt_upload) to up))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(fmt.format(Date(pts.first().time)), style = small, color = muted)
        Text(stringResource(R.string.net_pt_max, pts.maxOf { maxOf(it.bytes, it.up) }.toLong().formatBytes()), style = small, color = muted)
        Text(fmt.format(Date(pts.last().time)), style = small, color = muted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(items: List<Pair<String, Color>>) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { (name, c) -> Text(name, style = MaterialTheme.typography.labelSmall, color = c) }
    }
