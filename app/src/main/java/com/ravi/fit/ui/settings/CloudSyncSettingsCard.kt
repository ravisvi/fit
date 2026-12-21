package com.ravi.fit.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.sync.CLOUD_SYNC_UNAVAILABLE_MESSAGE
import com.ravi.fit.data.sync.DEFAULT_SIGNED_IN_ACCOUNT_LABEL
import com.ravi.fit.data.sync.SyncState

private val CloudCardPadding = 16.dp
private val CloudCardInnerSpacing = 12.dp
private val CloudCompactSpacing = 4.dp
private val CloudInlineSpacing = 8.dp
private val CloudTouchTargetMinHeight = 48.dp
private val CloudHairlineWidth = 1.dp
private val CloudCornerRadius = 16.dp
private const val CLOUD_FLEX_WEIGHT = 1f
private const val JUST_NOW_WINDOW_MILLIS = 60_000L

/**
 * Hairline-bordered collapsible Settings card presenting optional Firebase Google Sign-In and
 * offline-first Firestore cloud backup controls.
 *
 * Degrades cleanly to a single-line unavailable status when Firebase config or the runtime
 * OAuth web client ID is absent (such as CI builds without `google-services.json`).
 *
 * @param cloudSync Current [CloudSyncUiState] snapshot from [SettingsViewModel].
 * @param onSignInWithGoogle Callback launching Google Sign-In via Credential Manager.
 * @param onSyncNow Callback triggering an immediate bidirectional Firestore sync pass.
 * @param onSignOut Callback signing out of Firebase without wiping local Room data.
 * @param modifier Optional [Modifier] applied to the card container.
 * @param clockMillis Clock provider used to format relative `"Synced just now"` labels.
 */
@Composable
fun CloudSyncSettingsCard(
    cloudSync: CloudSyncUiState,
    onSignInWithGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    clockMillis: () -> Long = System::currentTimeMillis,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cloud_sync_settings_card"),
        shape = RoundedCornerShape(CloudCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(CloudHairlineWidth, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(CloudCardPadding),
            verticalArrangement = Arrangement.spacedBy(CloudCardInnerSpacing),
        ) {
            if (!cloudSync.isAvailable) {
                UnavailableCloudSyncRow()
            } else {
                CloudSyncHeaderRow(
                    cloudSync = cloudSync,
                    expanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    clockMillis = clockMillis,
                )
                if (expanded) {
                    CloudSyncBodyContent(
                        cloudSync = cloudSync,
                        onSignInWithGoogle = onSignInWithGoogle,
                        onSyncNow = onSyncNow,
                        onSignOut = onSignOut,
                        clockMillis = clockMillis,
                    )
                }
            }
        }
    }
}

/**
 * Full Cloud Sync drill-down sheet content rendered inside the Connections modal bottom sheet.
 *
 * @param cloudSync Current [CloudSyncUiState] snapshot.
 * @param onSignInWithGoogle Callback launching Google Sign-In via Credential Manager.
 * @param onSyncNow Callback triggering an immediate bidirectional Firestore sync pass.
 * @param onSignOut Callback signing out of Firebase without wiping local Room data.
 * @param clockMillis Clock provider used to format relative `"Synced just now"` labels.
 * @param modifier Optional [Modifier] applied to the root column.
 */
@Composable
fun CloudSyncSheetContent(
    cloudSync: CloudSyncUiState,
    onSignInWithGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    clockMillis: () -> Long = System::currentTimeMillis,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CloudCardInnerSpacing),
    ) {
        Text(
            text = "Cloud Sync",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!cloudSync.isAvailable) {
            Text(
                text = CLOUD_SYNC_UNAVAILABLE_MESSAGE,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("cloud_sync_unavailable_label"),
            )
        } else {
            if (cloudSync.isSignedIn) {
                val account = cloudSync.accountLabel ?: DEFAULT_SIGNED_IN_ACCOUNT_LABEL
                Text(
                    text = "Signed in as $account",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("cloud_sync_summary_label"),
                )
            }
            CloudSyncBodyContent(
                cloudSync = cloudSync,
                onSignInWithGoogle = onSignInWithGoogle,
                onSyncNow = onSyncNow,
                onSignOut = onSignOut,
                clockMillis = clockMillis,
            )
        }
    }
}

@Composable
private fun CloudSyncBodyContent(
    cloudSync: CloudSyncUiState,
    onSignInWithGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    clockMillis: () -> Long,
) {
    if (cloudSync.isSignedIn) {
        SignedInCloudSyncBody(
            cloudSync = cloudSync,
            onSyncNow = onSyncNow,
            onSignOut = onSignOut,
            clockMillis = clockMillis,
        )
    } else {
        SignedOutCloudSyncBody(
            cloudSync = cloudSync,
            onSignInWithGoogle = onSignInWithGoogle,
        )
    }
}

@Composable
private fun UnavailableCloudSyncRow() {
    Column(verticalArrangement = Arrangement.spacedBy(CloudCompactSpacing)) {
        Text(
            text = "Cloud Sync",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = CLOUD_SYNC_UNAVAILABLE_MESSAGE,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("cloud_sync_unavailable_label"),
        )
    }
}

@Composable
private fun CloudSyncHeaderRow(
    cloudSync: CloudSyncUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    clockMillis: () -> Long,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CloudInlineSpacing),
    ) {
        Column(
            modifier = Modifier.weight(CLOUD_FLEX_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CloudCompactSpacing),
        ) {
            Text(
                text = "Cloud Sync",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (cloudSync.isSignedIn) {
                    val account = cloudSync.accountLabel ?: DEFAULT_SIGNED_IN_ACCOUNT_LABEL
                    "$account • ${formatSyncStateLabel(cloudSync.syncState, clockMillis())}"
                } else {
                    "Not signed in"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("cloud_sync_summary_label"),
            )
        }
        TextButton(
            onClick = onToggleExpanded,
            modifier = Modifier
                .defaultMinSize(minHeight = CloudTouchTargetMinHeight)
                .testTag("toggle_cloud_sync_button"),
        ) {
            Text(text = if (expanded) "Hide" else "Manage")
        }
    }
}

@Composable
private fun SignedOutCloudSyncBody(
    cloudSync: CloudSyncUiState,
    onSignInWithGoogle: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CloudCardInnerSpacing)) {
        Text(
            text = "Back up workouts & settings automatically across devices. API keys stay on this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!cloudSync.statusMessage.isNullOrBlank()) {
            Text(
                text = cloudSync.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("cloud_sync_status_message"),
            )
        }
        Button(
            onClick = onSignInWithGoogle,
            enabled = !cloudSync.isSigningIn,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = CloudTouchTargetMinHeight)
                .testTag("cloud_sync_sign_in_button"),
        ) {
            Text(text = if (cloudSync.isSigningIn) "Signing in…" else "Sign in with Google")
        }
    }
}

@Composable
private fun SignedInCloudSyncBody(
    cloudSync: CloudSyncUiState,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    clockMillis: () -> Long,
) {
    val isSyncing = cloudSync.syncState is SyncState.Syncing
    val stateLabel = formatSyncStateLabel(cloudSync.syncState, clockMillis())
    val stateColor = if (cloudSync.syncState is SyncState.Error) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(verticalArrangement = Arrangement.spacedBy(CloudCardInnerSpacing)) {
        Text(
            text = stateLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = stateColor,
            modifier = Modifier.testTag("cloud_sync_state_label"),
        )
        if (!cloudSync.statusMessage.isNullOrBlank()) {
            Text(
                text = cloudSync.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("cloud_sync_status_message"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CloudInlineSpacing),
        ) {
            Button(
                onClick = onSyncNow,
                enabled = !isSyncing,
                modifier = Modifier
                    .weight(CLOUD_FLEX_WEIGHT)
                    .defaultMinSize(minHeight = CloudTouchTargetMinHeight)
                    .testTag("cloud_sync_now_button"),
            ) {
                Text(text = if (isSyncing) "Syncing…" else "Sync Now")
            }
            OutlinedButton(
                onClick = onSignOut,
                enabled = !isSyncing,
                modifier = Modifier
                    .weight(CLOUD_FLEX_WEIGHT)
                    .defaultMinSize(minHeight = CloudTouchTargetMinHeight)
                    .testTag("cloud_sync_sign_out_button"),
            ) {
                Text(text = "Sign Out")
            }
        }
    }
}

/**
 * Formats [syncState] into a short, readable label suitable for compact Settings rows.
 *
 * @param syncState Active [SyncState] reported by the sync engine.
 * @param nowEpochMillis Current UTC epoch time in milliseconds.
 */
internal fun formatSyncStateLabel(
    syncState: SyncState,
    nowEpochMillis: Long,
): String = when (syncState) {
    SyncState.SignedOut -> "Signed out"
    is SyncState.Idle -> {
        val last = syncState.lastSyncedAtEpochMillis
        if (last != null && nowEpochMillis - last < JUST_NOW_WINDOW_MILLIS) {
            "Synced just now"
        } else {
            "Idle"
        }
    }
    SyncState.Syncing -> "Syncing…"
    is SyncState.Synced -> {
        if (nowEpochMillis - syncState.syncedAtEpochMillis < JUST_NOW_WINDOW_MILLIS) {
            "Synced just now"
        } else {
            "Synced"
        }
    }
    is SyncState.Error -> syncState.message
}
