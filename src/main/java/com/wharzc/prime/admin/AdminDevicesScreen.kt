package com.wharzc.prime.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wharzc.prime.theme.*
import com.wharzc.prime.viewmodel.AdminHardwareDevice
import com.wharzc.prime.viewmodel.AdminViewModel
import com.wharzc.prime.viewmodel.ConnectivityStatus
import com.wharzc.prime.viewmodel.HourlyAverage

enum class DevicesTabMode(val label: String) {
    LIST("Devices"),
    MAP("Deployment Map")
}

@Composable
fun AdminMaintenanceScreen(
    viewModel: AdminViewModel,
    selectedDeviceId: String?,
    onClearSelectedDevice: () -> Unit,
    onOpenDeviceDetails: (String) -> Unit,
    onOpenMonitoringForNode: (String) -> Unit
) {
    val devices by viewModel.devices.collectAsState()
    var selectedComponent by remember { mutableStateOf<Pair<String, String>?>(null) }
    val selectedComponentDevice = selectedComponent?.first?.let { nodeId -> devices.find { it.nodeId == nodeId } }
    val selectedComponentHealth = selectedComponentDevice?.components?.find { it.name == selectedComponent?.second }
    val maintenanceHistory by viewModel.maintenanceHistoryLogs.collectAsState()
    val loadingHistory by viewModel.isLoadingMaintenanceHistory.collectAsState()
    val historyError by viewModel.maintenanceHistoryError.collectAsState()

    BackHandler(enabled = selectedComponent != null) {
        selectedComponent = null
    }

    LaunchedEffect(selectedComponent?.first) {
        selectedComponent?.first?.let(viewModel::loadMaintenanceHistory)
    }
    LaunchedEffect(selectedDeviceId) {
        selectedComponent = null
    }

    when {
        selectedComponentDevice != null && selectedComponentHealth != null -> {
            AdminMaintenanceComponentDetails(
                device = selectedComponentDevice,
                component = selectedComponentHealth,
                history = maintenanceHistory,
                isLoadingHistory = loadingHistory,
                historyError = historyError,
                onBack = { selectedComponent = null },
                onOpenMonitoring = { onOpenMonitoringForNode(selectedComponentDevice.nodeId) }
            )
        }
        selectedDeviceId != null -> {
            val device = devices.find { it.nodeId == selectedDeviceId }
            if (device == null) {
                MaintenanceScaffold {
                    Text("No registered monitoring device was found.", color = PrimeTextLight, fontSize = 13.sp)
                }
            } else {
                AdminMaintenanceDeviceDetails(
                    device = device,
                    onBack = onClearSelectedDevice,
                    onSelectComponent = { component ->
                        selectedComponent = device.nodeId to component.name
                    },
                    onOpenMonitoring = { onOpenMonitoringForNode(device.nodeId) }
                )
            }
        }
        else -> {
            val working = devices.sumOf { device -> device.components.count { it.isHealthy == true } }
            val warning = devices.sumOf { device -> device.components.count { it.isError || it.isHealthy == false } }
            val unknown = devices.sumOf { device -> device.components.count { it.isHealthy == null && !it.isError } }
            val lastUpdated = devices.map { it.lastValidTimestamp }.filter { it.isNotBlank() }.maxOrNull()

            LazyColumn(
                modifier = Modifier.fillMaxSize().background(PrimeBgScreen).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)
            ) {
                item {
                    Column {
                        Text(
                            "Maintenance",
                            color = PrimeGreenDark,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = CenturyGothicFontFamily
                        )
                        Text(
                            "Check the condition of PRIME's monitoring hardware and sensors.",
                            color = PrimeTextMedium,
                            fontSize = 11.5.sp
                        )
                    }
                }
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Maintenance Summary", color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Working components: $working", color = PrimeOptimalGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Components with warnings: $warning", color = PrimeGoldDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Status unknown: $unknown", color = PrimeTextMedium, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Last updated: ${lastUpdated ?: "Last update unavailable"}", color = PrimeTextLight, fontSize = 10.5.sp)
                        }
                    }
                }
                if (devices.isEmpty()) {
                    item { Text("No registered monitoring devices were found.", color = PrimeTextLight, fontSize = 13.sp) }
                } else {
                    items(devices, key = { it.nodeId }) { device ->
                        AdminMaintenanceDeviceCard(
                            device = device,
                            onClick = { onOpenDeviceDetails(device.nodeId) }
                        )
                        device.components.forEach { component ->
                            AdminMaintenanceComponentCard(
                                nodeId = device.nodeId,
                                component = component,
                                device = device,
                                onClick = { selectedComponent = device.nodeId to component.name }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintenanceScaffold(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(PrimeBgScreen).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun AdminMaintenanceDeviceCard(
    device: AdminHardwareDevice,
    onClick: () -> Unit
) {
    val status = when (device.connectivityStatus) {
        ConnectivityStatus.ONLINE -> "Working Normally"
        ConnectivityStatus.OFFLINE -> "Disconnected"
        ConnectivityStatus.UNKNOWN -> "Status Unknown"
    }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Router, contentDescription = null, tint = PrimeGreenDark)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(device.nodeId, color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(device.hardwareModel, color = PrimeTextLight, fontSize = 10.5.sp)
                Text("Operating Status: $status", color = maintenanceConditionColor(status), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            }
            PrimeChevron(PrimeChevronDirection.FORWARD, PrimeGreenDark, "View device details", fontSize = 24.sp)
        }
    }
}

@Composable
private fun AdminMaintenanceDeviceDetails(
    device: AdminHardwareDevice,
    onBack: () -> Unit,
    onSelectComponent: (com.wharzc.prime.viewmodel.SensorComponentHealth) -> Unit,
    onOpenMonitoring: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(PrimeBgScreen).padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    PrimeChevron(PrimeChevronDirection.BACK, PrimeGreenDark, "Back", fontSize = 24.sp)
                }
                Column {
                    Text("Device Details", color = PrimeGreenDark, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text(device.nodeId, color = PrimeTextMedium, fontSize = 11.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = PrimeCardWhite), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(device.hardwareModel, color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Operating Status: ${when (device.connectivityStatus) {
                        ConnectivityStatus.ONLINE -> "Working Normally"
                        ConnectivityStatus.OFFLINE -> "Disconnected"
                        ConnectivityStatus.UNKNOWN -> "Status Unknown"
                    }}", color = maintenanceConditionColor(when (device.connectivityStatus) {
                        ConnectivityStatus.ONLINE -> "Working Normally"
                        ConnectivityStatus.OFFLINE -> "Disconnected"
                        ConnectivityStatus.UNKNOWN -> "Status Unknown"
                    }), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text(
                        "Last Activity: ${device.lastValidTimestamp.ifBlank { "Unavailable" }}",
                        color = PrimeTextMedium,
                        fontSize = 11.sp
                    )
                    OutlinedButton(onClick = onOpenMonitoring) {
                        Text("Open Monitoring", color = PrimeGreenDark)
                    }
                }
            }
        }
        item {
            Text("Hardware Components", color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        items(device.components, key = { it.name }) { component ->
            AdminMaintenanceComponentCard(
                nodeId = device.nodeId,
                component = component,
                device = device,
                onClick = { onSelectComponent(component) }
            )
        }
    }
}

@Composable
private fun AdminMaintenanceComponentCard(
    nodeId: String,
    component: com.wharzc.prime.viewmodel.SensorComponentHealth,
    device: AdminHardwareDevice? = null,
    onClick: () -> Unit
) {
    val condition = maintenanceCondition(component, device)
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Memory, contentDescription = null, tint = PrimeGreenDark, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(component.name, color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                Text("$nodeId • ${component.modelOrProtocol}", color = PrimeTextLight, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Status: $condition", color = maintenanceConditionColor(condition), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                Text(component.reportedReading, color = PrimeTextMedium, fontSize = 10.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            PrimeChevron(PrimeChevronDirection.FORWARD, PrimeGreenDark, "View component details", fontSize = 24.sp)
        }
    }
}

@Composable
private fun AdminMaintenanceComponentDetails(
    device: AdminHardwareDevice,
    component: com.wharzc.prime.viewmodel.SensorComponentHealth,
    history: List<HourlyAverage>,
    isLoadingHistory: Boolean,
    historyError: String?,
    onBack: () -> Unit,
    onOpenMonitoring: () -> Unit
) {
    val isController = component.name == "ESP32 Microcontroller"
    val componentHistory = if (isController) history.filter { it.isOffline } else emptyList()
    val lastReading = maintenanceLastReading(component, history)
    val condition = maintenanceCondition(component, device)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(PrimeBgScreen).padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    PrimeChevron(PrimeChevronDirection.BACK, PrimeGreenDark, "Back", fontSize = 24.sp)
                }
                Column {
                    Text(component.name, color = PrimeGreenDark, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${device.nodeId} • ${component.modelOrProtocol}", color = PrimeTextMedium, fontSize = 10.5.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = PrimeCardWhite), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    MaintenanceDetailRow("Function", component.function.ifBlank { "Function information unavailable." })
                    MaintenanceDetailRow("Current condition", condition)
                    MaintenanceDetailRow("Last available reading", lastReading)
                    MaintenanceDetailRow(
                        if (isController) "Last communication" else "Last node communication",
                        device.lastValidTimestamp.ifBlank { "Unavailable" }
                    )
                    if (component.isError) {
                        Text(
                            "Recorded warning: ${maintenanceWarning(component, device)}",
                            color = PrimeGoldDark,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            maintenanceTroubleshooting(component),
                            color = PrimeTextMedium,
                            fontSize = 11.sp
                        )
                    } else if (isController && device.connectivityStatus == ConnectivityStatus.OFFLINE) {
                        Text(
                            "The monitoring node is not reporting. Sensor condition cannot be confirmed while the node is disconnected.",
                            color = PrimeTextMedium,
                            fontSize = 11.sp
                        )
                        Text(
                            "Check device power and network connectivity, then confirm that it is reporting again.",
                            color = PrimeTextMedium,
                            fontSize = 11.sp
                        )
                    } else if (!isController && component.isHealthy == null && !component.isError) {
                        Text(
                            if (component.name == "GPS Location Module") {
                                "A current location is not available. Check the module's installation and location signal."
                            } else {
                                "The sensor has not provided a valid reading. Check the device connection and sensor installation."
                            },
                            color = PrimeTextMedium,
                            fontSize = 11.sp
                        )
                    }
                    OutlinedButton(onClick = onOpenMonitoring) {
                        Text("Open Monitoring", color = PrimeGreenDark)
                    }
                }
            }
        }
        item {
            Text("Component History", color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        when {
            isLoadingHistory -> item { Text("Loading component history...", color = PrimeTextLight, fontSize = 12.sp) }
            historyError != null -> item {
                Text(
                    "Component history could not be loaded. Please try again later.",
                    color = PrimeErrorRed,
                    fontSize = 12.sp
                )
            }
            componentHistory.isEmpty() -> item { Text("No maintenance history available.", color = PrimeTextLight, fontSize = 12.sp) }
            else -> items(componentHistory, key = { "${it.date}_${it.time}_${it.hashCode()}" }) { log ->
                Card(colors = CardDefaults.cardColors(containerColor = PrimeCardWhite), shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Disconnected", color = PrimeGoldDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(
                            listOf(log.date, log.time.ifBlank { log.timeframe }).filter { it.isNotBlank() }.joinToString(" • "),
                            color = PrimeTextMedium,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintenanceDetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = PrimeTextLight, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = PrimeTextDark, fontSize = 11.5.sp)
    }
}

private fun maintenanceCondition(
    component: com.wharzc.prime.viewmodel.SensorComponentHealth,
    device: AdminHardwareDevice? = null
): String = when {
    component.isError -> "Warning"
    component.name == "ESP32 Microcontroller" &&
        (device?.connectivityStatus == ConnectivityStatus.OFFLINE || component.status == "Offline") -> "Disconnected"
    component.name != "ESP32 Microcontroller" && device?.connectivityStatus == ConnectivityStatus.OFFLINE -> "Status Unknown"
    component.isHealthy == true -> "Working Normally"
    component.isHealthy == false -> "Warning"
    else -> "Status Unknown"
}

private fun maintenanceConditionColor(condition: String) = when (condition) {
    "Working Normally" -> PrimeOptimalGreen
    "Warning" -> PrimeGoldDark
    "Disconnected" -> PrimeErrorRed
    else -> PrimeTextMedium
}

private fun maintenanceLastReading(component: com.wharzc.prime.viewmodel.SensorComponentHealth, history: List<HourlyAverage>): String {
    if (component.reportedReading != "No reading recorded") return component.reportedReading
    val latest = history.asReversed().firstOrNull { log ->
        when (component.name) {
            "Soil NPK Sensor" -> log.avgN > 0f && log.avgP > 0f && log.avgK > 0f
            "Water Temperature Probe" -> log.avgTemp > 0f
            "Water pH Sensor" -> log.avgPh > 0f
            "Optical Turbidity Sensor" -> log.avgTurbidity > 0f
            "Ultrasonic Water Level Sensor" -> log.avgWaterLvl > 0f
            else -> false
        }
    } ?: return "No reading recorded"
    return when (component.name) {
        "Soil NPK Sensor" -> "N:${latest.avgN.toInt()} P:${latest.avgP.toInt()} K:${latest.avgK.toInt()} mg/kg"
        "Water Temperature Probe" -> String.format(java.util.Locale.US, "%.1f °C", latest.avgTemp)
        "Water pH Sensor" -> String.format(java.util.Locale.US, "pH %.2f", latest.avgPh)
        "Optical Turbidity Sensor" -> "${latest.avgTurbidity.toInt()} NTU"
        "Ultrasonic Water Level Sensor" -> String.format(java.util.Locale.US, "%.1f cm", latest.avgWaterLvl)
        else -> "No reading recorded"
    }
}

private fun maintenanceWarning(
    component: com.wharzc.prime.viewmodel.SensorComponentHealth,
    device: AdminHardwareDevice
): String = when (component.name) {
    "Ultrasonic Water Level Sensor" -> device.sensorErrorSummary ?: component.status
    "Water pH Sensor" -> "The recorded pH value is outside the sensor's valid 0–14 range."
    else -> device.sensorErrorSummary ?: component.status
}

private fun maintenanceTroubleshooting(component: com.wharzc.prime.viewmodel.SensorComponentHealth): String = when (component.name) {
    "Ultrasonic Water Level Sensor" -> "Check the probe cable and power, clear any obstruction, and confirm the sensor reports a valid distance."
    "Water pH Sensor" -> "Inspect and clean the probe, verify calibration, and compare with a known pH reference solution."
    else -> "Inspect the component's power, wiring, and installation, then verify its next reported reading."
}

@Composable
fun AdminDevicesScreen(
    viewModel: AdminViewModel,
    initialMode: DevicesTabMode = DevicesTabMode.LIST,
    selectedDeviceId: String? = null,
    focusMapNodeId: String? = null,
    onSelectDevice: (String?) -> Unit = {},
    onOpenMonitoringForNode: (String) -> Unit = {},
    onOpenFarmerDetails: (String) -> Unit = {},
    showMapTools: Boolean = true
) {
    val devices by viewModel.devices.collectAsState()
    val isLoading by viewModel.isLoadingDevices.collectAsState()
    val errorMsg by viewModel.devicesError.collectAsState()

    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var activeFocusNodeId by remember(focusMapNodeId) { mutableStateOf(focusMapNodeId) }
    var internallySelectedDeviceId by remember { mutableStateOf<String?>(null) }

    val selectedDevice = remember(devices, selectedDeviceId, internallySelectedDeviceId) {
        (selectedDeviceId ?: internallySelectedDeviceId)?.let { id -> devices.find { it.nodeId == id } }
    }

    if (selectedDevice != null) {
        AdminDeviceDetailsScreen(
            device = selectedDevice,
            viewModel = viewModel,
            onBack = {
                internallySelectedDeviceId = null
                onSelectDevice(null)
            },
            onOpenMonitoring = { onOpenMonitoringForNode(selectedDevice.nodeId) },
            onOpenOnMap = {
                activeFocusNodeId = selectedDevice.nodeId
                onSelectDevice(null)
                mode = DevicesTabMode.MAP
            },
            onOpenFarmer = { fid -> onOpenFarmerDetails(fid) },
            showMapActions = showMapTools
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrimeBgScreen)
            .padding(horizontal = 14.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Devices",
                    color = PrimeGreenDark,
                    fontSize = 18.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = CenturyGothicFontFamily
                )
                Text(
                    text = "Registered hardware and component conditions",
                    color = PrimeTextMedium,
                    fontSize = 11.5.sp
                )
            }

            if (showMapTools) Surface(shape = RoundedCornerShape(18.dp), color = PrimeGreenPale) {
                Row(modifier = Modifier.padding(3.dp)) {
                    DevicesTabMode.values().forEach { tabMode ->
                        val isSel = mode == tabMode
                        Surface(
                            onClick = { mode = tabMode },
                            shape = RoundedCornerShape(15.dp),
                            color = if (isSel) PrimeGreenDark else androidx.compose.ui.graphics.Color.Transparent
                        ) {
                            Text(
                                text = tabMode.label,
                                color = if (isSel) PrimeWhite else PrimeGreenDark,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (showMapTools && mode == DevicesTabMode.MAP) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    AdminMultiDeviceLeafletMap(
                        devices = devices,
                        focusNodeId = activeFocusNodeId,
                        onOpenDeviceDetails = { nodeId -> onSelectDevice(nodeId) },
                        onOpenFarmerDetails = onOpenFarmerDetails
                    )
                }
            }
        } else {
            when {
                isLoading && devices.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = PrimeGreen)
                    }
                }
                errorMsg != null && devices.isEmpty() -> {
                    Card(colors = CardDefaults.cardColors(containerColor = PrimeCardWhite), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = PrimeErrorRed, modifier = Modifier.size(30.dp))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Unable to load registered hardware. Please try again later.",
                                color = PrimeTextDark,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                devices.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("No registered hardware devices are available.", color = PrimeTextLight, fontSize = 14.sp)
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(devices, key = { it.nodeId }) { device ->
                            val connColor = when (device.connectivityStatus) {
                                ConnectivityStatus.ONLINE -> PrimeOptimalGreen
                                ConnectivityStatus.OFFLINE -> PrimeHighRed
                                ConnectivityStatus.UNKNOWN -> PrimeTextMedium
                            }

                            Card(
                                onClick = {
                                    internallySelectedDeviceId = device.nodeId
                                    onSelectDevice(device.nodeId)
                                },
                                colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                                shape = RoundedCornerShape(14.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Surface(shape = CircleShape, color = PrimeGreenPale, modifier = Modifier.size(36.dp)) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Filled.Router, contentDescription = null, tint = PrimeGreenDark, modifier = Modifier.size(19.dp))
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(device.nodeId, color = PrimeGreenDark, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                                Text(
                                                    text = "Farmer: ${device.assignedFarmerName ?: "Unassigned"}",
                                                    color = PrimeTextMedium,
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }

                                        Surface(shape = RoundedCornerShape(6.dp), color = connColor.copy(alpha = 0.14f)) {
                                            Text(
                                                text = when (device.connectivityStatus) {
                                                    ConnectivityStatus.ONLINE -> "Connected"
                                                    ConnectivityStatus.OFFLINE -> "Disconnected"
                                                    ConnectivityStatus.UNKNOWN -> "Status Unknown"
                                                },
                                                color = connColor,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = "Device Type: ${device.hardwareModel}",
                                        color = PrimeTextDark,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Last Activity: ${device.lastValidTimestamp.ifBlank { "Unavailable" }}",
                                        color = PrimeTextLight,
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = "Assigned Location: ${device.registeredDeploymentAddress ?: device.deploymentAddress ?: "Unavailable"}",
                                        color = PrimeTextMedium,
                                        fontSize = 11.sp
                                    )

                                    if (device.hasSensorError && device.sensorErrorSummary != null) {
                                        Surface(color = PrimeErrorRed.copy(alpha = 0.10f), shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "⚠️ ${device.sensorErrorSummary}",
                                                color = PrimeErrorRed,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onOpenMonitoringForNode(device.nodeId) },
                                            colors = ButtonDefaults.buttonColors(containerColor = PrimeGreenDark),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 12.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("View Monitoring", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        if (showMapTools) {
                                            OutlinedButton(
                                                onClick = {
                                                    activeFocusNodeId = device.nodeId
                                                    mode = DevicesTabMode.MAP
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("View on Map", color = PrimeGreenDark, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminDeviceDetailsScreen(
    device: AdminHardwareDevice,
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onOpenMonitoring: () -> Unit,
    onOpenOnMap: () -> Unit,
    onOpenFarmer: (String) -> Unit,
    showMapActions: Boolean = true
) {
    var selectedComponentName by remember { mutableStateOf<String?>(null) }
    val selectedComponent = selectedComponentName?.let { name -> device.components.find { it.name == name } }
    val history by viewModel.maintenanceHistoryLogs.collectAsState()
    val isLoadingHistory by viewModel.isLoadingMaintenanceHistory.collectAsState()
    val historyError by viewModel.maintenanceHistoryError.collectAsState()

    BackHandler(enabled = selectedComponent != null) {
        selectedComponentName = null
    }
    LaunchedEffect(device.nodeId, selectedComponentName) {
        if (selectedComponentName != null) viewModel.loadMaintenanceHistory(device.nodeId)
    }
    if (selectedComponent != null) {
        AdminMaintenanceComponentDetails(
            device = device,
            component = selectedComponent,
            history = history,
            isLoadingHistory = isLoadingHistory,
            historyError = historyError,
            onBack = { selectedComponentName = null },
            onOpenMonitoring = onOpenMonitoring
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(PrimeBgScreen)) {
        Surface(color = PrimeCardWhite, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    PrimeChevron(PrimeChevronDirection.BACK, PrimeGreenDark, "Back", fontSize = 24.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.nodeId, color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Registered PRIME hardware", color = PrimeTextLight, fontSize = 11.sp)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Device Information", color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        HorizontalDivider(color = PrimeDivider)
                        MaintenanceDetailRow("Device Name", device.nodeId)
                        MaintenanceDetailRow("Device Type", device.hardwareModel)
                        MaintenanceDetailRow(
                            "Connection Status",
                            when (device.connectivityStatus) {
                                ConnectivityStatus.ONLINE -> "Connected"
                                ConnectivityStatus.OFFLINE -> "Disconnected"
                                ConnectivityStatus.UNKNOWN -> "Status Unknown"
                            }
                        )
                        MaintenanceDetailRow("Last Activity", device.lastValidTimestamp.ifBlank { "Unavailable" })
                        MaintenanceDetailRow(
                            "Assigned Location",
                            device.registeredDeploymentAddress ?: device.deploymentAddress ?: "Unavailable"
                        )
                        if (device.assignedFarmerId != null) {
                            Text(
                                text = "Assigned Farmer: ${device.assignedFarmerName ?: device.assignedFarmerId} (Tap to inspect)",
                                color = PrimeGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onOpenFarmer(device.assignedFarmerId) }
                            )
                        } else {
                            Text("Assigned Farmer: Unassigned", color = PrimeTextLight, fontSize = 12.sp)
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenMonitoring,
                                colors = ButtonDefaults.buttonColors(containerColor = PrimeGreenDark),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Monitoring", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            if (showMapActions) {
                                OutlinedButton(
                                    onClick = onOpenOnMap,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("View on Map", color = PrimeGreenDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PrimeCardWhite),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Component Condition", color = PrimeGreenDark, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        Text(
                            text = "Each component's condition is based on its own reported readings.",
                            color = PrimeTextLight,
                            fontSize = 10.5.sp
                        )

                        device.components.forEach { comp ->
                            AdminMaintenanceComponentCard(
                                nodeId = device.nodeId,
                                component = comp,
                                device = device,
                                onClick = { selectedComponentName = comp.name }
                            )
                        }
                        if (device.hasSensorError) {
                            Surface(
                                color = PrimeGoldDark.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Reported Problem: ${device.sensorErrorSummary ?: "A sensor reported a problem."}",
                                    color = PrimeTextDark,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        } else {
                            Text(
                                "No maintenance history available.",
                                color = PrimeTextLight,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
