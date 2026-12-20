package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

val CardShape = RoundedCornerShape(16.dp)

@Composable
fun KCard(modifier: Modifier = Modifier, tint: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val k = LocalKitchen.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = if (tint) k.accentSoft else k.card,
        border = BorderStroke(1.dp, if (tint) k.accent.copy(alpha = 0.35f) else k.line),
    ) { Column(Modifier.padding(16.dp), content = content) }
}

/** Numbered section heading, like the website's shopping-list sections. */
@Composable
fun SectionHeading(n: Int, label: String) {
    val k = LocalKitchen.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)) {
        Box(Modifier.size(24.dp).background(k.accent, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", style = MaterialTheme.typography.labelMedium, color = k.onAccent)
        }
        Text(label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
fun ProgressRow(done: Int, total: Int, onReset: (() -> Unit)?) {
    val k = LocalKitchen.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else done.toFloat() / total },
            modifier = Modifier.weight(1f), color = k.done, trackColor = k.track, drawStopIndicator = {},
        )
        Text("$done of $total", style = MaterialTheme.typography.labelMedium, color = k.muted, modifier = Modifier.padding(start = 12.dp))
        if (onReset != null) TextButton(onClick = onReset, enabled = done > 0) { Text("Reset") }
    }
}

/** A labelled dropdown that looks like a field. */
@Composable
fun <T> Picker(label: String, value: String, options: List<T>, text: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    val k = LocalKitchen.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, k.line), colors = ButtonDefaults.outlinedButtonColors(containerColor = k.card, contentColor = k.fg),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = k.muted)
                Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = k.card) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { open = false; onPick(o) }) }
        }
    }
}

/** The "already on your list" question: merge amounts, add anyway or skip. */
@Composable
fun DupCard(p: DupPrompt) {
    KCard(tint = true) {
        Text(p.text, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            if (p.canMerge) Button(onClick = p.merge) { Text("Merge amounts", maxLines = 1) }
            OutlinedButton(onClick = p.addAnyway) { Text("Add anyway", maxLines = 1) }
            if (p.canMerge) TextButton(onClick = p.skip) { Text("Skip") } else Button(onClick = p.skip) { Text("Skip") }
        }
    }
}
