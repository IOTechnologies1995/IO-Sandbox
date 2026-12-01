package com.example.ui.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.DiagnosticError
import com.example.core.DiagnosticErrorMapper
import com.example.data.ai.AiChatRepository
import com.example.data.ai.SandboxAiModel
import com.example.data.diagnostics.AppTelemetry
import com.example.data.diagnostics.DeviceTelemetry
import com.example.data.diagnostics.DiagnosticsCollector
import com.example.data.diagnostics.FirebaseTelemetry
import com.example.data.diagnostics.NetworkTelemetry
import com.example.data.notes.NotesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ProbeStatus {
    data object Idle : ProbeStatus
    data object Running : ProbeStatus
    data class Passed(val summary: String, val latencyMs: Long) : ProbeStatus
    data class Failed(val error: DiagnosticError) : ProbeStatus
}

data class DiagnosticsUiState(
    val app: AppTelemetry,
    val device: DeviceTelemetry,
    val firebase: FirebaseTelemetry,
    val appCheckProbe: ProbeStatus = ProbeStatus.Idle,
    val firestoreProbe: ProbeStatus = ProbeStatus.Idle,
    val aiLogicProbe: ProbeStatus = ProbeStatus.Idle,
)

class DiagnosticsViewModel(
    private val collector: DiagnosticsCollector,
    private val notesRepository: NotesRepository,
    private val aiRepository: AiChatRepository = AiChatRepository(),
) : ViewModel() {

    val networkTelemetry: StateFlow<NetworkTelemetry> = collector.observeNetworkTelemetry()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = collector.readCurrentNetworkTelemetry(),
        )

    private val _uiState = MutableStateFlow(
        DiagnosticsUiState(
            app = collector.readAppTelemetry(),
            device = collector.readDeviceTelemetry(),
            firebase = collector.readFirebaseTelemetry(),
        ),
    )
    val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

    fun refreshSnapshot() {
        _uiState.update {
            it.copy(
                app = collector.readAppTelemetry(),
                device = collector.readDeviceTelemetry(),
                firebase = collector.readFirebaseTelemetry(),
            )
        }
    }

    fun runAppCheckProbe() {
        if (_uiState.value.appCheckProbe is ProbeStatus.Running) return
        viewModelScope.launch {
            _uiState.update { it.copy(appCheckProbe = ProbeStatus.Running) }
            collector.probeAppCheckToken().fold(
                onSuccess = { res ->
                    _uiState.update {
                        it.copy(
                            appCheckProbe = ProbeStatus.Passed(
                                summary = "Token ${res.tokenPrefix} (exp ${res.expiresAtFormatted})",
                                latencyMs = res.latencyMs,
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            appCheckProbe = ProbeStatus.Failed(
                                DiagnosticErrorMapper.fromAppCheckError(err),
                            ),
                        )
                    }
                },
            )
        }
    }

    fun runFirestoreProbe() {
        if (_uiState.value.firestoreProbe is ProbeStatus.Running) return
        viewModelScope.launch {
            _uiState.update { it.copy(firestoreProbe = ProbeStatus.Running) }
            notesRepository.pingFirestoreServer().fold(
                onSuccess = { latencyMs ->
                    _uiState.update {
                        it.copy(
                            firestoreProbe = ProbeStatus.Passed(
                                summary = "Server read verified on users/{uid}/notes",
                                latencyMs = latencyMs,
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            firestoreProbe = ProbeStatus.Failed(
                                DiagnosticErrorMapper.fromFirestoreError(err),
                            ),
                        )
                    }
                },
            )
        }
    }

    fun runAiLogicProbe() {
        if (_uiState.value.aiLogicProbe is ProbeStatus.Running) return
        viewModelScope.launch {
            _uiState.update { it.copy(aiLogicProbe = ProbeStatus.Running) }
            aiRepository.pingModel(SandboxAiModel.GEMINI_35_FLASH_LITE).fold(
                onSuccess = { res ->
                    _uiState.update {
                        it.copy(
                            aiLogicProbe = ProbeStatus.Passed(
                                summary = "${res.modelId} replied: \"${res.responsePreview}\"",
                                latencyMs = res.latencyMs,
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            aiLogicProbe = ProbeStatus.Failed(
                                DiagnosticErrorMapper.fromAiError(err),
                            ),
                        )
                    }
                },
            )
        }
    }

    fun runAllProbes() {
        refreshSnapshot()
        runAppCheckProbe()
        runFirestoreProbe()
        runAiLogicProbe()
    }
}
