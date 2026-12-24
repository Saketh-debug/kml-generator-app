package com.sarx.kmlrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.RecordedPoint
import com.sarx.kmlrecorder.data.RecordingSession
import com.sarx.kmlrecorder.ui.theme.AccentBlue
import com.sarx.kmlrecorder.ui.theme.SignalReady
import com.sarx.kmlrecorder.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun PointListScreen(
    modifier: Modifier = Modifier,
    session: RecordingSession,
    onBack: () -> Unit,
    onRenamePoint: (index: Int, newName: String) -> Unit,
    onDeletePoint: (index: Int) -> Unit,
    onMovePoint: (fromIndex: Int, toIndex: Int) -> Unit,
    onRenumberAll: () -> Unit
) {
    val distances = remember(session.points) { GeoMath.segmentDistancesFromPrevious(session.points) }
    val totalPath = remember(session.points) { GeoMath.totalPathMeters(session.points) }

    var renameTarget by remember { mutableStateOf<Pair<Int, RecordedPoint>?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Pair<Int, RecordedPoint>?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Recorded Points (${session.points.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (session.points.size >= 2) {
                    Text(
                        text = String.format(Locale.US, "Total path: %.1f m", totalPath),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            if (session.points.isNotEmpty()) {
                TextButton(onClick = onRenumberAll) {
                    Icon(Icons.Rounded.FormatListNumbered, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Renumber")
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (session.points.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No points recorded yet.\nGo back and tap RECORD POINT outdoors.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(session.points, key = { idx, pt -> "${pt.timestampMs}_${pt.id}_$idx" }) { index, pt ->
                    val distFromPrev = distances.getOrNull(index)
                    val prevId = if (index > 0) session.points[index - 1].id else null

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${pt.id}  ${pt.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentBlue,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onMovePoint(index, index - 1) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onMovePoint(index, index + 1) },
                                    enabled = index < session.points.lastIndex,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        renameText = pt.name
                                        renameTarget = index to pt
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Rename", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { deleteTarget = index to pt },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Delete",
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Text(
                                text = String.format(Locale.US, "%.7f, %.7f", pt.lat, pt.lon),
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium
                            )

                            Text(
                                text = buildString {
                                    append(String.format(Locale.US, "±%.1f m • %d fixes", pt.accuracyMeters, pt.samplesAveraged))
                                    if (pt.satellitesUsed > 0) {
                                        append(" • ${pt.satellitesUsed} sats")
                                    }
                                    if (distFromPrev != null && prevId != null) {
                                        append(String.format(Locale.US, " • +%.1f m from #%d", distFromPrev, prevId))
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (distFromPrev != null) SignalReady.copy(alpha = 0.9f) else TextSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { (index, pt) ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Point #${pt.id}") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("KML Placemark name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenamePoint(index, renameText)
                    renameTarget = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    deleteTarget?.let { (index, pt) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${pt.name}?") },
            text = { Text("Remove point #${pt.id} from this session?") },
            confirmButton = {
                TextButton(onClick = {
                    onDeletePoint(index)
                    deleteTarget = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
