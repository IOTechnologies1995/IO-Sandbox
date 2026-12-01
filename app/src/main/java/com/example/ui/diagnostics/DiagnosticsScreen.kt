package com.example.ui.diagnostics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.CyberPanelCard
import com.example.ui.components.DiagnosticErrorCard
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.components.TelemetryRow
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusHealthy
import com.example.ui.theme.StatusWarning

@Composable
fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val network by viewModel.networkTelemetry.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header Action Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.diag_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "IO TechTronix Infrastructure Inspector",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.refreshSnapshot() },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.testTag("refresh_telemetry_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.diag_refresh),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refresh", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Live Infrastructure Health Probes Card
        item {
            CyberPanelCard(accentBorder = true) {
                SectionHeader(
                    icon = Icons.Filled.Speed,
                    title = stringResource(R.string.diag_section_probes),
                )
                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = { viewModel.runAllProbes() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_all_probes_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.diag_run_all_probes))
                }

                Spacer(modifier = Modifier.height(12.dp))

                ProbeItemRow(
                    title = "Firebase App Check Attestation",
                    buttonLabel = stringResource(R.string.diag_probe_app_check),
                    status = state.appCheckProbe,
                    testTag = "probe_app_check_button",
                    onRun = { viewModel.runAppCheckProbe() },
                )
                Spacer(modifier = Modifier.height(10.dp))
                ProbeItemRow(
                    title = "Cloud Firestore Server Round-Trip",
                    buttonLabel = stringResource(R.string.diag_probe_firestore),
                    status = state.firestoreProbe,
                    testTag = "probe_firestore_button",
                    onRun = { viewModel.runFirestoreProbe() },
                )
                Spacer(modifier = Modifier.height(10.dp))
                ProbeItemRow(
                    title = "Firebase AI Logic (${state.firebase.preferredAiModel})",
                    buttonLabel = stringResource(R.string.diag_probe_ai),
                    status = state.aiLogicProbe,
                    testTag = "probe_ai_logic_button",
                    onRun = { viewModel.runAiLogicProbe() },
                )
            }
        }

        // Network Connectivity Card
        item {
            CyberPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(
                        icon = if (network.isConnected) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                        title = stringResource(R.string.diag_section_network),
                    )
                    StatusPill(
                        label = if (network.isConnected) "ONLINE" else "OFFLINE",
                        tone = if (network.isConnected) StatusTone.HEALTHY else StatusTone.ERROR,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TelemetryRow(
                    label = "Connectivity",
                    value = if (network.isConnected) "Connected" else "Disconnected",
                    valueColor = if (network.isConnected) StatusHealthy else StatusError,
                )
                TelemetryRow(
                    label = "Transport",
                    value = network.transportType,
                )
                TelemetryRow(
                    label = "Validated Internet",
                    value = if (network.isValidated) "Yes (Verified)" else "No / Unvalidated",
                    valueColor = if (network.isValidated) StatusHealthy else StatusWarning,
                )
                TelemetryRow(
                    label = "Metered Connection",
                    value = if (network.isMetered) "Metered" else "Unmetered",
                    showDivider = false,
                )
            }
        }

        // Firebase Infrastructure Card
        item {
            CyberPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(
                        icon = Icons.Filled.Cloud,
                        title = stringResource(R.string.diag_section_firebase),
                    )
                    StatusPill(
                        label = if (state.firebase.isInitialized) "INITIALIZED" else "NOT INIT",
                        tone = if (state.firebase.isInitialized) StatusTone.HEALTHY else StatusTone.ERROR,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TelemetryRow(
                    label = "FirebaseApp Status",
                    value = if (state.firebase.isInitialized) {
                        "Initialized (${state.firebase.appCount} app)"
                    } else {
                        "Not Initialized"
                    },
                    valueColor = if (state.firebase.isInitialized) StatusHealthy else StatusError,
                )
                TelemetryRow(
                    label = "Project ID",
                    value = state.firebase.projectId,
                )
                TelemetryRow(
                    label = "Firestore DB ID",
                    value = state.firebase.firestoreDatabaseId,
                )
                TelemetryRow(
                    label = "Auth Session",
                    value = state.firebase.authStatus,
                    valueColor = if (state.firebase.authUid != null) StatusHealthy else StatusWarning,
                )
                if (!state.firebase.authEmail.isNullOrBlank()) {
                    TelemetryRow(
                        label = "Signed-In Email",
                        value = state.firebase.authEmail!!,
                    )
                }
                TelemetryRow(
                    label = "App Check Provider",
                    value = state.firebase.appCheck.providerName,
                    valueColor = if (state.firebase.appCheck.configured) StatusHealthy else StatusError,
                )
                TelemetryRow(
                    label = "App Check Detail",
                    value = state.firebase.appCheck.statusDetail,
                )
                TelemetryRow(
                    label = "Preferred AI Model",
                    value = state.firebase.preferredAiModel,
                    showDivider = false,
                )
            }
        }

        // Android & Hardware Card
        item {
            CyberPanelCard {
                SectionHeader(
                    icon = Icons.Filled.DeveloperBoard,
                    title = stringResource(R.string.diag_section_device),
                )
                Spacer(modifier = Modifier.height(8.dp))
                TelemetryRow(
                    label = "Android Version",
                    value = "Android ${state.device.androidVersion} (API ${state.device.apiLevel})",
                )
                TelemetryRow(
                    label = "Device Model",
                    value = "${state.device.manufacturer} ${state.device.model}",
                )
                TelemetryRow(
                    label = "Security Patch",
                    value = state.device.securityPatch,
                )
                TelemetryRow(
                    label = "Primary CPU ABI",
                    value = state.device.primaryAbi,
                    showDivider = false,
                )
            }
        }

        // Application Build Card
        item {
            CyberPanelCard {
                SectionHeader(
                    icon = Icons.Filled.Info,
                    title = stringResource(R.string.diag_section_app),
                )
                Spacer(modifier = Modifier.height(8.dp))
                TelemetryRow(
                    label = "Application",
                    value = state.app.appName,
                )
                TelemetryRow(
                    label = "Developer",
                    value = state.app.developer,
                    valueColor = MaterialTheme.colorScheme.primary,
                )
                TelemetryRow(
                    label = "App Version",
                    value = "${state.app.versionName} (Build ${state.app.versionCode})",
                )
                TelemetryRow(
                    label = "Build Variant",
                    value = state.app.buildType,
                )
                TelemetryRow(
                    label = "Application ID",
                    value = state.app.applicationId,
                    showDivider = false,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ProbeItemRow(
    title: String,
    buttonLabel: String,
    status: ProbeStatus,
    testTag: String,
    onRun: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    when (status) {
                        is ProbeStatus.Idle -> {
                            Text(
                                text = "Not yet tested",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is ProbeStatus.Running -> {
                            Text(
                                text = "Probing live backend…",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarning,
                            )
                        }
                        is ProbeStatus.Passed -> {
                            Text(
                                text = "${status.summary} (${status.latencyMs} ms)",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusHealthy,
                            )
                        }
                        is ProbeStatus.Failed -> {
                            Text(
                                text = status.error.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusError,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onRun,
                    enabled = status !is ProbeStatus.Running,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag(testTag),
                ) {
                    if (status is ProbeStatus.Running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Text(buttonLabel, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (status is ProbeStatus.Failed) {
                Spacer(modifier = Modifier.height(10.dp))
                DiagnosticErrorCard(
                    error = status.error,
                    onRetry = onRun,
                )
            }
        }
    }
}
