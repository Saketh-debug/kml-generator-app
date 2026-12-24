package com.sarx.kmlrecorder

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sarx.kmlrecorder.ui.AppScreen
import com.sarx.kmlrecorder.ui.ExportShareScreen
import com.sarx.kmlrecorder.ui.HomeScreen
import com.sarx.kmlrecorder.ui.PointListScreen
import com.sarx.kmlrecorder.ui.RecorderScreen
import com.sarx.kmlrecorder.ui.RecorderViewModel
import com.sarx.kmlrecorder.ui.UiEvent
import com.sarx.kmlrecorder.ui.theme.SarxKmlRecorderTheme

class MainActivity : ComponentActivity() {
    private val viewModel: RecorderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SarxKmlRecorderTheme {
                val context = LocalContext.current
                val haptics = LocalHapticFeedback.current
                val snackbarHostState = remember { SnackbarHostState() }
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val gpsSnapshot by viewModel.gpsSnapshot.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { result ->
                    val fineGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
                    viewModel.onPermissionResult(fineGranted)
                }

                LaunchedEffect(Unit) {
                    viewModel.events.collect { event ->
                        when (event) {
                            UiEvent.PointCapturedHaptic -> {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            is UiEvent.Message -> {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val res = snackbarHostState.showSnackbar(
                                    message = event.text,
                                    actionLabel = if (event.isUndoAvailable) "Restore" else null,
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed && event.isUndoAvailable) {
                                    viewModel.restoreLastRemovedPoint()
                                }
                            }
                        }
                    }
                }

                BackHandler(enabled = uiState.screen != AppScreen.HOME) {
                    when (uiState.screen) {
                        AppScreen.POINT_LIST -> viewModel.navigateTo(AppScreen.RECORDER)
                        AppScreen.EXPORT -> viewModel.navigateTo(AppScreen.RECORDER)
                        AppScreen.RECORDER -> viewModel.navigateTo(AppScreen.HOME)
                        AppScreen.HOME -> Unit
                    }
                }

                val requestLocationPermission = {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }

                val openAppSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                }

                val openLocationSettings: () -> Unit = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { innerPadding ->
                    when (uiState.screen) {
                        AppScreen.HOME -> HomeScreen(
                            modifier = Modifier.padding(innerPadding),
                            uiState = uiState,
                            onSessionNameChange = viewModel::updateSessionNameDraft,
                            onSettingsChange = viewModel::updateSettings,
                            onStartNewSession = {
                                viewModel.startNewSession()
                                if (!gpsSnapshot.hasPermission) {
                                    requestLocationPermission()
                                }
                            },
                            onResumeSession = { session ->
                                viewModel.openSession(session, goToExport = false)
                                if (!gpsSnapshot.hasPermission) {
                                    requestLocationPermission()
                                }
                            },
                            onExportSession = { session ->
                                viewModel.openSession(session, goToExport = true)
                            },
                            onDeleteSession = viewModel::deleteSession
                        )

                        AppScreen.RECORDER -> {
                            val session = uiState.activeSession
                            if (session != null) {
                                RecorderScreen(
                                    modifier = Modifier.padding(innerPadding),
                                    session = session,
                                    gps = gpsSnapshot,
                                    settings = uiState.settings,
                                    captureProgress = uiState.captureProgress,
                                    onBackHome = { viewModel.navigateTo(AppScreen.HOME) },
                                    onRecordPoint = viewModel::recordPoint,
                                    onCancelCapture = viewModel::cancelCapture,
                                    onUndoLast = viewModel::undoLastPoint,
                                    onOpenList = { viewModel.navigateTo(AppScreen.POINT_LIST) },
                                    onFinishAndExport = { viewModel.navigateTo(AppScreen.EXPORT) },
                                    onRequestPermission = requestLocationPermission,
                                    onOpenAppSettings = openAppSettings,
                                    onOpenLocationSettings = openLocationSettings
                                )
                            }
                        }

                        AppScreen.POINT_LIST -> {
                            val session = uiState.activeSession
                            if (session != null) {
                                PointListScreen(
                                    modifier = Modifier.padding(innerPadding),
                                    session = session,
                                    onBack = { viewModel.navigateTo(AppScreen.RECORDER) },
                                    onRenamePoint = viewModel::renamePoint,
                                    onDeletePoint = viewModel::deletePoint,
                                    onMovePoint = viewModel::movePoint,
                                    onRenumberAll = viewModel::renumberPointsSequentially
                                )
                            }
                        }

                        AppScreen.EXPORT -> {
                            val session = uiState.activeSession
                            if (session != null) {
                                ExportShareScreen(
                                    modifier = Modifier.padding(innerPadding),
                                    session = session,
                                    bundle = uiState.exportBundle,
                                    onRefreshExports = viewModel::refreshExports,
                                    onResumeRecording = { viewModel.navigateTo(AppScreen.RECORDER) },
                                    onNewSession = { viewModel.navigateTo(AppScreen.HOME) },
                                    onMessage = viewModel::showMessage
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshGpsState()
    }
}
