package com.trimetric.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import com.trimetric.app.data.MetricEntity
import com.trimetric.app.data.BackupMergeResult
import com.trimetric.app.data.MetricBackup
import com.trimetric.app.data.MetricBackupRepository
import com.trimetric.app.data.TriMetricDatabase
import com.trimetric.app.health.HealthConnectRepository
import com.trimetric.app.health.BackgroundSyncScheduler
import com.trimetric.app.importer.ScreenshotOcr
import kotlinx.coroutines.launch
import java.util.Locale

private val Lime = Color(0xFFC2F500)
private val Bg = Color(0xFF080A09)
private val SurfaceDark = Color(0xFF171C19)
private val SurfaceRaised = Color(0xFF202722)
private val Muted = Color(0xFF9AA39B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TriMetricApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TriMetricApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { TriMetricDatabase.get(context) }
    val dao = remember { db.metricDao() }
    val hc = remember { HealthConnectRepository(context, dao) }
    val recent by dao.observeRecent().collectAsState(initial = emptyList())
    var selectedTab by remember { mutableStateOf("Главная") }
    var status by remember { mutableStateOf("Локальное хранилище готово") }
    var parsed by remember { mutableStateOf<com.trimetric.app.importer.ScreenshotParseResult?>(null) }
    var chosenUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var sourceOverride by remember { mutableStateOf("WHOOP") }
    var isScanning by remember { mutableStateOf(false) }
    var pendingBackup by remember { mutableStateOf<MetricBackup?>(null) }
    var isBackupBusy by remember { mutableStateOf(false) }
    val ocr = remember { ScreenshotOcr() }
    val backupRepository = remember { MetricBackupRepository(dao) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            chosenUri = uri
            isScanning = true
            scope.launch {
                try {
                    parsed = ocr.scan(context, uri)
                    sourceOverride = parsed?.sourceGuess?.takeIf { it != "Не определён" } ?: "WHOOP"
                    status = "Скриншот распознан. Проверь данные перед сохранением."
                } catch (e: Exception) {
                    status = "Не удалось прочитать изображение: ${e.localizedMessage ?: "ошибка OCR"}"
                } finally { isScanning = false }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        status = if (granted.containsAll(HealthConnectRepository.permissions)) { BackgroundSyncScheduler.schedule(context); "Доступ Health Connect предоставлен. Фоновая проверка запланирована." } else "Разрешены не все категории данных"
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBackupBusy = true
                try {
                    val output = requireNotNull(context.contentResolver.openOutputStream(uri))
                    val count = backupRepository.exportTo(output)
                    status = "Экспортировано измерений: $count. Исходный текст OCR не включён."
                } catch (e: Exception) {
                    status = "Не удалось создать резервную копию: ${e.localizedMessage ?: "ошибка файла"}"
                } finally {
                    isBackupBusy = false
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBackupBusy = true
                try {
                    val input = requireNotNull(context.contentResolver.openInputStream(uri))
                    pendingBackup = backupRepository.readBackup(input)
                    status = "Проверена резервная копия: ${pendingBackup?.records?.size ?: 0} измерений. Выбери режим импорта."
                } catch (e: Exception) {
                    status = "Резервная копия не прочитана: ${e.localizedMessage ?: "неверный формат"}"
                } finally {
                    isBackupBusy = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lime, onPrimary = Color(0xFF172000), background = Bg,
            surface = SurfaceDark, onBackground = Color.White, onSurface = Color.White,
            secondary = Lime, outline = Color(0xFF3B453D)
        )
    ) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = SurfaceDark, contentColor = Color.White) {
                    listOf("Главная", "Восстановление", "Сон", "Спорт", "Аналитика").forEachIndexed { i, label ->
                        val icon = when (i) { 0 -> Icons.Default.Home; 1 -> Icons.Default.Favorite; 2 -> Icons.Default.Favorite; 3 -> Icons.Default.Sync; else -> Icons.Default.Analytics }
                        NavigationBarItem(selected = selectedTab == label, onClick = { selectedTab = label }, icon = { Icon(icon, null) }, label = { Text(label, fontSize = 10.sp) })
                    }
                }
            }
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            BrandMark(Modifier.size(43.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("TRI-METRIC", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
                                Text("HEALTH  /  RECOVERY  /  PERFORMANCE", color = Lime, fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("LOCAL MODE", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                            Text("PRIVATE BY DESIGN", color = Muted.copy(alpha = 0.72f), fontSize = 7.sp, letterSpacing = 0.6.sp)
                        }
                    }
                    Text(selectedTab.uppercase(Locale.getDefault()), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(24.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("СЕГОДНЯ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Text("Данные собираются", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Text("Подключи источники или добавь показатели вручную. Пока нет подтверждённых измерений, оценки восстановления не рассчитываются.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile("HRV", "—", "ms", Modifier.weight(1f))
                                MetricTile("RHR", "—", "bpm", Modifier.weight(1f))
                                MetricTile("SLEEP", "—", "h", Modifier.weight(1f))
                            }
                        }
                    }
                }
                item {
                    Text("ИСТОЧНИКИ ДАННЫХ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SourceRow("Garmin Connect", "Архив + Health Connect", "Ожидает подключения")
                        SourceRow("WHOOP", "API + архив + скриншоты", "Ожидает подключения")
                        SourceRow("Oura Ring", "API + архив + скриншоты", "Ожидает подключения")
                        SourceRow("Health Connect", "Локальный шлюз Android", "${recent.size} записей в базе")
                    }
                }
                item {
                    Text("ДОБАВИТЬ ДАННЫЕ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { imagePicker.launch("image/*") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Color(0xFF172000))) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Скриншот")
                        }
                        OutlinedButton(onClick = {
                            val statusCode = hc.availability()
                            if (statusCode == HealthConnectClient.SDK_AVAILABLE) permissionLauncher.launch(HealthConnectRepository.permissions)
                            else status = "Health Connect недоступен на этом устройстве (код $statusCode)"
                        }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Favorite, null); Spacer(Modifier.width(6.dp)); Text("Подключить") }
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            try { val count = hc.syncRecent(); status = "Синхронизация завершена: $count новых записей" }
                            catch (e: Exception) { status = "Ошибка синхронизации: ${e.localizedMessage ?: "проверь разрешения"}" }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Sync, null); Spacer(Modifier.width(8.dp)); Text("Синхронизировать последние 30 дней") }
                }
                item {
                    Text("ЛОКАЛЬНАЯ РЕЗЕРВНАЯ КОПИЯ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Экспортируй измерения в JSON или восстанови их из файла. Исходный текст OCR в копию не попадает.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { exportBackupLauncher.launch("tri-metric-backup.json") },
                                    enabled = !isBackupBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Download, null)
                                    Spacer(Modifier.width(5.dp))
                                    Text("Экспорт")
                                }
                                OutlinedButton(
                                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                                    enabled = !isBackupBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.UploadFile, null)
                                    Spacer(Modifier.width(5.dp))
                                    Text("Импорт")
                                }
                            }
                        }
                    }
                }
                if (isScanning) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Lime) }
                parsed?.let { result ->
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("ПРОВЕРКА РАСПОЗНАВАНИЯ", color = Lime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("Определён источник: ${result.sourceGuess}", color = Muted, fontSize = 12.sp)
                                Text("Сохранить как", color = Color.White, fontSize = 13.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("WHOOP", "Garmin", "Oura", "Другое").forEach { src ->
                                        FilterChip(selected = sourceOverride == src, onClick = { sourceOverride = src }, label = { Text(src) })
                                    }
                                }
                                if (result.metrics.isEmpty()) Text("Числовые показатели не найдены. Можно посмотреть исходный распознанный текст.", color = Muted)
                                result.metrics.forEach { m ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(m.label, color = Color.White)
                                        Text("${m.value} ${m.unit}", color = Lime, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text("Время измерения не извлечено автоматически. Запись будет сохранена без даты измерения, чтобы не подменять её временем загрузки.", color = Muted, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        scope.launch {
                                            val rows = result.metrics.mapIndexed { index, m -> MetricEntity(
                                                metricKey = m.key, value = m.value, unit = m.unit, measuredAt = null,
                                                source = "screenshot:$sourceOverride", sourceRecordId = "${chosenUri}:$index:${m.key}",
                                                confidence = 0.65f, rawText = m.matchedText
                                            ) }
                                            dao.insertAll(rows)
                                            status = "Сохранено показателей: ${rows.size}"
                                            parsed = null
                                        }
                                    }, enabled = result.metrics.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Color(0xFF172000))) { Text("Подтвердить") }
                                    OutlinedButton(onClick = { parsed = null }) { Text("Отмена") }
                                }
                                Text("Распознанный текст: ${result.fullText.take(350)}", color = Muted, fontSize = 10.sp)
                            }
                        }
                    }
                }
                item {
                    Text(status, color = Muted, fontSize = 12.sp)
                    Text("ПОСЛЕДНИЕ ЗАПИСИ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    if (recent.isEmpty()) Text("Пока нет сохранённых измерений.", color = Muted, fontSize = 13.sp)
                    recent.take(8).forEach { row ->
                        Row(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(12.dp)).padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column { Text(row.metricKey, color = Color.White, fontWeight = FontWeight.Medium); Text(row.source, color = Muted, fontSize = 10.sp) }
                            Text("${row.value} ${row.unit}", color = Lime, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        pendingBackup?.let { backup ->
            AlertDialog(
                onDismissRequest = { if (!isBackupBusy) pendingBackup = null },
                title = { Text("Импорт резервной копии") },
                text = {
                    Text("В файле ${backup.records.size} измерений. Полное восстановление заменит локальные измерения. Объединение добавит только новые записи. rawText не восстанавливается.")
                },
                confirmButton = {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isBackupBusy = true
                                    try {
                                        backupRepository.restore(backup)
                                        status = "Восстановлено измерений: ${backup.records.size}"
                                        pendingBackup = null
                                    } catch (e: Exception) {
                                        status = "Восстановление отменено: ${e.localizedMessage ?: "ошибка базы"}"
                                    } finally {
                                        isBackupBusy = false
                                    }
                                }
                            },
                            enabled = !isBackupBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Полное восстановление") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    isBackupBusy = true
                                    try {
                                        when (val result = backupRepository.merge(backup)) {
                                            is BackupMergeResult.Merged -> {
                                                status = "Добавлено: ${result.addedCount}, уже существовало: ${result.duplicateCount}"
                                                pendingBackup = null
                                            }
                                            is BackupMergeResult.Conflicts -> {
                                                status = "Импорт не выполнен: ${result.sourceRecordIds.size} существующих записей отличаются от файла"
                                            }
                                        }
                                    } catch (e: Exception) {
                                        status = "Объединение отменено: ${e.localizedMessage ?: "ошибка базы"}"
                                    } finally {
                                        isBackupBusy = false
                                    }
                                }
                            },
                            enabled = !isBackupBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Объединить без повторов") }
                        TextButton(
                            onClick = { pendingBackup = null },
                            enabled = !isBackupBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Отмена") }
                    }
                },
                dismissButton = null
            )
        }
    }
}

@Composable
private fun BrandMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun polygon(points: List<Pair<Float, Float>>, color: Color) {
            val path = Path().apply {
                points.forEachIndexed { index, point ->
                    val x = point.first * w
                    val y = point.second * h
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(path, color = color, style = Fill)
        }
        // Three-part angular V mark, using the white/lime geometry of the supplied brand reference.
        polygon(listOf(0.04f to 0.12f, 0.34f to 0.12f, 0.49f to 0.55f, 0.36f to 0.78f), Color.White)
        polygon(listOf(0.47f to 0.53f, 0.76f to 0.05f, 0.99f to 0.05f, 0.54f to 0.64f), Lime)
        polygon(listOf(0.53f to 0.67f, 0.88f to 0.24f, 0.65f to 0.80f, 0.39f to 0.80f), Color.White)
    }
}

@Composable
private fun MetricTile(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(modifier.background(SurfaceRaised, RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text(label, color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.Bottom) { Text(value, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(3.dp)); Text(unit, color = Muted, fontSize = 10.sp) }
    }
}

@Composable
private fun SourceRow(name: String, detail: String, state: String) {
    Row(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(14.dp)).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(name, color = Color.White, fontWeight = FontWeight.SemiBold); Text(detail, color = Muted, fontSize = 11.sp) }
        Text(state, color = Muted, fontSize = 10.sp)
    }
}
