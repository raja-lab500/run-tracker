package com.example.runtracker.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.runtracker.core.CrashReporter
import com.example.runtracker.data.AppSettings
import com.example.runtracker.ui.theme.RunTrackerTheme

class MainActivity : ComponentActivity() {
    private var pendingCrash: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Read before any screen code runs, so a crash in the app itself still gets shown here next launch.
        pendingCrash = CrashReporter.pending(this)
        setContent {
            var crash by remember { mutableStateOf(pendingCrash) }
            val report = crash
            if (report != null) {
                RunTrackerTheme(accent = Color(AppSettings.ACCENTS[0])) {
                    CrashReportScreen(report = report, onContinue = {
                        CrashReporter.clear(this)
                        crash = null
                    })
                }
                return@setContent
            }
            val vm: AppVm = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val safeAccent = settings.accent.coerceIn(0, AppSettings.ACCENTS.lastIndex)
            RunTrackerTheme(accent = Color(AppSettings.ACCENTS[safeAccent])) {
                AppRoot(vm)
            }
        }
    }
}
