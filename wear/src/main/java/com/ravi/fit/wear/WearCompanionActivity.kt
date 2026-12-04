package com.ravi.fit.wear

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ravi.fit.wear.ui.WearStrengthScreen
import com.ravi.fit.wear.ui.WearStrengthViewModel

/**
 * Wear OS launcher activity hosting [WearStrengthScreen] for wrist rest timers, live heart rate,
 * active gym calories, and elapsed workout time on Pixel Watch 3.
 */
class WearCompanionActivity : ComponentActivity() {

    /**
     * Mounts [WearStrengthScreen] backed by [WearStrengthViewModel].
     *
     * @param savedInstanceState Previously saved instance state bundle, or `null` on cold launch.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: WearStrengthViewModel = viewModel(
                factory = WearStrengthViewModel.factory(applicationContext),
            )
            val uiState by vm.uiState.collectAsState()
            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = { vm.refreshSensorPermissionAndStart() },
            )
            WearStrengthScreen(
                state = uiState,
                onStartTimer = vm::startRestTimer,
                onAdd15Seconds = { vm.addTimerSeconds() },
                onSkipTimer = vm::skipTimer,
                onStartStandalone = vm::startStandaloneWorkout,
                onStopStandalone = vm::stopStandaloneWorkout,
                onRequestSensorPermission = {
                    permissionLauncher.launch(Manifest.permission.BODY_SENSORS)
                },
            )
        }
    }
}
