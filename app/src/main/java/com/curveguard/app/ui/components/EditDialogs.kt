package com.curveguard.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.SubjectEntity

@Composable
fun EditSubjectDialog(
    subject: SubjectEntity,
    onDismiss: () -> Unit,
    onSave: (name: String, code: String, colorHex: Long) -> Unit
) {
    var name by remember { mutableStateOf(subject.name) }
    var code by remember { mutableStateOf(subject.code) }
    var selectedColor by remember { mutableLongStateOf(subject.colorHex) }
    val palette = listOf(0xFF22D3EE, 0xFFF59E0B, 0xFF34D399, 0xFFA78BFA, 0xFFFB7185, 0xFF60A5FA)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Course Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Accent Color:", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    palette.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedColor == hex) 3.dp else 0.dp,
                                    color = Color.White,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onSave(name.trim(), code.trim(), selectedColor) },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditChapterDialog(
    chapter: ChapterEntity,
    onDismiss: () -> Unit,
    onSave: (ChapterEntity) -> Unit
) {
    var title by remember { mutableStateOf(chapter.title) }
    var unitName by remember { mutableStateOf(chapter.unitName) }
    var unitOrderText by remember { mutableStateOf(chapter.unitOrder.toString()) }
    var weightageText by remember { mutableStateOf(chapter.weightageScore.toString()) }
    var hoursText by remember { mutableStateOf(chapter.estimatedHours.toString()) }
    var difficulty by remember { mutableIntStateOf(chapter.difficulty) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Chapter Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Chapter Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = unitName,
                        onValueChange = { unitName = it },
                        label = { Text("Unit Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = unitOrderText,
                        onValueChange = { unitOrderText = it.filter(Char::isDigit) },
                        label = { Text("Ch #") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightageText,
                        onValueChange = { weightageText = it.filter(Char::isDigit) },
                        label = { Text("Weight %") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = hoursText,
                        onValueChange = { hoursText = it },
                        label = { Text("Est Hrs") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "Easy", 2 to "Med", 3 to "Hard").forEach { (d, lbl) ->
                        AssistChip(
                            onClick = { difficulty = d },
                            label = { Text(if (difficulty == d) "✓ $lbl" else lbl) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val order = unitOrderText.toIntOrNull()?.coerceAtLeast(1) ?: chapter.unitOrder
                    val weight = weightageText.toIntOrNull()?.coerceIn(10, 100) ?: chapter.weightageScore
                    val hours = hoursText.toFloatOrNull()?.coerceIn(0.5f, 10.0f) ?: chapter.estimatedHours
                    if (title.isNotBlank()) {
                        onSave(
                            chapter.copy(
                                title = title.trim(),
                                unitName = unitName.trim().ifBlank { "Unit $order" },
                                unitOrder = order,
                                weightageScore = weight,
                                estimatedHours = hours,
                                difficulty = difficulty
                            )
                        )
                    }
                },
                enabled = title.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
