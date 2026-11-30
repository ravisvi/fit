package com.ravi.fit.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/**
 * Minimal Wear OS companion activity allowing the athlete to grant `BODY_SENSORS` once and inspect
 * strength-only live Heart Rate streaming status on Pixel Watch 3.
 */
class WearCompanionActivity : ComponentActivity() {

    /**
     * Mounts the compact dark Wear companion status screen wired to [WearHrRuntime].
     *
     * @param savedInstanceState Previously saved instance state bundle, or `null` on cold launch.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = WearHrRuntime.obtainManager(applicationContext)
        setContent {
            val status by manager.statusFlow.collectAsState()
            var hasSensorPermission by remember { mutableStateOf(hasBodySensorsPermission()) }
            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = { granted ->
                    hasSensorPermission = granted
                    if (granted) {
                        manager.retryActiveLeaseRegistration()
                    }
                },
            )
            MaterialTheme(colorScheme = darkColorScheme()) {
                WearStrengthHrStatusScreen(
                    status = status,
                    hasSensorPermission = hasSensorPermission,
                    onRequestSensorPermission = {
                        permissionLauncher.launch(Manifest.permission.BODY_SENSORS)
                    },
                )
            }
        }
    }

    /**
     * Checks whether Android `BODY_SENSORS` permission has been granted on this watch.
     */
    private fun hasBodySensorsPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.BODY_SENSORS) ==
            PackageManager.PERMISSION_GRANTED
}

/**
 * Compact dark watch screen surfacing `BODY_SENSORS` permission readiness and active strength HR state.
 *
 * @param status Current [WearHrStreamStatus] emitted by [StrengthHeartRateLeaseManager].
 * @param hasSensorPermission `true` when `BODY_SENSORS` permission is granted.
 * @param onRequestSensorPermission Callback requesting `BODY_SENSORS` runtime permission.
 */
@Composable
private fun WearStrengthHrStatusScreen(
    status: WearHrStreamStatus,
    hasSensorPermission: Boolean,
    onRequestSensorPermission: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(WatchScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(WatchItemSpacing, Alignment.CenterVertically),
    ) {
        Text(
            text = "SimplyFit Strength HR",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (!hasSensorPermission) {
            Text(
                text = "Allow sensor access to stream HR during phone strength lifts.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.LightGray,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onRequestSensorPermission) {
                Text(text = "Allow HR")
            }
        } else {
            val headline = when {
                status.isStreaming && status.lastBpm != null -> "♥ ${status.lastBpm} bpm"
                status.isStreaming -> "Streaming to phone…"
                else -> "Standby (Strength Only)"
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                color = if (status.isStreaming) ActiveHrColor else Color.LightGray,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Fitbit handles all runs.",
                style = MaterialTheme.typography.labelSmall,
                color = Color.Gray,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val WatchScreenPadding = 16.dp
private val WatchItemSpacing = 8.dp
private val ActiveHrColor = Color(0xFFFB7185)
