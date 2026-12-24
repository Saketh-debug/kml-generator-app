package com.sarx.kmlrecorder.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.KmlSerializer
import com.sarx.kmlrecorder.data.RecordingSession
import com.sarx.kmlrecorder.data.SessionRepository
import com.sarx.kmlrecorder.data.TargetsJsonSerializer
import com.sarx.kmlrecorder.export.ExportShareHelper
import com.sarx.kmlrecorder.ui.theme.SignalError
import com.sarx.kmlrecorder.ui.theme.SignalReady
import com.sarx.kmlrecorder.ui.theme.SignalWeak
import com.sarx.kmlrecorder.ui.theme.TextSecondary
import java.util.Locale

private enum class PreviewTab { NONE, KML, JSON }

@Composable
fun ExportShareScreen(
    modifier: Modifier = Modifier,
    session: RecordingSession,
    bundle: ExportBundle,
    onRefreshExports: () -> SessionRepository.SavedFiles?,
    onResumeRecording: () -> Unit,
    onNewSession: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var useGenericMime by remember { mutableStateOf(false) }
    var previewTab by remember { mutableStateOf(PreviewTab.NONE) }

    val saveKmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(KmlSerializer.MIME_TYPE_KML)
    ) { uri ->
        if (uri != null) {
            val res = ExportShareHelper.saveTextToUri(context, uri, bundle.kmlText)
            onMessage(if (res.isSuccess) "Saved ${session.kmlFileName}" else "Save failed: ${res.exceptionOrNull()?.message}")
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(TargetsJsonSerializer.MIME_TYPE)
    ) { uri ->
        if (uri != null) {
            val res = ExportShareHelper.saveTextToUri(context, uri, bundle.targetsJsonText)
            onMessage(if (res.isSuccess) "Saved ${TargetsJsonSerializer.FILE_NAME}" else "Save failed: ${res.exceptionOrNull()?.message}")
        }
    }

    val totalDist = remember(session.points) { GeoMath.totalPathMeters(session.points) }
    val avgAcc = remember(session.points) { GeoMath.averageAccuracyMeters(session.points) }
    val hasPoints = session.points.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Export & Share",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = session.name,
            style = MaterialTheme.typography.titleSmall,
            color = TextSecondary,
            fontFamily = FontFamily.Monospace
        )

        // Summary & Validation Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SummaryStat("Points", "${session.points.size}")
                    SummaryStat("Path", String.format(Locale.US, "%.1f m", totalDist))
                    SummaryStat(
                        "Avg Acc",
                        if (hasPoints) String.format(Locale.US, "±%.1f m", avgAcc) else "—"
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (bundle.validation.isValid) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                        contentDescription = null,
                        tint = if (bundle.validation.isValid) SignalReady else SignalError,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = bundle.validation.message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bundle.validation.isValid) SignalReady else SignalError
                    )
                }

                Text(
                    text = "KML: ${bundle.tunnelEstimate.rawBytes} B raw • ${bundle.tunnelEstimate.compressedBytes} B zlib (~${bundle.tunnelEstimate.chunkCount} MAVLink TUNNEL chunks)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )

                bundle.validation.warnings.forEach { warn ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = SignalWeak,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = warn,
                            style = MaterialTheme.typography.bodySmall,
                            color = SignalWeak
                        )
                    }
                }
            }
        }

        // KML Export Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "KML Waypoints (${session.kmlFileName})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Minimal OGC KML 2.2 (<Placemark><Point> only, lon,lat,0.00)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val file = onRefreshExports()?.kmlFile ?: bundle.kmlFile
                            if (file == null) {
                                onMessage("KML file not ready yet.")
                                return@Button
                            }
                            ExportShareHelper.shareKml(context, file, useGenericMime)
                                .onFailure { onMessage("Share failed: ${it.message}") }
                        },
                        enabled = hasPoints,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share .kml")
                    }
                    OutlinedButton(
                        onClick = { saveKmlLauncher.launch(session.kmlFileName) },
                        enabled = hasPoints,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save As")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Generic MIME type on share", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Enable if an app hides .kml (uses application/octet-stream)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Switch(checked = useGenericMime, onCheckedChange = { useGenericMime = it })
                }
            }
        }

        // JSON Export Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Payload Targets (${TargetsJsonSerializer.FILE_NAME})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Exact record_targets.py format for payload_delivery.py --targets",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val file = onRefreshExports()?.targetsJsonFile ?: bundle.targetsJsonFile
                            if (file == null) {
                                onMessage("JSON file not ready yet.")
                                return@Button
                            }
                            ExportShareHelper.shareTargetsJson(context, file)
                                .onFailure { onMessage("Share failed: ${it.message}") }
                        },
                        enabled = hasPoints,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share JSON")
                    }
                    OutlinedButton(
                        onClick = { saveJsonLauncher.launch(TargetsJsonSerializer.FILE_NAME) },
                        enabled = hasPoints,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save As")
                    }
                }
            }
        }

        // Clipboard Copy Summary
        OutlinedButton(
            onClick = {
                ExportShareHelper.copyCoordinatesSummary(context, session)
                onMessage("Copied coordinates summary to clipboard.")
            },
            enabled = hasPoints,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Copy Coordinates Summary Text")
        }

        // Optional File Preview Toggle
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = previewTab == PreviewTab.KML,
                onClick = { previewTab = if (previewTab == PreviewTab.KML) PreviewTab.NONE else PreviewTab.KML },
                label = { Text("Preview .kml") }
            )
            FilterChip(
                selected = previewTab == PreviewTab.JSON,
                onClick = { previewTab = if (previewTab == PreviewTab.JSON) PreviewTab.NONE else PreviewTab.JSON },
                label = { Text("Preview .json") }
            )
        }

        if (previewTab != PreviewTab.NONE) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (previewTab == PreviewTab.KML) bundle.kmlText else bundle.targetsJsonText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .padding(12.dp)
                        .horizontalScroll(rememberScrollState())
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Navigation buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onResumeRecording,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Resume")
            }
            Button(
                onClick = onNewSession,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("New Session")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}
