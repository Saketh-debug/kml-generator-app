package com.sarx.kmlrecorder.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import com.sarx.kmlrecorder.data.CaptureProgress
import com.sarx.kmlrecorder.data.GpsSnapshot
import com.sarx.kmlrecorder.data.KmlSerializer
import com.sarx.kmlrecorder.data.RecordedPoint
import com.sarx.kmlrecorder.data.RecordingSession
import com.sarx.kmlrecorder.data.RecordingSettings
import com.sarx.kmlrecorder.data.SessionRepository
import com.sarx.kmlrecorder.data.ValidationResult
import com.sarx.kmlrecorder.location.OfflineGnssTracker
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class AppScreen {
    HOME,
    RECORDER,
    POINT_LIST,
    EXPORT
}

data class ExportBundle(
    val kmlFile: File? = null,
    val targetsJsonFile: File? = null,
    val kmlText: String = "",
    val targetsJsonText: String = "",
    val validation: ValidationResult = ValidationResult(true, "No points yet"),
    val tunnelEstimate: KmlSerializer.TunnelEstimate = KmlSerializer.TunnelEstimate(0, 0, 0)
)

data class UiState(
    val screen: AppScreen = AppScreen.HOME,
    val settings: RecordingSettings = RecordingSettings(),
    val sessionNameDraft: String = RecordingSession.defaultSessionName(),
    val activeSession: RecordingSession? = null,
    val savedSessions: List<RecordingSession> = emptyList(),
    val captureProgress: CaptureProgress = CaptureProgress(),
    val lastRemovedPoint: RecordedPoint? = null,
    val exportBundle: ExportBundle = ExportBundle()
)

sealed interface UiEvent {
    data class Message(val text: String, val isUndoAvailable: Boolean = false) : UiEvent
    data object PointCapturedHaptic : UiEvent
}

class RecorderViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SessionRepository(application)
    val gnssTracker = OfflineGnssTracker(application)

    val gpsSnapshot: StateFlow<GpsSnapshot> = gnssTracker.snapshot

    private val _uiState = MutableStateFlow(
        UiState(
            settings = repository.loadSettings(),
            savedSessions = repository.listSessions()
        )
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var toneGenerator: ToneGenerator? = null

    init {
        gnssTracker.refreshPermissionAndProviderState()
    }

    fun refreshGpsState() {
        gnssTracker.refreshPermissionAndProviderState()
    }

    fun onPermissionResult(granted: Boolean) {
        gnssTracker.refreshPermissionAndProviderState()
        if (granted && (_uiState.value.screen == AppScreen.RECORDER)) {
            gnssTracker.start()
        }
    }

    fun updateSessionNameDraft(name: String) {
        _uiState.update { it.copy(sessionNameDraft = name) }
    }

    fun updateSettings(transform: (RecordingSettings) -> RecordingSettings) {
        val updated = transform(_uiState.value.settings)
        repository.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun startNewSession() {
        val draftName = _uiState.value.sessionNameDraft.trim()
            .ifBlank { RecordingSession.defaultSessionName() }
        val session = RecordingSession(name = draftName)
        val saved = repository.saveSession(session)
        _uiState.update {
            it.copy(
                activeSession = session,
                screen = AppScreen.RECORDER,
                savedSessions = repository.listSessions(),
                lastRemovedPoint = null,
                exportBundle = buildExportBundle(saved)
            )
        }
        gnssTracker.start()
    }

    fun openSession(session: RecordingSession, goToExport: Boolean = false) {
        val saved = repository.saveSession(session)
        val targetScreen = if (goToExport) AppScreen.EXPORT else AppScreen.RECORDER
        _uiState.update {
            it.copy(
                activeSession = session,
                screen = targetScreen,
                lastRemovedPoint = null,
                exportBundle = buildExportBundle(saved)
            )
        }
        if (targetScreen == AppScreen.RECORDER) {
            gnssTracker.start()
        } else {
            gnssTracker.stop()
        }
    }

    fun deleteSession(sessionId: String) {
        repository.deleteSession(sessionId)
        _uiState.update { state ->
            val updatedActive = if (state.activeSession?.id == sessionId) null else state.activeSession
            state.copy(
                activeSession = updatedActive,
                savedSessions = repository.listSessions()
            )
        }
    }

    fun navigateTo(screen: AppScreen) {
        if (screen == AppScreen.EXPORT) {
            val active = _uiState.value.activeSession ?: return
            val finished = active.copy(isFinished = true, updatedAtMs = System.currentTimeMillis())
            val saved = repository.saveSession(finished)
            gnssTracker.stop()
            _uiState.update {
                it.copy(
                    activeSession = finished,
                    savedSessions = repository.listSessions(),
                    screen = AppScreen.EXPORT,
                    exportBundle = buildExportBundle(saved)
                )
            }
            return
        }

        if (screen == AppScreen.RECORDER) {
            gnssTracker.start()
        } else if (screen == AppScreen.HOME) {
            gnssTracker.stop()
            _uiState.update {
                it.copy(
                    sessionNameDraft = RecordingSession.defaultSessionName(),
                    savedSessions = repository.listSessions(),
                    screen = AppScreen.HOME
                )
            }
            return
        }

        _uiState.update { it.copy(screen = screen) }
    }

    fun recordPoint() {
        val state = _uiState.value
        val session = state.activeSession ?: return
        if (state.captureProgress.isCapturing) return

        val snap = gpsSnapshot.value
        if (!snap.hasPermission) {
            _events.tryEmit(UiEvent.Message("Location permission is required to record points."))
            return
        }
        if (!snap.isGpsProviderEnabled) {
            _events.tryEmit(UiEvent.Message("GPS is turned off. Enable Location services first."))
            return
        }
        if (!snap.hasFix || (snap.lat == 0.0 && snap.lon == 0.0)) {
            _events.tryEmit(UiEvent.Message("No GPS fix yet — move to open sky and wait for satellites."))
            return
        }

        val targetSamples = state.settings.samplesPerPoint.coerceIn(1, 20)
        _uiState.update {
            it.copy(captureProgress = CaptureProgress(isCapturing = true, collected = 0, target = targetSamples))
        }

        gnssTracker.beginAveragedCapture(
            sampleCount = targetSamples,
            dropOutliers = state.settings.dropOutliers,
            onProgress = { collected, target ->
                _uiState.update {
                    it.copy(captureProgress = CaptureProgress(isCapturing = true, collected = collected, target = target))
                }
            },
            onComplete = { averaged ->
                _uiState.update { it.copy(captureProgress = CaptureProgress()) }
                if (averaged == null) {
                    _events.tryEmit(UiEvent.Message("Could not capture a valid GPS fix."))
                    return@beginAveragedCapture
                }
                val currentSession = _uiState.value.activeSession ?: return@beginAveragedCapture
                val nextId = (currentSession.points.maxOfOrNull { it.id } ?: 0) + 1
                val newPoint = RecordedPoint(
                    id = nextId,
                    name = "WP$nextId",
                    lat = averaged.lat,
                    lon = averaged.lon,
                    accuracyMeters = averaged.accuracyMeters,
                    samplesAveraged = averaged.samplesUsed,
                    timestampMs = System.currentTimeMillis(),
                    satellitesUsed = averaged.satellitesUsed
                )
                val updatedSession = currentSession.copy(
                    points = currentSession.points + newPoint,
                    updatedAtMs = System.currentTimeMillis(),
                    isFinished = false
                )
                persistAndUpdate(updatedSession)
                _events.tryEmit(UiEvent.PointCapturedHaptic)
                if (_uiState.value.settings.audioBeepEnabled) {
                    playCaptureBeep()
                }
                val warnSuffix = if (averaged.accuracyMeters > _uiState.value.settings.maxAccuracyMeters) {
                    " (weak accuracy)"
                } else {
                    ""
                }
                _events.tryEmit(
                    UiEvent.Message(
                        "Saved ${newPoint.name} (±${"%.1f".format(averaged.accuracyMeters)} m, ${averaged.samplesUsed} fixes)$warnSuffix"
                    )
                )
            }
        )
    }

    fun cancelCapture() {
        gnssTracker.cancelCapture()
        _uiState.update { it.copy(captureProgress = CaptureProgress()) }
    }

    fun undoLastPoint() {
        val session = _uiState.value.activeSession ?: return
        if (session.points.isEmpty()) {
            _events.tryEmit(UiEvent.Message("No points to undo."))
            return
        }
        val removed = session.points.last()
        val updated = session.copy(
            points = session.points.dropLast(1),
            updatedAtMs = System.currentTimeMillis()
        )
        persistAndUpdate(updated, lastRemoved = removed)
        _events.tryEmit(UiEvent.Message("Removed ${removed.name}.", isUndoAvailable = true))
    }

    fun restoreLastRemovedPoint() {
        val state = _uiState.value
        val session = state.activeSession ?: return
        val removed = state.lastRemovedPoint ?: return
        val updated = session.copy(
            points = session.points + removed,
            updatedAtMs = System.currentTimeMillis()
        )
        persistAndUpdate(updated, lastRemoved = null)
        _events.tryEmit(UiEvent.Message("Restored ${removed.name}."))
    }

    fun renamePoint(index: Int, newName: String) {
        val session = _uiState.value.activeSession ?: return
        if (index !in session.points.indices) return
        val trimmed = newName.trim().ifBlank { "WP${session.points[index].id}" }
        val updatedPoints = session.points.toMutableList().apply {
            this[index] = this[index].copy(name = trimmed)
        }
        persistAndUpdate(session.copy(points = updatedPoints, updatedAtMs = System.currentTimeMillis()))
    }

    fun deletePoint(index: Int) {
        val session = _uiState.value.activeSession ?: return
        if (index !in session.points.indices) return
        val removed = session.points[index]
        val updatedPoints = session.points.toMutableList().apply { removeAt(index) }
        persistAndUpdate(
            session.copy(points = updatedPoints, updatedAtMs = System.currentTimeMillis()),
            lastRemoved = removed
        )
        _events.tryEmit(UiEvent.Message("Deleted ${removed.name}.", isUndoAvailable = true))
    }

    fun movePoint(fromIndex: Int, toIndex: Int) {
        val session = _uiState.value.activeSession ?: return
        if (fromIndex !in session.points.indices || toIndex !in session.points.indices || fromIndex == toIndex) return
        val list = session.points.toMutableList()
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        persistAndUpdate(session.copy(points = list, updatedAtMs = System.currentTimeMillis()))
    }

    fun renumberPointsSequentially() {
        val session = _uiState.value.activeSession ?: return
        val renumbered = session.points.mapIndexed { idx, pt ->
            val newId = idx + 1
            val defaultName = if (pt.name.matches(Regex("^WP\\d+$"))) "WP$newId" else pt.name
            pt.copy(id = newId, name = defaultName)
        }
        persistAndUpdate(session.copy(points = renumbered, updatedAtMs = System.currentTimeMillis()))
        _events.tryEmit(UiEvent.Message("Renumbered ${renumbered.size} point(s) 1..${renumbered.size}."))
    }

    fun refreshExports(): SessionRepository.SavedFiles? {
        val session = _uiState.value.activeSession ?: return null
        val saved = repository.prepareExports(session)
        _uiState.update { it.copy(exportBundle = buildExportBundle(saved)) }
        return saved
    }

    fun showMessage(text: String) {
        _events.tryEmit(UiEvent.Message(text))
    }

    private fun persistAndUpdate(
        session: RecordingSession,
        lastRemoved: RecordedPoint? = _uiState.value.lastRemovedPoint
    ) {
        val saved = repository.saveSession(session)
        _uiState.update {
            it.copy(
                activeSession = session,
                savedSessions = repository.listSessions(),
                lastRemovedPoint = lastRemoved,
                exportBundle = buildExportBundle(saved)
            )
        }
    }

    private fun buildExportBundle(saved: SessionRepository.SavedFiles): ExportBundle {
        val validation = KmlSerializer.validate(saved.kmlText)
        val tunnelEstimate = KmlSerializer.estimateTunnelTransfer(saved.kmlText)
        return ExportBundle(
            kmlFile = saved.kmlFile,
            targetsJsonFile = saved.targetsJsonFile,
            kmlText = saved.kmlText,
            targetsJsonText = saved.targetsJsonText,
            validation = validation,
            tunnelEstimate = tunnelEstimate
        )
    }

    private fun playCaptureBeep() {
        runCatching {
            val tg = toneGenerator ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75).also {
                toneGenerator = it
            }
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        }
    }

    override fun onCleared() {
        gnssTracker.stop()
        runCatching { toneGenerator?.release() }
        toneGenerator = null
        super.onCleared()
    }
}
