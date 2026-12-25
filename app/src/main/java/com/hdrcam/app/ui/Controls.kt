package com.hdrcam.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 12.dp), color = Accent, style = MaterialTheme.typography.titleMedium)

@Composable
fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
        }
    }
}

@Composable
fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

/** Keeps a local value while dragging and saves once on release. */
@Composable
fun SettingSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float>,
                  format: (Float) -> String = { it.roundToInt().toString() }, onDone: (Float) -> Unit) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Column {
        Text("$title: ${format(local)}", style = MaterialTheme.typography.labelLarge)
        Slider(local, { local = it }, valueRange = range, onValueChangeFinished = { onDone(local) })
    }
}
