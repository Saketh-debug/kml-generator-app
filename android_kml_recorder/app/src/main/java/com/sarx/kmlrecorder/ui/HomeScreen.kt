package com.sarx.kmlrecorder.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.KmlSerializer
import com.sarx.kmlrecorder.data.RecordingSession
import com.sarx.kmlrecorder.data.RecordingSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val SESSION_TIME_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm")

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    uiState: UiState,
    onSessionNameChange: (String) -> Unit,
    onSettingsChange: ((RecordingSettings) -> RecordingSettings) -> Unit,
    onStartNewSession: () -> Unit,
    onResumeSession: (RecordingSession) -> Unit,
    onExportSession: (RecordingSession) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<RecordingSession?>(null) }
    val sanitizedPreview = KmlSerializer.sanitizeFileBaseName(uiState.sessionNameDraft) + ".kml"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GpsFixed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
                Column {
                    Text(
                        text = "SARX Field Recorder",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Offline GNSS → Clean KML & staged_targets.json",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // New Session card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "New Recording Session",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = uiState.sessionNameDraft,
                        onValueChange = onSessionNameChange,
                        label = { Text("Session name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = {
                            Text(
                                text = "Output file: $sanitizedPreview",
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    )

                    Button(
                        onClick = onStartNewSession,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Start Recording",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Quick GPS settings card
        item {
            val s = uiState.settings
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "GNSS Capture Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Samples averaged per point", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${s.samplesPerPoint} fixes",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = s.samplesPerPoint.toFloat(),
                        onValueChange = { v ->
                            onSettingsChange { it.copy(samplesPerPoint = v.roundToInt().coerceIn(1, 10)) }
                        },
                        valueRange = 1f..10f,
                        steps = 8
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Max accuracy warning", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "±${String.format(Locale.US, "%.1f", s.maxAccuracyMeters)} m",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Slider(
                        value = s.maxAccuracyMeters,
                        onValueChange = { v ->
                            onSettingsChange { it.copy(maxAccuracyMeters = (v * 2f).roundToInt() / 2f) }
                        },
                        valueRange = 2f..15f
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Drop outlier fixes", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Ignore stray jumps when ≥ 4 fixes collected",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = s.dropOutliers,
                            onCheckedChange = { checked ->
                                onSettingsChange { it.copy(dropOutliers = checked) }
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Capture beep", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Play short tone when a point finishes saving",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = s.audioBeepEnabled,
                            onCheckedChange = { checked ->
                                onSettingsChange { it.copy(audioBeepEnabled = checked) }
                            }
                        )
                    }
                }
            }
        }

        // Saved / resumable sessions
        if (uiState.savedSessions.isNotEmpty()) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Icon(
                        Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Saved Sessions (${uiState.savedSessions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            items(uiState.savedSessions, key = { it.id }) { session ->
                SessionHistoryCard(
                    session = session,
                    onResume = { onResumeSession(session) },
                    onExport = { onExportSession(session) },
                    onDelete = { pendingDelete = session }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    pendingDelete?.let { session ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete session?") },
            text = {
                Text("Delete \"${session.name}\" (${session.points.size} points) from this device?")
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteSession(session.id)
                    pendingDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SessionHistoryCard(
    session: RecordingSession,
    onResume: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = remember(session.updatedAtMs) {
        Instant.ofEpochMilli(session.updatedAtMs)
            .atZone(ZoneId.systemDefault())
            .format(SESSION_TIME_FORMAT)
    }
    val totalDist = remember(session.points) { GeoMath.totalPathMeters(session.points) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onResume)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append("${session.points.size} pts")
                        if (session.points.size >= 2) {
                            append(String.format(Locale.US, " • %.0f m", totalDist))
                        }
                        append(" • $dateLabel")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (session.isFinished) "Finished" else "In progress",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (session.isFinished) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onResume) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
            }
            IconButton(onClick = onExport) {
                Icon(Icons.Rounded.Share, contentDescription = "Export & Share")
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                )
            }
        }
    }
}
