package com.example.runtracker.alarm

import android.app.NotificationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.runtracker.R
import com.example.runtracker.data.Repository
import com.example.runtracker.data.AlarmEntity
import com.example.runtracker.ui.theme.RunTrackerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Full screen alarm screen shown over the lock screen. */
class AlarmRingActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
        setContent {
            RunTrackerTheme {
                var alarm by remember { mutableStateOf<AlarmEntity?>(null) }
                var done by remember { mutableStateOf(false) }
                LaunchedEffect(id) {
                    alarm = withContext(Dispatchers.IO) { Repository(this@AlarmRingActivity).alarm(id) }
                }
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val a = alarm
                        Text(
                            text = a?.let { String.format(Locale.US, "%02d:%02d", it.hour, it.minute) } ?: "--:--",
                            fontSize = 64.sp,
                            fontWeight = FontWeight.Light,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = a?.label?.ifBlank { getString(R.string.alarm_default_label) } ?: getString(R.string.alarm_default_label),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 18.sp,
                        )
                        Spacer(Modifier.height(48.dp))
                        if (!done) {
                            Button(
                                onClick = { done = true; act(id, snooze = false) },
                                modifier = Modifier.fillMaxWidth(0.8f).height(56.dp).semantics { contentDescription = getString(R.string.alarm_dismiss) },
                            ) { Text(getString(R.string.alarm_dismiss)) }
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(
                                onClick = { done = true; act(id, snooze = true) },
                                modifier = Modifier.fillMaxWidth(0.8f).height(56.dp).semantics { contentDescription = getString(R.string.alarm_snooze) },
                            ) { Text(getString(R.string.alarm_snooze)) }
                        }
                    }
                }
            }
        }
    }

    private fun act(id: Int, snooze: Boolean) {
        getSystemService(NotificationManager::class.java)?.cancel(7000 + id)
        val appCtx = applicationContext
        scope.launch {
            try {
                val repo = Repository(appCtx)
                val a = repo.alarm(id)
                if (a != null) {
                    if (snooze) AlarmScheduler.scheduleSnooze(appCtx, a)
                    else if (a.daysMask == 0) repo.saveAlarm(a.copy(enabled = false))
                }
            } finally {
                withContext(Dispatchers.Main) { finish() }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

}
