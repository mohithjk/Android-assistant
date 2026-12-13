package com.mohithjk.momoai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohithjk.momoai.data.RoutineStep
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RoutinesRemindersScreen(vm: MomoViewModel) {
    val routines by vm.routines.collectAsState()
    val reminders by vm.reminders.collectAsState()
    val notes by vm.notes.collectAsState()

    var newRoutineName by remember { mutableStateOf("") }
    var newRemText by remember { mutableStateOf("") }
    var newRemTime by remember { mutableStateOf("in 5 minutes") }
    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteBody by remember { mutableStateOf("") }

    val timeFmt = remember { SimpleDateFormat("hh:mm a · dd MMM", Locale.getDefault()) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MomoColors.Canvas)
            .padding(16.dp),
    ) {
        item {
            Text("ROUTINES // PHONE AUTOMATIONS", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Violet)
            Text("Automated Routines", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary)
        }

        // Create Routine quick form
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newRoutineName,
                    onValueChange = { newRoutineName = it },
                    placeholder = { Text("New routine name (e.g. Morning)", fontSize = 12.sp, color = MomoColors.InkMuted) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        if (newRoutineName.isNotBlank()) {
                            vm.createRoutine(
                                name = newRoutineName,
                                stepTool = "control_cat",
                                stepArgsJson = """{"behavior":"dance"}""",
                                stepLabel = "Dance & greet",
                            )
                            newRoutineName = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MomoColors.Violet, contentColor = MomoColors.Canvas),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        items(routines, key = { it.id }) { routine ->
            val steps = remember(routine.stepsJson) { RoutineStep.listFromJson(routine.stepsJson) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MomoColors.Card)
                    .border(1.dp, MomoColors.Rule, RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(routine.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = MomoColors.InkPrimary)
                        Text(routine.triggerDetail, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.InkSecondary)
                    }
                    IconButton(onClick = { vm.runRoutine(routine.name) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Run Routine", tint = MomoColors.Mint)
                    }
                    Switch(
                        checked = routine.enabled,
                        onCheckedChange = { vm.toggleRoutine(routine.id, it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = MomoColors.Canvas, checkedTrackColor = MomoColors.Violet),
                    )
                    IconButton(onClick = { vm.deleteRoutine(routine.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MomoColors.InkMuted)
                    }
                }
                steps.forEach { st ->
                    Text(
                        "• ${st.label.ifBlank { st.tool }}",
                        fontSize = 12.sp,
                        color = MomoColors.InkSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        // Reminders Section
        item {
            Spacer(Modifier.height(8.dp))
            Text("ALARMS & WORKMANAGER // REMINDERS", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Violet)
            Text("Scheduled Reminders", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newRemText,
                    onValueChange = { newRemText = it },
                    placeholder = { Text("Remind me to...", fontSize = 12.sp, color = MomoColors.InkMuted) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newRemTime,
                        onValueChange = { newRemTime = it },
                        placeholder = { Text("in 5 minutes / at 7 pm", fontSize = 12.sp, color = MomoColors.InkMuted) },
                        singleLine = true,
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (newRemText.isNotBlank()) {
                                vm.addReminder(newRemText, newRemTime.ifBlank { "in 5 minutes" })
                                newRemText = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MomoColors.Mint, contentColor = MomoColors.Canvas),
                    ) {
                        Text("Schedule")
                    }
                }
            }
        }

        items(reminders, key = { it.id }) { rem ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MomoColors.Card)
                    .border(1.dp, MomoColors.Rule, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        rem.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (rem.done) MomoColors.InkMuted else MomoColors.InkPrimary,
                    )
                    Text(
                        text = if (rem.done) "Done · ${rem.dueLabel}" else "Due ${timeFmt.format(Date(rem.dueAtMillis))}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (rem.done) MomoColors.InkMuted else MomoColors.Amber,
                    )
                }
                IconButton(onClick = { vm.deleteReminder(rem.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Reminder", tint = MomoColors.InkMuted)
                }
            }
        }

        // Notes Section
        item {
            Spacer(Modifier.height(8.dp))
            Text("LOCAL ROOM MEMORY // NOTES", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.Violet)
            Text("Saved Notes", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newNoteTitle,
                    onValueChange = { newNoteTitle = it },
                    placeholder = { Text("Note title", fontSize = 12.sp, color = MomoColors.InkMuted) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newNoteBody,
                        onValueChange = { newNoteBody = it },
                        placeholder = { Text("Note content...", fontSize = 12.sp, color = MomoColors.InkMuted) },
                        singleLine = true,
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (newNoteTitle.isNotBlank() || newNoteBody.isNotBlank()) {
                                vm.addNote(newNoteTitle.ifBlank { newNoteBody.take(24) }, newNoteBody.ifBlank { newNoteTitle })
                                newNoteTitle = ""
                                newNoteBody = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MomoColors.Violet, contentColor = MomoColors.Canvas),
                    ) {
                        Text("Save")
                    }
                }
            }
        }

        items(notes, key = { it.id }) { note ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MomoColors.Card)
                    .border(1.dp, MomoColors.Rule, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(note.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MomoColors.InkPrimary)
                    Text(note.content, fontSize = 12.sp, color = MomoColors.InkSecondary)
                }
                IconButton(onClick = { vm.deleteNote(note.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Note", tint = MomoColors.InkMuted)
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MomoColors.Violet,
    unfocusedBorderColor = MomoColors.Rule,
    focusedContainerColor = MomoColors.Card,
    unfocusedContainerColor = MomoColors.Card,
    focusedTextColor = MomoColors.InkPrimary,
    unfocusedTextColor = MomoColors.InkPrimary,
)
