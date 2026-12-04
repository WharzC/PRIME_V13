package com.wharzc.prime.farmer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.wharzc.prime.model.NutrientStatus
import com.wharzc.prime.model.SensorData
import com.wharzc.prime.model.SoilEvaluation
import com.wharzc.prime.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import com.google.firebase.firestore.FirebaseFirestore

private const val FOUR_HOURS_MILLIS = 4L * 60L * 60L * 1000L

data class ActiveFarmerTask(
    val taskId: String,
    val title: String,
    val detail: String,
    val priorityLabel: String,
    val priorityColor: Color,
    val appearedAtMillis: Long,
    val appearedTimeText: String,
    val dateKey: String,
    val latestHistoryLogId: String
)

enum class TaskCompletionStatus(val label: String) {
    INCOMPLETE("Incomplete"),
    COMPLETED("Completed")
}

data class TaskHistoryRecord(
    val logId: String,
    val taskId: String,
    val dateKey: String,
    val taskName: String,
    val taskDescription: String,
    val timeAppeared: String,
    val timeCompleted: String?,
    val completedByUser: String?,
    val status: TaskCompletionStatus,
    val createdAtMillis: Long
)

private data class DesiredTaskSpec(
    val taskId: String,
    val title: String,
    val detail: String,
    val priorityLabel: String,
    val priorityColor: Color
)

fun formatDateKey(millis: Long): String =
    SimpleDateFormat("MM/dd/yyyy", Locale.US).format(Date(millis))

fun formatClockTime(millis: Long): String =
    SimpleDateFormat("hh:mm:ss a", Locale.US).format(Date(millis))

fun resolveCurrentFarmerUsername(): String {
    val auth = try {
        FirebaseAuth.getInstance()
    } catch (_: Exception) {
        null
    }
    val user = auth?.currentUser
    val displayName = user?.displayName?.trim()?.takeIf { it.isNotBlank() }
    val emailPrefix = user?.email?.substringBefore("@")?.trim()?.takeIf { it.isNotBlank() }
    return displayName ?: emailPrefix ?: "Farmer User"
}

private fun buildDesiredTaskSpecs(
    data: SensorData,
    analysis: SoilEvaluation
): List<DesiredTaskSpec> {
    val specs = mutableListOf<DesiredTaskSpec>()

    when (analysis.nStatus) {
        NutrientStatus.LOW -> specs += DesiredTaskSpec(
            taskId = "n_low_urea",
            title = "Apply Urea (46-0-0) for Low Nitrogen (${data.npk.nitrogen} mg/kg)",
            detail = "Target ${analysis.weights.ureaKg.toInt()} kg/ha (~${String.format(Locale.US, "%.1f", analysis.weights.ureaSacks50Kg())} sacks) in shallow water (2–3 cm).",
            priorityLabel = "Action Needed",
            priorityColor = PrimeLowYellow
        )
        NutrientStatus.HIGH -> specs += DesiredTaskSpec(
            taskId = "n_high_hold",
            title = "Hold additional Nitrogen application (N is High at ${data.npk.nitrogen} mg/kg)",
            detail = "Avoid excess Urea to prevent rank vegetative growth, lodging, and pest attraction.",
            priorityLabel = "Caution",
            priorityColor = PrimeHighRed
        )
        NutrientStatus.OPTIMAL -> Unit
    }

    when (analysis.pStatus) {
        NutrientStatus.LOW -> specs += DesiredTaskSpec(
            taskId = "p_low_solophos",
            title = "Apply Solophos (0-18-0) for Low Phosphorus (${data.npk.phosphorus} mg/kg)",
            detail = "Apply ${analysis.weights.solophosKg.toInt()} kg/ha (~${String.format(Locale.US, "%.1f", analysis.weights.solophosSacks50Kg())} sacks) to support root and stooling development.",
            priorityLabel = "Action Needed",
            priorityColor = PrimeLowYellow
        )
        NutrientStatus.HIGH -> specs += DesiredTaskSpec(
            taskId = "p_high_hold",
            title = "Skip extra Phosphorus fertilizer (P is High at ${data.npk.phosphorus} mg/kg)",
            detail = "Soil phosphorus is already above optimal range; no Solophos top-up needed.",
            priorityLabel = "Caution",
            priorityColor = PrimeHighRed
        )
        NutrientStatus.OPTIMAL -> Unit
    }

    when (analysis.kStatus) {
        NutrientStatus.LOW -> specs += DesiredTaskSpec(
            taskId = "k_low_mop",
            title = "Apply Muriate of Potash / MOP (0-0-60) for Low Potassium (${data.npk.potassium} mg/kg)",
            detail = "Apply ${analysis.weights.mopKg.toInt()} kg/ha (~${String.format(Locale.US, "%.1f", analysis.weights.mopSacks50Kg())} sacks) to strengthen stems and grain filling.",
            priorityLabel = "Action Needed",
            priorityColor = PrimeLowYellow
        )
        NutrientStatus.HIGH -> specs += DesiredTaskSpec(
            taskId = "k_high_hold",
            title = "Hold additional Potassium application (K is High at ${data.npk.potassium} mg/kg)",
            detail = "Potassium level is already high; re-check after next telemetry cycle.",
            priorityLabel = "Caution",
            priorityColor = PrimeHighRed
        )
        NutrientStatus.OPTIMAL -> Unit
    }

    val waterDist = data.waterLevel.distance
    val isWaterError = waterDist >= 999.0 || waterDist < 0.0 || data.waterLevel.status.equals("ERROR", ignoreCase = true)
    when {
        isWaterError -> specs += DesiredTaskSpec(
            taskId = "water_sensor_check",
            title = "Inspect ultrasonic water level sensor reading",
            detail = "Sensor reported an error or out-of-range distance (${String.format(Locale.US, "%.1f", waterDist)} cm).",
            priorityLabel = "Check Sensor",
            priorityColor = PrimeErrorRed
        )
        waterDist > 40.0 -> specs += DesiredTaskSpec(
            taskId = "water_drought_irrigate",
            title = "Irrigate paddy field — water level is low (${String.format(Locale.US, "%.1f", waterDist)} cm)",
            detail = "Restore shallow field water depth before broadcasting fertilizer.",
            priorityLabel = "Urgent",
            priorityColor = PrimeHighRed
        )
        waterDist < 10.0 -> specs += DesiredTaskSpec(
            taskId = "water_high_drain",
            title = "Drain excess water before applying fertilizer (${String.format(Locale.US, "%.1f", waterDist)} cm)",
            detail = "Lower standing water to ~2–3 cm so nutrients are not washed out or diluted.",
            priorityLabel = "High Water",
            priorityColor = Color(0xFFF57C00)
        )
    }

    if (data.waterQuality.pH > 0.0 && (data.waterQuality.pH < 6.0 || data.waterQuality.pH > 7.5)) {
        specs += DesiredTaskSpec(
            taskId = "ph_adjust_note",
            title = "Monitor water pH (${String.format(Locale.US, "%.2f", data.waterQuality.pH)}) during application",
            detail = "Ideal rice paddy water is near neutral (pH 6.0–7.5) for best nutrient uptake.",
            priorityLabel = "Monitor",
            priorityColor = PrimeLowYellow
        )
    }

    return specs
}

/**
 * Synchronizes active tasks & task history whenever sensor readings change or time passes:
 * - Removes tasks whose underlying condition is resolved / no longer needed.
 * - Adds new tasks immediately and logs them as "Incomplete" in Task History.
 * - Updates text/detail of existing active tasks when readings shift within the same issue.
 * - If a completed task's issue is STILL unresolved after 4 hours, revives it and logs a new "Incomplete" entry.
 */
fun syncTasksWithReadings(
    nowMillis: Long,
    data: SensorData,
    analysis: SoilEvaluation,
    currentActiveTasks: List<ActiveFarmerTask>,
    currentHistory: List<TaskHistoryRecord>,
    lastCompletedMillisByTaskId: Map<String, Long>
): Triple<List<ActiveFarmerTask>, List<TaskHistoryRecord>, Map<String, Long>> {
    val desiredSpecs = buildDesiredTaskSpecs(data, analysis)
    val desiredById = desiredSpecs.associateBy { it.taskId }
    val updatedHistory = currentHistory.toMutableList()
    val updatedCompletedMillis = lastCompletedMillisByTaskId.toMutableMap()

    // Clear completion cooldown once the underlying condition resolves
    val resolvedIds = updatedCompletedMillis.keys.filter { it !in desiredById }
    resolvedIds.forEach { updatedCompletedMillis.remove(it) }

    val keptActive = mutableListOf<ActiveFarmerTask>()
    for (existing in currentActiveTasks) {
        val spec = desiredById[existing.taskId]
        if (spec != null) {
            // Keep active task and refresh dynamic values (e.g. updated ppm / pH / cm)
            keptActive += existing.copy(
                title = spec.title,
                detail = spec.detail,
                priorityLabel = spec.priorityLabel,
                priorityColor = spec.priorityColor
            )
            // Keep the latest Incomplete history entry aligned with updated reading text
            val logIdx = updatedHistory.indexOfFirst {
                it.logId == existing.latestHistoryLogId && it.status == TaskCompletionStatus.INCOMPLETE
            }
            if (logIdx >= 0) {
                updatedHistory[logIdx] = updatedHistory[logIdx].copy(
                    taskName = spec.title,
                    taskDescription = spec.detail
                )
            }
        }
    }

    val activeIds = keptActive.map { it.taskId }.toSet()

    for (spec in desiredSpecs) {
        if (spec.taskId in activeIds) continue

        val lastCompletedAt = updatedCompletedMillis[spec.taskId]
        val canCreate = if (lastCompletedAt == null) {
            true
        } else {
            (nowMillis - lastCompletedAt) >= FOUR_HOURS_MILLIS
        }

        if (canCreate) {
            val isRevival = lastCompletedAt != null
            if (isRevival) {
                updatedCompletedMillis.remove(spec.taskId)
            }

            val appearedClock = formatClockTime(nowMillis)
            val dateKey = formatDateKey(nowMillis)

            // Reuse existing INCOMPLETE log if not reviving after 4h; otherwise start a fresh log
            val existingIncompleteIdx = if (!isRevival) {
                updatedHistory.indexOfFirst {
                    it.taskId == spec.taskId && it.status == TaskCompletionStatus.INCOMPLETE
                }
            } else {
                -1
            }

            val logId = if (existingIncompleteIdx >= 0) {
                val existingLog = updatedHistory[existingIncompleteIdx]
                updatedHistory[existingIncompleteIdx] = existingLog.copy(
                    taskName = spec.title,
                    taskDescription = spec.detail
                )
                existingLog.logId
            } else {
                val newId = UUID.randomUUID().toString()
                updatedHistory.add(
                    0,
                    TaskHistoryRecord(
                        logId = newId,
                        taskId = spec.taskId,
                        dateKey = dateKey,
                        taskName = spec.title,
                        taskDescription = spec.detail,
                        timeAppeared = appearedClock,
                        timeCompleted = null,
                        completedByUser = null,
                        status = TaskCompletionStatus.INCOMPLETE,
                        createdAtMillis = nowMillis
                    )
                )
                newId
            }

            keptActive += ActiveFarmerTask(
                taskId = spec.taskId,
                title = spec.title,
                detail = spec.detail,
                priorityLabel = spec.priorityLabel,
                priorityColor = spec.priorityColor,
                appearedAtMillis = nowMillis,
                appearedTimeText = appearedClock,
                dateKey = dateKey,
                latestHistoryLogId = logId
            )
        }
    }

    return Triple(keptActive, updatedHistory, updatedCompletedMillis)
}

fun deduplicateTaskHistory(records: List<TaskHistoryRecord>): List<TaskHistoryRecord> {
    val byLogId = LinkedHashMap<String, TaskHistoryRecord>()
    for (record in records) {
        val current = byLogId[record.logId]
        if (current == null) {
            byLogId[record.logId] = record
        } else {
            // Prefer COMPLETED over INCOMPLETE if both exist for the same logId
            byLogId[record.logId] = when {
                current.status == TaskCompletionStatus.COMPLETED -> current
                record.status == TaskCompletionStatus.COMPLETED -> record
                else -> current
            }
        }
    }

    // Also collapse accidental duplicate INCOMPLETE rows for the same taskId + dateKey
    val seenIncompleteKey = mutableSetOf<String>()
    return byLogId.values
        .sortedByDescending { it.createdAtMillis }
        .filter { rec ->
            if (rec.status == TaskCompletionStatus.INCOMPLETE) {
                seenIncompleteKey.add("${rec.dateKey}:${rec.taskId}")
            } else {
                true
            }
        }
}

@Composable
fun FarmerTasksSectionWithHistory(
    activeTasks: List<ActiveFarmerTask>,
    historyRecords: List<TaskHistoryRecord>,
    currentUsername: String,
    onConfirmCompleteTask: (task: ActiveFarmerTask, completedAtMillis: Long, username: String) -> Unit
) {
    var pendingTaskForConfirm by remember { mutableStateOf<ActiveFarmerTask?>(null) }
    var showHistoryModal by remember { mutableStateOf(false) }

    if (pendingTaskForConfirm != null) {
        val targetTask = pendingTaskForConfirm!!
        AlertDialog(
            onDismissRequest = { pendingTaskForConfirm = null },
            containerColor = PrimeCardWhite,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Confirm Task Completion",
                    color = PrimeGreenDark,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CenturyGothicFontFamily,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "Are you sure you completed this tasks? Your username will be logged with the task completion",
                    color = PrimeTextDark,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val completedAt = System.currentTimeMillis()
                        pendingTaskForConfirm = null
                        onConfirmCompleteTask(targetTask, completedAt, currentUsername)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimeGreen),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Yes",
                        color = PrimeWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingTaskForConfirm = null }
                ) {
                    Text(
                        text = "No",
                        color = PrimeTextMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }

    if (showHistoryModal) {
        TaskHistoryCalendarModal(
            historyRecords = historyRecords,
            onDismiss = { showHistoryModal = false }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tasks",
                    color = PrimeGreenDark,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CenturyGothicFontFamily,
                    fontSize = 14.5.sp
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PrimeGreenPale
                    ) {
                        Text(
                            text = "0 / ${activeTasks.size} Done",
                            color = PrimeGreenDark,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PrimeBgLight,
                        border = BorderStroke(1.dp, PrimeGreen.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showHistoryModal = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "Task History",
                                tint = PrimeGreenDark,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "History",
                                color = PrimeGreenDark,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Text(
                text = "Checklist based on your latest soil & field sensor readings. Tap a checkbox once completed.",
                color = PrimeTextMedium,
                fontSize = 11.sp
            )

            if (activeTasks.isEmpty()) {
                Surface(
                    color = PrimeBgLight,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No active tasks needed right now. All detected issues are resolved or already completed.",
                        color = PrimeTextMedium,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                activeTasks.forEach { task ->
                    Surface(
                        color = PrimeBgLight,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { pendingTaskForConfirm = task }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Checkbox(
                                checked = false,
                                onCheckedChange = { pendingTaskForConfirm = task },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = PrimeGreen,
                                    uncheckedColor = PrimeTextMedium,
                                    checkmarkColor = PrimeWhite
                                ),
                                modifier = Modifier.size(32.dp)
                            )

                            Spacer(modifier = Modifier.width(6.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = task.title,
                                        color = PrimeTextDark,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = task.priorityColor.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = task.priorityLabel,
                                            color = task.priorityColor,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = task.detail,
                                    color = PrimeTextLight,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskHistoryCalendarModal(
    historyRecords: List<TaskHistoryRecord>,
    onDismiss: () -> Unit
) {
    val todayMillis = remember { System.currentTimeMillis() }
    var selectedDateMillis by remember { mutableStateOf(todayMillis) }
    var showDatePickerDialog by remember { mutableStateOf(false) }

    val selectedDateKey = remember(selectedDateMillis) { formatDateKey(selectedDateMillis) }
    val displayDateText = remember(selectedDateMillis) {
        SimpleDateFormat("MMMM d, yyyy", Locale.US).format(Date(selectedDateMillis))
    }

    val dayRecords = remember(historyRecords, selectedDateKey) {
        deduplicateTaskHistory(historyRecords)
            .filter { it.dateKey == selectedDateKey }
            .sortedByDescending { it.createdAtMillis }
    }

    if (showDatePickerDialog) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePickerDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { picked ->
                            // Adjust UTC midnight from Material DatePicker to local calendar date
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = picked
                            }
                            val localCal = Calendar.getInstance().apply {
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            }
                            selectedDateMillis = localCal.timeInMillis
                        }
                        showDatePickerDialog = false
                    }
                ) {
                    Text("Select", color = PrimeGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePickerDialog = false }) {
                    Text("Cancel", color = PrimeTextMedium)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PrimeCardWhite,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Task History",
                    color = PrimeGreenDark,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CenturyGothicFontFamily,
                    fontSize = 16.sp
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = PrimeTextMedium)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PrimeGreenPale.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, PrimeGreen.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showDatePickerDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CalendarMonth,
                                contentDescription = "Pick Date",
                                tint = PrimeGreenDark,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = displayDateText,
                                color = PrimeTextDark,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                        }
                        Text(
                            text = "Change Date",
                            color = PrimeGreenDark,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }

                if (dayRecords.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No task history recorded for $displayDateText.",
                            color = PrimeTextLight,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(dayRecords, key = { it.logId }) { record ->
                            val isDone = record.status == TaskCompletionStatus.COMPLETED
                            Surface(
                                color = PrimeBgLight,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isDone) PrimeOptimalGreen.copy(alpha = 0.35f)
                                    else PrimeLowYellow.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = record.taskName,
                                            color = PrimeTextDark,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = if (isDone) {
                                                PrimeOptimalGreen.copy(alpha = 0.16f)
                                            } else {
                                                PrimeLowYellow.copy(alpha = 0.18f)
                                            }
                                        ) {
                                            Text(
                                                text = record.status.label,
                                                color = if (isDone) PrimeOptimalGreen else PrimeLowYellow,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = record.taskDescription,
                                        color = PrimeTextMedium,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    )

                                    HorizontalDivider(color = PrimeDivider, modifier = Modifier.padding(vertical = 2.dp))

                                    Text(
                                        text = "Time Appeared: ${record.timeAppeared}",
                                        color = PrimeTextDark,
                                        fontSize = 10.5.sp
                                    )
                                    Text(
                                        text = "Time Completed/Checked: ${record.timeCompleted ?: "—"}",
                                        color = PrimeTextDark,
                                        fontSize = 10.5.sp
                                    )
                                    Text(
                                        text = "Checked By: ${record.completedByUser ?: "—"}",
                                        color = PrimeTextDark,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = PrimeGreen, fontWeight = FontWeight.Bold)
            }
        }
    )
}

object FarmerTaskStorage {
    private const val PREFS_NAME = "prime_farmer_tasks_prefs"
    private const val KEY_HISTORY = "task_history_json"
    private const val KEY_COOLDOWNS = "task_cooldowns_json"

    fun loadHistory(context: Context): List<TaskHistoryRecord> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null) ?: return emptyList()

        val parsed = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val statusName = obj.optString("status", TaskCompletionStatus.INCOMPLETE.name)
                    val status = runCatching { TaskCompletionStatus.valueOf(statusName) }
                        .getOrDefault(TaskCompletionStatus.INCOMPLETE)
                    add(
                        TaskHistoryRecord(
                            logId = obj.optString("logId"),
                            taskId = obj.optString("taskId"),
                            dateKey = obj.optString("dateKey"),
                            taskName = obj.optString("taskName"),
                            taskDescription = obj.optString("taskDescription"),
                            timeAppeared = obj.optString("timeAppeared"),
                            timeCompleted = obj.optString("timeCompleted").takeIf { it.isNotBlank() },
                            completedByUser = obj.optString("completedByUser").takeIf { it.isNotBlank() },
                            status = status,
                            createdAtMillis = obj.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }

        return deduplicateTaskHistory(parsed)
    }

    fun saveHistory(context: Context, records: List<TaskHistoryRecord>) {
        val cleanRecords = deduplicateTaskHistory(records)
        val arr = JSONArray()
        cleanRecords.forEach { r ->
            val obj = JSONObject().apply {
                put("logId", r.logId)
                put("taskId", r.taskId)
                put("dateKey", r.dateKey)
                put("taskName", r.taskName)
                put("taskDescription", r.taskDescription)
                put("timeAppeared", r.timeAppeared)
                put("timeCompleted", r.timeCompleted ?: "")
                put("completedByUser", r.completedByUser ?: "")
                put("status", r.status.name)
                put("createdAtMillis", r.createdAtMillis)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    fun loadCooldowns(context: Context): Map<String, Long> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COOLDOWNS, null) ?: return emptyMap()

        return try {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, obj.optLong(key, 0L))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveCooldowns(context: Context, cooldowns: Map<String, Long>) {
        val obj = JSONObject()
        cooldowns.forEach { (taskId, millis) ->
            obj.put(taskId, millis)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COOLDOWNS, obj.toString())
            .apply()
    }
}

object FirestoreTaskRepository {
    private val db by lazy { FirebaseFirestore.getInstance() }
    private const val NODE_DOC = "PrimeNode1"

    fun upsertHistoryRecord(record: TaskHistoryRecord) {
        val data = hashMapOf(
            "logId" to record.logId,
            "taskId" to record.taskId,
            "dateKey" to record.dateKey,
            "taskName" to record.taskName,
            "taskDescription" to record.taskDescription,
            "timeAppeared" to record.timeAppeared,
            "timeCompleted" to record.timeCompleted,
            "completedByUser" to record.completedByUser,
            "status" to record.status.name,
            "createdAtMillis" to record.createdAtMillis
        )
        db.collection("farmer_tasks")
            .document(NODE_DOC)
            .collection("history")
            .document(record.logId)
            .set(data)
    }

    fun saveCooldowns(cooldowns: Map<String, Long>) {
        db.collection("farmer_tasks")
            .document(NODE_DOC)
            .collection("meta")
            .document("cooldowns")
            .set(mapOf("timestamps" to cooldowns))
    }

    fun loadInitialData(
        onLoaded: (history: List<TaskHistoryRecord>, cooldowns: Map<String, Long>) -> Unit
    ) {
        db.collection("farmer_tasks")
            .document(NODE_DOC)
            .collection("history")
            .get()
            .addOnSuccessListener { snap ->
                val rawRecords = snap.documents.mapNotNull { doc ->
                    val statusName = doc.getString("status") ?: TaskCompletionStatus.INCOMPLETE.name
                    val status = runCatching { TaskCompletionStatus.valueOf(statusName) }
                        .getOrDefault(TaskCompletionStatus.INCOMPLETE)
                    TaskHistoryRecord(
                        logId = doc.getString("logId") ?: doc.id,
                        taskId = doc.getString("taskId") ?: "",
                        dateKey = doc.getString("dateKey") ?: "",
                        taskName = doc.getString("taskName") ?: "",
                        taskDescription = doc.getString("taskDescription") ?: "",
                        timeAppeared = doc.getString("timeAppeared") ?: "",
                        timeCompleted = doc.getString("timeCompleted"),
                        completedByUser = doc.getString("completedByUser"),
                        status = status,
                        createdAtMillis = doc.getLong("createdAtMillis") ?: 0L
                    )
                }
                val cleanRecords = deduplicateTaskHistory(rawRecords)

                db.collection("farmer_tasks")
                    .document(NODE_DOC)
                    .collection("meta")
                    .document("cooldowns")
                    .get()
                    .addOnSuccessListener { metaDoc ->
                        @Suppress("UNCHECKED_CAST")
                        val rawMap = metaDoc.get("timestamps") as? Map<String, Any?> ?: emptyMap()
                        val parsedCooldowns = rawMap.mapNotNull { (k, v) ->
                            val longVal = when (v) {
                                is Long -> v
                                is Int -> v.toLong()
                                is Double -> v.toLong()
                                else -> null
                            }
                            if (longVal != null) k to longVal else null
                        }.toMap()
                        onLoaded(cleanRecords, parsedCooldowns)
                    }
                    .addOnFailureListener {
                        onLoaded(cleanRecords, emptyMap())
                    }
            }
    }
}