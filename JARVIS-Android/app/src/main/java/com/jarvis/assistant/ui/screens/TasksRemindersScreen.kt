package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.TaskItem
import com.jarvis.assistant.data.model.TaskPriority
import com.jarvis.assistant.ui.theme.JarvisColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun TasksRemindersScreen(
    tasks: List<TaskItem>,
    reminders: List<ReminderItem>,
    onAddTask: (String, TaskPriority) -> Unit,
    onToggleTask: (String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onAddReminder: (String, Long) -> Unit,
    onMarkReminderDone: (String) -> Unit,
    onDeleteReminder: (String) -> Unit
) {
    var taskTitle by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf(TaskPriority.NORMAL) }
    var reminderTitle by remember { mutableStateOf("") }
    var reminderDelayMinutes by remember { mutableIntStateOf(30) }

    val timeFmt = remember { DateTimeFormatter.ofPattern("EEE d MMM, HH:mm") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(JarvisColors.DeepBlack, JarvisColors.DarkNavy))
            ),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Tasks & Reminders",
                style = MaterialTheme.typography.headlineLarge,
                color = JarvisColors.TextPrimary
            )
            Text(
                text = "${tasks.count { !it.isCompleted }} active tasks · ${reminders.count { !it.isDone }} upcoming reminders",
                style = MaterialTheme.typography.labelSmall,
                color = JarvisColors.TextSecondary
            )
        }

        // Quick Add Reminder Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = JarvisColors.ElevatedNavy,
                border = BorderStroke(1.dp, JarvisColors.BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Schedule Reminder", style = MaterialTheme.typography.titleMedium, color = JarvisColors.HoloCyan)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reminderTitle,
                        onValueChange = { reminderTitle = it },
                        placeholder = { Text("Remind me to...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JarvisColors.HoloCyan,
                            unfocusedBorderColor = JarvisColors.BorderHairline,
                            focusedTextColor = JarvisColors.TextPrimary,
                            unfocusedTextColor = JarvisColors.TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15 to "15m", 30 to "30m", 60 to "1h", 180 to "3h", 1440 to "1d").forEach { (mins, label) ->
                            FilterChip(
                                selected = reminderDelayMinutes == mins,
                                onClick = { reminderDelayMinutes = mins },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = JarvisColors.CoreBlue.copy(alpha = 0.3f),
                                    selectedLabelColor = JarvisColors.HoloCyan
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = {
                            if (reminderTitle.isNotBlank()) {
                                val at = System.currentTimeMillis() + reminderDelayMinutes * 60_000L
                                onAddReminder(reminderTitle.trim(), at)
                                reminderTitle = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JarvisColors.HoloCyan,
                            contentColor = JarvisColors.DeepBlack
                        )
                    ) {
                        Text("Set Reminder")
                    }
                }
            }
        }

        if (reminders.isNotEmpty()) {
            item {
                Text("Reminders", style = MaterialTheme.typography.titleMedium, color = JarvisColors.ArcGlow)
            }
            items(reminders, key = { "rem_${it.id}" }) { rem ->
                val formatted = timeFmt.format(
                    Instant.ofEpochMilli(rem.triggerAtMillis).atZone(ZoneId.systemDefault())
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = JarvisColors.ElevatedNavy,
                    border = BorderStroke(1.dp, JarvisColors.BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = if (rem.isDone) JarvisColors.TextSecondary else JarvisColors.HoloCyan
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = rem.title,
                                color = if (rem.isDone) JarvisColors.TextSecondary else JarvisColors.TextPrimary,
                                textDecoration = if (rem.isDone) TextDecoration.LineThrough else null,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = formatted,
                                color = JarvisColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (!rem.isDone) {
                            IconButton(onClick = { onMarkReminderDone(rem.id) }) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Mark done", tint = JarvisColors.EmeraldGlow)
                            }
                        }
                        IconButton(onClick = { onDeleteReminder(rem.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete reminder", tint = JarvisColors.AlertCoral)
                        }
                    }
                }
            }
        }

        // Quick Add Task Card
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = JarvisColors.ElevatedNavy,
                border = BorderStroke(1.dp, JarvisColors.BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Add Daily Task", style = MaterialTheme.typography.titleMedium, color = JarvisColors.HoloCyan)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = taskTitle,
                        onValueChange = { taskTitle = it },
                        placeholder = { Text("New task...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = JarvisColors.HoloCyan,
                            unfocusedBorderColor = JarvisColors.BorderHairline,
                            focusedTextColor = JarvisColors.TextPrimary,
                            unfocusedTextColor = JarvisColors.TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TaskPriority.entries.forEach { prio ->
                            FilterChip(
                                selected = selectedPriority == prio,
                                onClick = { selectedPriority = prio },
                                label = { Text(prio.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = JarvisColors.CoreBlue.copy(alpha = 0.3f),
                                    selectedLabelColor = JarvisColors.HoloCyan
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = {
                            if (taskTitle.isNotBlank()) {
                                onAddTask(taskTitle.trim(), selectedPriority)
                                taskTitle = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JarvisColors.CoreBlue,
                            contentColor = JarvisColors.DeepBlack
                        )
                    ) {
                        Text("Add Task")
                    }
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item {
                Text("Daily Tasks", style = MaterialTheme.typography.titleMedium, color = JarvisColors.ArcGlow)
            }
            items(tasks, key = { "task_${it.id}" }) { task ->
                val prioColor = when (task.priority) {
                    TaskPriority.HIGH -> JarvisColors.AlertCoral
                    TaskPriority.NORMAL -> JarvisColors.HoloCyan
                    TaskPriority.LOW -> JarvisColors.TextSecondary
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = JarvisColors.ElevatedNavy,
                    border = BorderStroke(1.dp, JarvisColors.BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onToggleTask(task.id) }) {
                            Icon(
                                imageVector = if (task.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = "Toggle task",
                                tint = if (task.isCompleted) JarvisColors.EmeraldGlow else prioColor
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                color = if (task.isCompleted) JarvisColors.TextSecondary else JarvisColors.TextPrimary,
                                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "${task.priority.label} priority",
                                color = prioColor,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        IconButton(onClick = { onDeleteTask(task.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete task", tint = JarvisColors.AlertCoral)
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}
