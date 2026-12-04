package com.wharzc.prime.farmer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wharzc.prime.model.AppStrings
import com.wharzc.prime.model.LanguageState
import com.wharzc.prime.model.NutrientStatus
import com.wharzc.prime.model.SoilNutrientEvaluator
import com.wharzc.prime.model.SoilSeverity
import com.wharzc.prime.theme.*
import com.wharzc.prime.viewmodel.HistoryViewModel
import com.wharzc.prime.viewmodel.HourlyAverage
import com.wharzc.prime.viewmodel.SensorViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: SensorViewModel,
    historyViewModel: HistoryViewModel,
    farmerName: String,
    selectedCalendar: Calendar,
    onSelectCalendar: (Calendar) -> Unit,
    onNavigateMonitoring: () -> Unit,
    onNavigateFertilizer: () -> Unit
) {
    val liveData by viewModel.sensorData.collectAsState()
    val historyLogs by historyViewModel.monitoringLogs.collectAsState()
    val listState = rememberLazyListState()

    val currentLang = LanguageState.currentLanguage.value

    // Calendar state synchronized with shared selection
    val dateFormat = remember { SimpleDateFormat("MM/dd/yyyy", Locale.US) }
    val todayDateStr = remember { dateFormat.format(Calendar.getInstance().time) }
    val selectedDateStr = remember(selectedCalendar) { dateFormat.format(selectedCalendar.time) }
    val isTodaySelected = selectedDateStr == todayDateStr

    LaunchedEffect(selectedDateStr) {
        historyViewModel.loadDataForDate(selectedDateStr)
    }

    val historicalDayLog = remember(historyLogs, selectedDateStr, isTodaySelected) {
        if (!isTodaySelected && historyLogs.isNotEmpty()) {
            historyLogs.firstOrNull { !it.isOffline } ?: historyLogs.firstOrNull()
        } else null
    }

    val hasData = isTodaySelected || historyLogs.isNotEmpty()

    // Evaluated NPK for overall health
    val dispN = if (isTodaySelected) liveData.npk.nitrogen else historicalDayLog?.avgN?.toInt() ?: 0
    val dispP = if (isTodaySelected) liveData.npk.phosphorus else historicalDayLog?.avgP?.toInt() ?: 0
    val dispK = if (isTodaySelected) liveData.npk.potassium else historicalDayLog?.avgK?.toInt() ?: 0

    val evaluation = remember(dispN, dispP, dispK) {
        SoilNutrientEvaluator.evaluate(com.wharzc.prime.model.NpkData(dispN, dispP, dispK))
    }

    val isWaterError = liveData.waterLevel.distance >= 999.0 || liveData.waterLevel.distance < 0.0

    // Device connection status
    val isEspOnline = liveData.waterLevel.status != "UNKNOWN" && !liveData.waterLevel.status.contains("OFFLINE", true)
    val syncTimestamp = if (liveData.timestamp.isNotBlank()) liveData.timestamp else "Just now"

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(PrimeBgScreen)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp)
    ) {
        // 1. Greeting & Subtitle
        item {
            Column(modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)) {
                Text(
                    text = "${AppStrings.get("hello_farmer", currentLang)}, $farmerName!",
                    color = PrimeGreenDark,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = CenturyGothicFontFamily,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = AppStrings.get("farm_summary_sub", currentLang),
                    color = PrimeTextMedium,
                    fontSize = 12.sp
                )
            }
        }

        // 2. Compact Farm Location Card (Redesigned matching reference)
        item {
            Card(
                onClick = onNavigateMonitoring,
                colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = PrimeGreenPale
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = "Location",
                                    tint = PrimeGreen,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val nodeName = "PrimeNode1"
                            Text(
                                text = "FARM LOCATION • $nodeName",
                                color = PrimeGreenDark,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            val context = androidx.compose.ui.platform.LocalContext.current
                            var locText by remember {
                                mutableStateOf(
                                    String.format(
                                        Locale.US,
                                        "%.5f, %.5f",
                                        liveData.location.latitude,
                                        liveData.location.longitude
                                    )
                                )
                            }
                            LaunchedEffect(liveData.location.latitude, liveData.location.longitude) {
                                val (resolved, _) = com.wharzc.prime.location.PrimeNode1LocationResolver.resolvePrimeNode1BarangayAndCity(
                                    context = context,
                                    fallbackLat = liveData.location.latitude,
                                    fallbackLon = liveData.location.longitude,
                                    fallbackBarangay = liveData.location.barangay,
                                    fallbackCity = liveData.location.city
                                )
                                locText = resolved
                            }
                            Text(
                                text = locText,
                                color = PrimeTextDark,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                softWrap = true
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PrimeGreenPale,
                        modifier = Modifier.clickable { onNavigateMonitoring() }
                    ) {
                        Text(
                            AppStrings.get("view_on_map", currentLang),
                            color = PrimeGreenDark,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // 3. Calendar Date Filter (Weekly horizontal calendar)
        item {
            FarmerCalendarFilterCard(
                selectedCalendar = selectedCalendar,
                onSelectCalendar = onSelectCalendar,
                isToday = isTodaySelected
            )
        }

        // 4. Overall Status Card (Heading "Overall Status", compact icon-only badge)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Overall Status",
                            color = PrimeGreenDark,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CenturyGothicFontFamily,
                            fontSize = 14.5.sp
                        )

                        val (_, statusColor, statusIcon) = when {
                            isWaterError -> Triple(
                                AppStrings.get("status_warning", currentLang),
                                PrimeLowYellow,
                                Icons.Filled.Warning
                            )
                            evaluation.severity == SoilSeverity.GOOD -> Triple(
                                AppStrings.get("status_optimal", currentLang),
                                PrimeOptimalGreen,
                                Icons.Filled.CheckCircle
                            )
                            evaluation.severity == SoilSeverity.WARNING -> Triple(
                                AppStrings.get("status_warning", currentLang),
                                PrimeLowYellow,
                                Icons.Filled.Warning
                            )
                            else -> Triple(
                                AppStrings.get("status_critical", currentLang),
                                PrimeHighRed,
                                Icons.Filled.Error
                            )
                        }

                        // Compact icon-only badge centered and balanced with heading
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = statusColor.copy(alpha = 0.14f),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = statusIcon,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = if (evaluation.severity == SoilSeverity.GOOD && !isWaterError) {
                            AppStrings.get("overall_status_good_desc", currentLang)
                        } else {
                            "${evaluation.headline}. ${evaluation.urgencyNote}"
                        },
                        color = PrimeTextMedium,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        // 5. Trend and Analysis Summary Section (Follows Overall Status directly)
        item {
            SensorTrendAnalysisCard(
                historyLogs = historyLogs,
                selectedDateStr = selectedDateStr
            )
        }

        // 7. Latest Fertilizer Recommendation Summary Card with clickable shortcut
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Eco,
                                contentDescription = null,
                                tint = PrimeGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppStrings.get("latest_fert_summary", currentLang),
                                color = PrimeGreenDark,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CenturyGothicFontFamily,
                                fontSize = 13.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = evaluation.simpleStep,
                        color = PrimeTextDark,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PrimeGreenPale,
                            modifier = Modifier.clickable { onNavigateFertilizer() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = AppStrings.get("view_recommendation", currentLang),
                                    color = PrimeGreenDark,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8. Quick Navigation Shortcuts to Monitoring and Fertilizer
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    onClick = onNavigateMonitoring,
                    colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sensors,
                            contentDescription = null,
                            tint = PrimeGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = AppStrings.get("shortcut_monitoring", currentLang),
                            color = PrimeGreenDark,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "NPK, Water & Map",
                                color = PrimeTextLight,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            PrimeChevron(PrimeChevronDirection.FORWARD, PrimeGreen, null, fontSize = 24.sp)
                        }
                    }
                }

                Card(
                    onClick = onNavigateFertilizer,
                    colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Eco,
                            contentDescription = null,
                            tint = PrimeGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = AppStrings.get("shortcut_fertilizer", currentLang),
                            color = PrimeGreenDark,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Urea, Solophos, MOP",
                                color = PrimeTextLight,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            PrimeChevron(PrimeChevronDirection.FORWARD, PrimeGreen, null, fontSize = 24.sp)
                        }
                    }
                }
            }
        }

        // 9. Dedicated Device Overview Section
        item {
            DeviceOverviewSection(liveData = liveData)
        }
    }
}

/**
 * Dedicated Device Overview Section displaying actual hardware components:
 * Main Controller (ESP32), NPK Sensor, DS18B20 Temp, Turbidity, pH, Ultrasonic, Wi-Fi & Power.
 */
@Composable
fun DeviceOverviewSection(liveData: com.wharzc.prime.model.SensorData) {
    var isExpanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        label = "devArrow"
    )
    val currentLang = LanguageState.currentLanguage.value

    val isEspOnline = liveData.waterLevel.status != "UNKNOWN" && !liveData.waterLevel.status.contains("OFFLINE", true)
    val isWaterError = liveData.waterLevel.distance >= 999.0 || liveData.waterLevel.distance < 0.0

    Card(
        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { isExpanded = !isExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Memory,
                        contentDescription = null,
                        tint = PrimeGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = AppStrings.get("device_overview_title", currentLang),
                            color = PrimeGreenDark,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CenturyGothicFontFamily,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = AppStrings.get("device_overview_sub", currentLang),
                            color = PrimeTextLight,
                            fontSize = 10.sp
                        )
                    }
                }

                IconButton(
                    onClick = { isExpanded = !isExpanded },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = PrimeGreenDark,
                        modifier = Modifier.rotate(arrowRotation)
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = PrimeDivider)

                    // A. Main Controller
                    HardwareItemRow(
                        name = "ESP32-WROOM-32 Controller",
                        category = AppStrings.get("main_controller", currentLang),
                        desc = AppStrings.get("esp32_desc", currentLang),
                        icon = Icons.Filled.Memory,
                        status = if (isEspOnline) HardwareStatus.ONLINE else HardwareStatus.OFFLINE
                    )

                    // B. Soil Monitoring Sensors
                    HardwareItemRow(
                        name = "Soil NPK RS485 Probe",
                        category = AppStrings.get("soil_sensors", currentLang),
                        desc = AppStrings.get("npk_sensor_desc", currentLang),
                        icon = Icons.Filled.Grass,
                        status = if (liveData.npk.nitrogen > 0 || liveData.npk.phosphorus > 0) HardwareStatus.ONLINE else HardwareStatus.WARNING
                    )

                    // C. Water Quality Sensors
                    HardwareItemRow(
                        name = "DS18B20 Water Temperature",
                        category = AppStrings.get("water_sensors", currentLang),
                        desc = AppStrings.get("temp_sensor_desc", currentLang),
                        icon = Icons.Filled.Thermostat,
                        status = if (liveData.waterQuality.temperature > 0) HardwareStatus.ONLINE else HardwareStatus.WARNING
                    )

                    HardwareItemRow(
                        name = "Optical Turbidity Sensor",
                        category = AppStrings.get("water_sensors", currentLang),
                        desc = AppStrings.get("turbidity_sensor_desc", currentLang),
                        icon = Icons.Filled.Opacity,
                        status = if (liveData.waterQuality.turbidity >= 0) HardwareStatus.ONLINE else HardwareStatus.WARNING
                    )

                    HardwareItemRow(
                        name = "Analog pH Probe",
                        category = AppStrings.get("water_sensors", currentLang),
                        desc = AppStrings.get("ph_sensor_desc", currentLang),
                        icon = Icons.Filled.Science,
                        status = if (liveData.waterQuality.pH > 0) HardwareStatus.ONLINE else HardwareStatus.WARNING
                    )

                    // D. Irrigation Monitoring
                    HardwareItemRow(
                        name = "JSN-SR04T Ultrasonic Level",
                        category = AppStrings.get("irrigation_sensor", currentLang),
                        desc = AppStrings.get("ultrasonic_sensor_desc", currentLang),
                        icon = Icons.Filled.Water,
                        status = if (!isWaterError && liveData.waterLevel.distance > 0) HardwareStatus.ONLINE else HardwareStatus.ERROR
                    )

                    // E. Communication and Supporting
                    HardwareItemRow(
                        name = "2.4GHz Wi-Fi & Firebase RTDB",
                        category = AppStrings.get("comm_modules", currentLang),
                        desc = AppStrings.get("wifi_firebase_desc", currentLang),
                        icon = Icons.Filled.Wifi,
                        status = if (isEspOnline) HardwareStatus.ONLINE else HardwareStatus.OFFLINE
                    )

                    HardwareItemRow(
                        name = "Step-Down Regulator & Li-Ion",
                        category = AppStrings.get("comm_modules", currentLang),
                        desc = AppStrings.get("power_module_desc", currentLang),
                        icon = Icons.Filled.BatteryChargingFull,
                        status = HardwareStatus.ONLINE
                    )
                }
            }
        }
    }
}

enum class HardwareStatus(val label: String, val color: Color) {
    ONLINE("Online / Working", PrimeOptimalGreen),
    WARNING("Warning", PrimeLowYellow),
    ERROR("Error", PrimeErrorRed),
    OFFLINE("Offline", PrimeTextLight)
}

@Composable
fun HardwareItemRow(
    name: String,
    category: String,
    desc: String,
    icon: ImageVector,
    status: HardwareStatus
) {
    Surface(
        color = PrimeBgLight,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = PrimeCardWhite,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = PrimeGreen, modifier = Modifier.size(17.dp))
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = PrimeTextDark,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = desc,
                    color = PrimeTextMedium,
                    fontSize = 10.sp,
                    lineHeight = 13.sp
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                shape = RoundedCornerShape(4.dp),
                color = status.color.copy(alpha = 0.15f)
            ) {
                Text(
                    text = status.label.takeWhile { it != '/' }.trim(),
                    color = status.color,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmerCalendarFilterCard(
    selectedCalendar: Calendar,
    onSelectCalendar: (Calendar) -> Unit,
    isToday: Boolean
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val monthYearFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }
    val fullDateFormat = remember { SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()) }
    val dayAbbrFormat = remember { SimpleDateFormat("EEE", Locale.getDefault()) }

    // Compute the 7 consecutive days of the current week (starting Monday)
    val weekDays = remember(selectedCalendar.get(Calendar.WEEK_OF_YEAR), selectedCalendar.get(Calendar.YEAR)) {
        val cal = (selectedCalendar.clone() as Calendar).apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        (0..6).map { offset ->
            (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedCalendar.timeInMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val cal = Calendar.getInstance().apply { timeInMillis = millis }
                        onSelectCalendar(cal)
                    }
                    showDatePicker = false
                }) {
                    Text("OK", color = PrimeGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = PrimeTextLight)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Calendar Header: Calendar icon + Month Year on left, < > buttons on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable { showDatePicker = true }
                        .padding(vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = PrimeGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = monthYearFormat.format(selectedCalendar.time),
                        color = PrimeGreenDark,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CenturyGothicFontFamily
                    )
                    if (!isToday) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = PrimeLowYellow.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Historical Filter",
                                color = PrimeGoldDark,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val prevWeek = (selectedCalendar.clone() as Calendar).apply {
                                add(Calendar.DAY_OF_YEAR, -7)
                            }
                            onSelectCalendar(prevWeek)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        PrimeChevron(
                            PrimeChevronDirection.BACK,
                            PrimeGreen,
                            "Previous Week",
                            fontSize = 24.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            val nextWeek = (selectedCalendar.clone() as Calendar).apply {
                                add(Calendar.DAY_OF_YEAR, 7)
                            }
                            onSelectCalendar(nextWeek)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        PrimeChevron(
                            PrimeChevronDirection.FORWARD,
                            PrimeGreen,
                            "Next Week",
                            fontSize = 24.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 7 Days Horizontal Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                weekDays.forEach { dayCal ->
                    val isSelected = dayCal.get(Calendar.YEAR) == selectedCalendar.get(Calendar.YEAR) &&
                            dayCal.get(Calendar.DAY_OF_YEAR) == selectedCalendar.get(Calendar.DAY_OF_YEAR)

                    val todayCal = Calendar.getInstance()
                    val isDayToday = dayCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
                            dayCal.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) PrimeGreenDark else Color.Transparent)
                            .clickable { onSelectCalendar(dayCal) }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .widthIn(min = 36.dp)
                    ) {
                        Text(
                            text = dayAbbrFormat.format(dayCal.time).take(3).uppercase(),
                            color = if (isSelected) PrimeWhite.copy(alpha = 0.85f) else PrimeTextLight,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = dayCal.get(Calendar.DAY_OF_MONTH).toString(),
                            color = when {
                                isSelected -> PrimeWhite
                                isDayToday -> PrimeGreen
                                else -> PrimeTextDark
                            },
                            fontSize = 14.sp,
                            fontWeight = if (isSelected || isDayToday) FontWeight.Bold else FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

enum class AnalysisInterval(val label: String) {
    HOURLY("Hourly"),
    DAILY("Daily"),
    WEEKLY("Weekly")
}

enum class SensorTrendParam(val displayName: String, val unit: String) {
    NITROGEN("Nitrogen (N)", "mg/kg"),
    PHOSPHORUS("Phosphorus (P)", "mg/kg"),
    POTASSIUM("Potassium (K)", "mg/kg"),
    WATER_TEMP("Water Temp", "°C"),
    TURBIDITY("Turbidity", "NTU"),
    PH_LEVEL("pH Level", "pH"),
    WATER_LEVEL("Water Level", "cm")
}

@Composable
fun SensorTrendAnalysisCard(
    historyLogs: List<HourlyAverage>,
    selectedDateStr: String
) {
    var selectedParam by remember { mutableStateOf(SensorTrendParam.NITROGEN) }

    // Map logs to numeric points according to selected parameter
    val dataPoints = remember(historyLogs, selectedParam) {
        historyLogs.map { log ->
            val value = when (selectedParam) {
                SensorTrendParam.NITROGEN -> log.avgN
                SensorTrendParam.PHOSPHORUS -> log.avgP
                SensorTrendParam.POTASSIUM -> log.avgK
                SensorTrendParam.WATER_TEMP -> log.avgTemp
                SensorTrendParam.TURBIDITY -> log.avgTurbidity
                SensorTrendParam.PH_LEVEL -> log.avgPh
                SensorTrendParam.WATER_LEVEL -> log.avgWaterLvl
            }
            val timeLabel = if (log.time.isNotBlank()) log.time else log.timeframe
            timeLabel to value
        }
    }

    val values = dataPoints.map { it.second }
    val minVal = values.minOrNull() ?: 0f
    val maxVal = values.maxOrNull() ?: 0f
    val avgVal = if (values.isNotEmpty()) values.average().toFloat() else 0f

    fun formatVal(v: Float): String {
        return if (selectedParam in listOf(SensorTrendParam.WATER_TEMP, SensorTrendParam.PH_LEVEL, SensorTrendParam.WATER_LEVEL)) {
            String.format(Locale.US, "%.1f", v)
        } else {
            v.toInt().toString()
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Card Header: Trend icon + "Trend and Analysis"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = PrimeGreenPale,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.ShowChart,
                            contentDescription = null,
                            tint = PrimeGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Trend and Analysis",
                    color = PrimeGreenDark,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    fontFamily = CenturyGothicFontFamily
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Horizontally Scrollable Parameter Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SensorTrendParam.values().forEach { param ->
                    val isSelected = selectedParam == param
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) PrimeGreenDark else PrimeGreenPale,
                        modifier = Modifier
                            .clickable { selectedParam = param }
                    ) {
                        Text(
                            text = param.displayName,
                            color = if (isSelected) PrimeWhite else PrimeGreenDark,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (historyLogs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PrimeGreenPale.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(28.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ShowChart,
                            contentDescription = null,
                            tint = PrimeTextLight,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No historical telemetry recorded for this period.",
                            color = PrimeTextMedium,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                // Summary Values Row (Min, Avg, Max)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = "Min",
                            color = PrimeTextLight,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${formatVal(minVal)} ${selectedParam.unit}",
                            color = PrimeTextDark,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Average",
                            color = PrimeGreenDark,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${formatVal(avgVal)} ${selectedParam.unit}",
                            color = PrimeGreenDark,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = CenturyGothicFontFamily
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Max",
                            color = PrimeTextLight,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${formatVal(maxVal)} ${selectedParam.unit}",
                            color = PrimeTextDark,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Clean Line Chart with gradient fill & data points
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PrimeGreenPale.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val width = size.width
                        val height = size.height
                        val bottomY = height - 16.dp.toPx()
                        val topY = 10.dp.toPx()
                        val chartHeight = bottomY - topY

                        if (values.size == 1) {
                            val cx = width / 2f
                            val cy = (topY + bottomY) / 2f
                            drawCircle(color = PrimeGreenDark, radius = 5.dp.toPx(), center = Offset(cx, cy))
                            drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
                        } else if (values.size > 1) {
                            val range = if (maxVal - minVal < 0.01f) 1f else (maxVal - minVal)
                            val stepX = width / (values.size - 1)

                            val points = values.mapIndexed { idx, v ->
                                val norm = (v - minVal) / range
                                val px = idx * stepX
                                val py = bottomY - (norm * chartHeight)
                                Offset(px, py)
                            }

                            // Fill path
                            val fillPath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    lineTo(points[i].x, points[i].y)
                                }
                                lineTo(points.last().x, bottomY)
                                lineTo(points.first().x, bottomY)
                                close()
                            }

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        PrimeGreen.copy(alpha = 0.35f),
                                        Color.Transparent
                                    ),
                                    startY = topY,
                                    endY = bottomY
                                )
                            )

                            // Line path
                            val strokePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    lineTo(points[i].x, points[i].y)
                                }
                            }

                            drawPath(
                                path = strokePath,
                                color = PrimeGreenDark,
                                style = Stroke(
                                    width = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )

                            // Circular data-point markers
                            points.forEach { pt ->
                                drawCircle(
                                    color = PrimeGreenDark,
                                    radius = 4.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 2.dp.toPx(),
                                    center = pt
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // X-Axis Timestamp labels
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = dataPoints.firstOrNull()?.first ?: "",
                        color = PrimeTextLight,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (dataPoints.size > 2) {
                        Text(
                            text = dataPoints[dataPoints.size / 2].first,
                            color = PrimeTextLight,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Text(
                        text = dataPoints.lastOrNull()?.first ?: "",
                        color = PrimeTextLight,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}


