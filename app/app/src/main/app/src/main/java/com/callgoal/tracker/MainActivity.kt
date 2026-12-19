package com.callgoal.tracker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*

data class CallEntry(
    val number: String,
    val timestamp: Long,
    val durationSeconds: Long,
    val isAnswered: Boolean
)

enum class ReportPeriod(val label: String) {
    DAY("День"),
    WEEK("Неделя"),
    MONTH("Месяц"),
    YEAR("Год")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1A73E8),
                    background = Color(0xFFF4F6F9),
                    surface = Color.White
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CallTrackerApp()
                }
            }
        }
    }
}

@Composable
fun CallTrackerApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("call_goal_prefs", Context.MODE_PRIVATE) }

    var dailyGoalMinutes by remember {
        mutableIntStateOf(prefs.getInt("daily_goal_minutes", 100))
    }
    var selectedPeriod by remember { mutableStateOf(ReportPeriod.DAY) }
    var calls by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermission = result[Manifest.permission.READ_CALL_LOG] == true
        if (hasPermission) {
            calls = loadOutgoingCalls(context, selectedPeriod)
        }
    }

    LaunchedEffect(hasPermission, selectedPeriod) {
        if (hasPermission) {
            calls = loadOutgoingCalls(context, selectedPeriod)
        }
    }

    val totalCalls = calls.size
    val answeredCalls = calls.filter { it.isAnswered }
    val missedCalls = calls.filter { !it.isAnswered }
    val totalDurationSec = answeredCalls.sumOf { it.durationSeconds }
    val totalMinutes = (totalDurationSec / 60).toInt()
    val goalTargetMinutes = when (selectedPeriod) {
        ReportPeriod.DAY -> dailyGoalMinutes
        ReportPeriod.WEEK -> dailyGoalMinutes * 5
        ReportPeriod.MONTH -> dailyGoalMinutes * 22
        ReportPeriod.YEAR -> dailyGoalMinutes * 260
    }
    val progress = (totalMinutes.toFloat() / goalTargetMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F9))
            .padding(16.dp)
    ) {
        Text(
            text = "CallGoal Tracker",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1F2937)
        )
        Text(
            text = "Учёт только реального времени разговора",
            fontSize = 13.sp,
            color = Color(0xFF6B7280)
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (!hasPermission) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Нужен доступ к журналу звонков",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Приложение считывает только исходящие вызовы, чтобы автоматически считать длительность разговоров и недозвоны.",
                        fontSize = 13.sp,
                        color = Color(0xFF4B5563)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val perms = mutableListOf(Manifest.permission.READ_CALL_LOG)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                perms.add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            permissionLauncher.launch(perms.toTypedArray())
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Разрешить доступ")
                    }
                }
            }
            return@Column
        }

        // Переключатель периодов
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReportPeriod.entries.forEach { period ->
                val isSelected = selectedPeriod == period
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedPeriod = period },
                    label = { Text(period.label, fontSize = 12.sp) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Карточка прогресса и сводки
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Прогресс (${selectedPeriod.label})",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "${formatDuration(totalDurationSec)} / $goalTargetMinutes мин",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1A73E8)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = if (progress >= 1f) Color(0xFF10B981) else Color(0xFF1A73E8),
                    trackColor = Color(0xFFE5E7EB)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatBox("Всего", "$totalCalls", Color(0xFF1F2937))
                    StatBox("Состоялись", "${answeredCalls.size}", Color(0xFF10B981))
                    StatBox("Не дозвон", "${missedCalls.size}", Color(0xFFEF4444))
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Настройка дневной цели
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Цель в день", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("$dailyGoalMinutes мин", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Slider(
                    value = dailyGoalMinutes.toFloat(),
                    onValueChange = {
                        dailyGoalMinutes = it.toInt()
                        prefs.edit().putInt("daily_goal_minutes", dailyGoalMinutes).apply()
                    },
                    valueRange = 10f..300f,
                    steps = 28
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Исходящие звонки ($totalCalls)",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
            TextButton(onClick = { calls = loadOutgoingCalls(context, selectedPeriod) }) {
                Text("Обновить")
            }
        }

        // Список исходящих номеров
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(calls) { entry ->
                CallRow(entry)
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 12.sp, color = Color(0xFF6B7280))
    }
}

@Composable
private fun CallRow(entry: CallEntry) {
    val dateFormat = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(entry.number.ifBlank { "Скрытый номер" }, fontWeight = FontWeight.Medium)
                Text(
                    dateFormat.format(Date(entry.timestamp)),
                    fontSize = 12.sp,
                    color = Color(0xFF6B7280)
                )
            }
            Text(
                text = if (entry.isAnswered) formatDuration(entry.durationSeconds) else "Не дозвон",
                fontWeight = FontWeight.SemiBold,
                color = if (entry.isAnswered) Color(0xFF10B981) else Color(0xFFEF4444),
                fontSize = 14.sp
            )
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins >= 60) {
        val hours = mins / 60
        val remMins = mins % 60
        String.format(Locale.getDefault(), "%dч %02dм", hours, remMins)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
    }
}

private fun loadOutgoingCalls(context: Context, period: ReportPeriod): List<CallEntry> {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)

    when (period) {
        ReportPeriod.DAY -> Unit
        ReportPeriod.WEEK -> cal.add(Calendar.DAY_OF_YEAR, -6)
        ReportPeriod.MONTH -> cal.set(Calendar.DAY_OF_MONTH, 1)
        ReportPeriod.YEAR -> cal.set(Calendar.DAY_OF_YEAR, 1)
    }

    val startMillis = cal.timeInMillis
    val result = mutableListOf<CallEntry>()

    val projection = arrayOf(
        CallLog.Calls.NUMBER,
        CallLog.Calls.DATE,
        CallLog.Calls.DURATION,
        CallLog.Calls.TYPE
    )
    val selection = "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.TYPE} = ?"
    val selectionArgs = arrayOf(
        startMillis.toString(),
        CallLog.Calls.OUTGOING_TYPE.toString()
    )
    val sortOrder = "${CallLog.Calls.DATE} DESC"

    try {
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val numberIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
            val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
            val durationIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)

            while (cursor.moveToNext()) {
                val number = if (numberIdx >= 0) cursor.getString(numberIdx) ?: "" else ""
                val timestamp = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                val duration = if (durationIdx >= 0) cursor.getLong(durationIdx) else 0L
                result.add(
                    CallEntry(
                        number = number,
                        timestamp = timestamp,
                        durationSeconds = duration,
                        isAnswered = duration > 0L
                    )
                )
            }
        }
    } catch (_: SecurityException) {
        return emptyList()
    }

    return result
}
