package com.gaadiadda.college.gatekeeper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import com.gaadiadda.college.gatekeeper.ui.GatekeeperDashboardScreen
import com.gaadiadda.college.gatekeeper.ui.GatekeeperScreenModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var model by remember { mutableStateOf(GatekeeperScreenModel()) }
            GatekeeperDashboardScreen(
                model = model,
                onModeSelected = { mode: GateMode -> model = model.copy(mode = mode, uiState = GateUiState.IDLE) },
                onTriggerSimulatedScan = {
                    model = model.copy(
                        uiState = GateUiState.CONFIRM_PHYSICAL,
                        selectedPlate = "MH12 SIM 0001",
                        studentSummary = "Simulated Student (RFID standby mode)",
                    )
                },
                onConfirmPhysicalPlate = {
                    model = model.copy(
                        uiState = GateUiState.PROVISIONAL_ENTRY,
                        decisionLabel = "SIMULATED ONLY",
                        reasonCode = "HARDWARE_STANDBY",
                    )
                },
                onResetNextScan = {
                    model = model.copy(
                        uiState = GateUiState.IDLE,
                        selectedPlate = null,
                        studentSummary = null,
                        decisionLabel = null,
                        reasonCode = null,
                    )
                },
            )
        }
    }
}
