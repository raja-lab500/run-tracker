package com.example.runtracker.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.runtracker.core.MapStyle
import com.example.runtracker.ui.theme.RtColors

/** Small layers button for a map corner. Opens the map look chooser. */
@Composable
fun MapStyleButton(current: MapStyle, onPick: (MapStyle) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .background(RtColors.Card.copy(alpha = 0.9f), RoundedCornerShape(10.dp))
            .clickable { open = true },
    ) {
        Icon(
            imageVector = Icons.Filled.Layers,
            contentDescription = "Map style: ${current.label}",
            tint = RtColors.TextPrimary,
            modifier = Modifier.size(22.dp),
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
            title = { Text("Map style") },
            text = {
                MapStylePicker(
                    current = current,
                    onPick = {
                        onPick(it)
                        open = false
                    },
                )
            },
        )
    }
}

/** The four map looks as a list of choices. Used by the map button and the Settings screen. */
@Composable
fun MapStylePicker(current: MapStyle, onPick: (MapStyle) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MapStyle.entries.forEach { s ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(s) }
                    .padding(vertical = 4.dp),
            ) {
                RadioButton(selected = s == current, onClick = { onPick(s) })
                Text(
                    text = s.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = RtColors.TextPrimary,
                )
            }
        }
    }
}
