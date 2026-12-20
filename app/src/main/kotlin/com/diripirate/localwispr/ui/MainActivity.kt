package com.diripirate.localwispr.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.res.painterResource
import com.diripirate.localwispr.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.diripirate.localwispr.asr.DownloadState
import com.diripirate.localwispr.asr.LocalAsrModel
import com.diripirate.localwispr.asr.LocalTranscriber
import com.diripirate.localwispr.asr.ModelCatalog
import com.diripirate.localwispr.asr.ModelDownloader
import com.diripirate.localwispr.data.AppCategory
import com.diripirate.localwispr.data.AppSettings
import com.diripirate.localwispr.data.BubbleIconStyle
import com.diripirate.localwispr.data.BubbleShape
import com.diripirate.localwispr.data.DictationEntry
import com.diripirate.localwispr.data.DictationHistory
import com.diripirate.localwispr.data.DictationLanguage
import com.diripirate.localwispr.data.GeminiCloudMode
import com.diripirate.localwispr.data.InsertionTimingMode
import com.diripirate.localwispr.data.KnownApp
import com.diripirate.localwispr.data.KnownAppsCatalog
import com.diripirate.localwispr.data.PolishStyle
import com.diripirate.localwispr.data.TranscriptionMode
import com.diripirate.localwispr.data.WisprSettings
import com.diripirate.localwispr.data.WritingStyle
import com.diripirate.localwispr.service.TextInsertionHelper
import com.diripirate.localwispr.service.WisprAccessibilityService
import com.diripirate.localwispr.ui.theme.LocalWisprTheme
import com.diripirate.localwispr.ui.theme.WisprColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val micGrantedState = mutableStateOf(false)

    private val requestMicPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGrantedState.value = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        AppSettings.load(this)
        DictationHistory.load(this)
        ModelDownloader.refreshStates(this)
        refreshMicPermission()

        setContent {
            LocalWisprTheme {
                LocalWisprApp(
                    micGranted = micGrantedState.value,
                    onRequestMic = { requestMicPermission.launch(Manifest.permission.RECORD_AUDIO) },
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshMicPermission()
        ModelDownloader.refreshStates(this)
    }

    override fun onPause() {
        WisprAccessibilityService.setSandboxTarget(false)
        super.onPause()
    }

    private fun refreshMicPermission() {
        micGrantedState.value = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
private fun LocalWisprApp(
    micGranted: Boolean,
    onRequestMic: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val settings by AppSettings.state.collectAsState()
    val downloadStates by ModelDownloader.states.collectAsState()
    val history by DictationHistory.entries.collectAsState()
    val serviceRunning by WisprAccessibilityService.isServiceRunning.collectAsState()
    val localModelStatus by WisprAccessibilityService.localModelStatus.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }

    fun updateSettings(block: (WisprSettings) -> WisprSettings) {
        AppSettings.update(ctx, block)
        WisprAccessibilityService.notifySettingsChanged()
    }

    Scaffold(
        containerColor = WisprColors.Background,
        bottomBar = {
            NavigationBar(
                containerColor = WisprColors.Surface,
                tonalElevation = 0.dp,
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    label = { Text("Inicio") },
                    colors = navItemColors(),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(painterResource(R.drawable.ic_cpu), contentDescription = null) },
                    label = { Text("Modelos") },
                    colors = navItemColors(),
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Ajustes") },
                    colors = navItemColors(),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                0 -> HomeTab(
                    settings = settings,
                    micGranted = micGranted,
                    serviceRunning = serviceRunning,
                    localModelStatus = localModelStatus,
                    history = history,
                    onRequestMic = onRequestMic,
                    onOpenAccessibility = onOpenAccessibilitySettings,
                    onOpenModelsTab = { selectedTab = 1 },
                    onOpenSettingsTab = { selectedTab = 2 },
                    onUpdateSettings = ::updateSettings,
                    onClearHistory = { DictationHistory.clear(ctx) },
                )
                1 -> ModelsTab(
                    settings = settings,
                    downloadStates = downloadStates,
                    onSelectModel = { model ->
                        updateSettings {
                            it.copy(
                                selectedLocalModelId = model.id,
                                transcriptionMode = TranscriptionMode.LOCAL,
                            )
                        }
                    },
                    onDownloadModel = { model ->
                        ModelDownloader.startDownload(ctx, model) { success ->
                            if (success) {
                                val cur = AppSettings.current(ctx)
                                if (cur.selectedLocalModelId.isBlank()) {
                                    AppSettings.update(ctx) { it.copy(selectedLocalModelId = model.id) }
                                }
                                WisprAccessibilityService.notifySettingsChanged()
                            }
                        }
                    },
                    onCancelDownload = { model -> ModelDownloader.cancelDownload(model.id) },
                    onDeleteModel = { model ->
                        ModelDownloader.deleteModel(ctx, model)
                        if (settings.selectedLocalModelId == model.id) {
                            val next = ModelDownloader.installedModels(ctx).firstOrNull()?.id ?: ""
                            updateSettings { it.copy(selectedLocalModelId = next) }
                        } else {
                            WisprAccessibilityService.notifySettingsChanged()
                        }
                    },
                )
                2 -> SettingsTab(
                    settings = settings,
                    onUpdateSettings = ::updateSettings,
                )
            }
        }
    }
}

@Composable
private fun navItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = Color.White,
    selectedTextColor = WisprColors.PrimarySoft,
    indicatorColor = Color(0xFF272B52),
    unselectedIconColor = WisprColors.TextSecondary,
    unselectedTextColor = WisprColors.TextSecondary,
)

// ==================== HOME TAB ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeTab(
    settings: WisprSettings,
    micGranted: Boolean,
    serviceRunning: Boolean,
    localModelStatus: String,
    history: List<DictationEntry>,
    onRequestMic: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenModelsTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onUpdateSettings: ((WisprSettings) -> WisprSettings) -> Unit,
    onClearHistory: () -> Unit,
) {
    val ctx = LocalContext.current
    val activeLocalModel = remember(settings.selectedLocalModelId, localModelStatus) {
        LocalTranscriber.resolveActiveModel(ctx, settings.selectedLocalModelId)
    }
    var sandboxField by remember { mutableStateOf(TextFieldValue("")) }

    DisposableEffect(Unit) {
        onDispose {
            WisprAccessibilityService.setSandboxTarget(false)
        }
    }

    val engineReady = when (settings.transcriptionMode) {
        TranscriptionMode.LOCAL -> activeLocalModel != null
        TranscriptionMode.GEMINI_CLOUD -> settings.geminiApiKey.isNotBlank()
    }
    val allReady = micGranted && serviceRunning && engineReady

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Brand Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(WisprColors.Primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_wave),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Local Wispr", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Dictado inteligente por voz en cualquier app",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                StatusBadge(
                    text = if (allReady) "Activo" else "Pendiente",
                    color = if (allReady) WisprColors.Success else WisprColors.Warning,
                )
            }
        }

        // Permissions & Setup Checklist (compact when ready)
        if (!micGranted || !serviceRunning || !engineReady) {
            item {
                WisprCard {
                    Text("Configuración rápida", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))

                    SetupStepRow(
                        title = "1. Permiso de micrófono",
                        subtitle = if (micGranted) "Concedido" else "Necesario para escuchar tu voz",
                        done = micGranted,
                        actionLabel = "Permitir",
                        onAction = onRequestMic,
                    )
                    HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 8.dp))
                    SetupStepRow(
                        title = "2. Servicio de Accesibilidad",
                        subtitle = if (serviceRunning) "Activado · Burbuja inteligente lista" else "Detecta campos de texto e inserta el dictado",
                        done = serviceRunning,
                        actionLabel = "Activar",
                        onAction = onOpenAccessibility,
                    )
                    HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 8.dp))
                    SetupStepRow(
                        title = if (settings.transcriptionMode == TranscriptionMode.LOCAL) {
                            "3. Modelo local offline"
                        } else {
                            "3. Clave API de Google Gemini"
                        },
                        subtitle = when {
                            settings.transcriptionMode == TranscriptionMode.LOCAL && activeLocalModel != null ->
                                "Listo: ${activeLocalModel.name}"
                            settings.transcriptionMode == TranscriptionMode.LOCAL ->
                                "Descarga un modelo optimizado (desde 48 MB)"
                            settings.geminiApiKey.isNotBlank() ->
                                "Conectado a Google Gemini"
                            else ->
                                "Añade tu clave de Google AI Studio en Ajustes"
                        },
                        done = engineReady,
                        actionLabel = if (settings.transcriptionMode == TranscriptionMode.LOCAL) "Modelos" else "Configurar",
                        onAction = if (settings.transcriptionMode == TranscriptionMode.LOCAL) onOpenModelsTab else onOpenSettingsTab,
                    )
                }
            }
        }

        // Mode Switcher Card (Local vs Google Gemini)
        item {
            WisprCard {
                Text("Motor de transcripción", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ModeTile(
                        title = "Local",
                        subtitle = activeLocalModel?.name ?: "100% offline",
                        iconRes = R.drawable.ic_cpu,
                        selected = settings.transcriptionMode == TranscriptionMode.LOCAL,
                        modifier = Modifier.weight(1f),
                        onClick = { onUpdateSettings { it.copy(transcriptionMode = TranscriptionMode.LOCAL) } },
                    )
                    ModeTile(
                        title = "Google Gemini",
                        subtitle = if (settings.geminiCloudMode == GeminiCloudMode.LIVE_STREAM) "Live streaming" else "REST rápido",
                        iconRes = R.drawable.ic_cloud,
                        selected = settings.transcriptionMode == TranscriptionMode.GEMINI_CLOUD,
                        modifier = Modifier.weight(1f),
                        onClick = { onUpdateSettings { it.copy(transcriptionMode = TranscriptionMode.GEMINI_CLOUD) } },
                    )
                }

                if (settings.transcriptionMode == TranscriptionMode.LOCAL && activeLocalModel != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Estado del motor: $localModelStatus",
                        style = MaterialTheme.typography.bodySmall,
                        color = WisprColors.PrimarySoft,
                    )
                }
            }
        }

        // Language Selector Card (Works reliably from Settings/Home, no bubble long-press needed!)
        item {
            WisprCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Idioma de dictado", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Se aplica al instante en local y en Google Gemini",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    StatusBadge(text = settings.language.shortBadge, color = WisprColors.Primary)
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DictationLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { onUpdateSettings { it.copy(language = lang) } },
                            label = { Text(lang.displayName, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WisprColors.Primary,
                                selectedLabelColor = Color.White,
                                containerColor = WisprColors.SurfaceElevated,
                                labelColor = WisprColors.TextPrimary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = settings.language == lang,
                                borderColor = WisprColors.Border,
                                selectedBorderColor = WisprColors.Primary,
                            ),
                        )
                    }
                }

                // Helpful hint if local model doesn't support the selected language
                if (settings.transcriptionMode == TranscriptionMode.LOCAL &&
                    activeLocalModel != null &&
                    !activeLocalModel.supportsLanguage(settings.language)
                ) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x22F59E0B))
                            .padding(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = WisprColors.Warning,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${activeLocalModel.name} está optimizado para ${activeLocalModel.supportedLanguages.joinToString(", ").uppercase()}. Para ${settings.language.displayName}, elige Parakeet v3, Whisper o Google Gemini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WisprColors.TextPrimary,
                        )
                    }
                }
            }
        }

        // Quick Test Input Box
        item {
            WisprCard {
                Text("Prueba rápida", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (settings.showOnlyWhenEditing) {
                        "Toca este recuadro para ver aparecer la burbuja flotante y prueba a dictar."
                    } else {
                        "Toca el recuadro y pulsa la burbuja del micrófono para probar."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = sandboxField,
                    onValueChange = { sandboxField = it },
                    placeholder = { Text("Toca aquí y dicta un mensaje…", color = WisprColors.TextSecondary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            WisprAccessibilityService.setSandboxTarget(
                                focused = focusState.isFocused,
                                onInsert = { text ->
                                    val cur = sandboxField
                                    val plan = TextInsertionHelper.buildInsertPlan(
                                        existingText = cur.text,
                                        rawSelectionStart = cur.selection.min,
                                        rawSelectionEnd = cur.selection.max,
                                        textToInsert = text,
                                    )
                                    sandboxField = TextFieldValue(
                                        text = plan.newText,
                                        selection = TextRange(plan.newCursorPos),
                                    )
                                },
                                onReplaceLast = { targetText, replacement ->
                                    val cur = sandboxField
                                    val idx = cur.text.lastIndexOf(targetText)
                                    if (idx >= 0) {
                                        val replaced = cur.text.substring(0, idx) +
                                            replacement +
                                            cur.text.substring(idx + targetText.length)
                                        val newPos = (idx + replacement.length).coerceAtMost(replaced.length)
                                        sandboxField = TextFieldValue(
                                            text = replaced,
                                            selection = TextRange(newPos),
                                        )
                                    }
                                },
                            )
                        },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors = textFieldColors(),
                    trailingIcon = {
                        if (sandboxField.text.isNotEmpty()) {
                            IconButton(onClick = { sandboxField = TextFieldValue("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Borrar", tint = WisprColors.TextSecondary)
                            }
                        }
                    },
                )
            }
        }

        // Recent Dictations History
        if (history.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Últimos dictados", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onClearHistory) {
                        Text("Limpiar", color = WisprColors.TextSecondary, fontSize = 12.5.sp)
                    }
                }
            }
            items(history.take(8), key = { it.id }) { entry ->
                HistoryItemCard(entry = entry)
            }
        }
    }
}

// ==================== MODELS TAB ====================

@Composable
private fun ModelsTab(
    settings: WisprSettings,
    downloadStates: Map<String, DownloadState>,
    onSelectModel: (LocalAsrModel) -> Unit,
    onDownloadModel: (LocalAsrModel) -> Unit,
    onCancelDownload: (LocalAsrModel) -> Unit,
    onDeleteModel: (LocalAsrModel) -> Unit,
) {
    val ctx = LocalContext.current
    val resolvedActiveId = remember(settings.selectedLocalModelId, downloadStates) {
        LocalTranscriber.resolveActiveModel(ctx, settings.selectedLocalModelId)?.id ?: ""
    }
    val (installedModels, availableModels) = remember(downloadStates) {
        ModelCatalog.partitionByInstalled(downloadStates)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "models_header") {
            Column {
                Text("Modelos locales (Offline)", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Modelos de última generación verificados de sherpa-onnx. Se ejecutan en tu móvil sin internet ni suscripciones.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (installedModels.isNotEmpty()) {
            item(key = "section_installed") {
                Text(
                    text = "Descargados (${installedModels.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = WisprColors.PrimarySoft,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            items(installedModels, key = { it.id }) { model ->
                val state = downloadStates[model.id] ?: DownloadState.Idle
                val isActive = state is DownloadState.Installed && resolvedActiveId == model.id
                ModelCard(
                    model = model,
                    state = state,
                    isActive = isActive,
                    modifier = Modifier.animateItem(),
                    onSelect = { onSelectModel(model) },
                    onDownload = { onDownloadModel(model) },
                    onCancel = { onCancelDownload(model) },
                    onDelete = { onDeleteModel(model) },
                )
            }

            if (availableModels.isNotEmpty()) {
                item(key = "section_available") {
                    Text(
                        text = "Disponibles para descargar",
                        style = MaterialTheme.typography.labelMedium,
                        color = WisprColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        items(availableModels, key = { it.id }) { model ->
            val state = downloadStates[model.id] ?: DownloadState.Idle
            val isActive = state is DownloadState.Installed && resolvedActiveId == model.id
            ModelCard(
                model = model,
                state = state,
                isActive = isActive,
                modifier = Modifier.animateItem(),
                onSelect = { onSelectModel(model) },
                onDownload = { onDownloadModel(model) },
                onCancel = { onCancelDownload(model) },
                onDelete = { onDeleteModel(model) },
            )
        }
    }
}

@Composable
private fun ModelCard(
    model: LocalAsrModel,
    state: DownloadState,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = WisprColors.Surface),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) WisprColors.Primary else WisprColors.Border,
        ),
    ) {
        Column(modifier = Modifier.padding(15.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(model.name, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(
                            text = model.badge,
                            color = if (model.recommended) WisprColors.Primary else WisprColors.SurfaceElevated,
                            textColor = if (model.recommended) Color.White else WisprColors.PrimarySoft,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${model.sizeMb} MB · ${model.summary}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            when (state) {
                is DownloadState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = WisprColors.Primary,
                        trackColor = WisprColors.SurfaceElevated,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Descargando ${(state.progress * 100).toInt()}% (${state.downloadedMb}/${state.totalMb} MB)",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = onCancel) {
                            Text("Cancelar", color = WisprColors.Danger, fontSize = 12.5.sp)
                        }
                    }
                }
                is DownloadState.Extracting -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = WisprColors.PrimarySoft,
                        trackColor = WisprColors.SurfaceElevated,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Extrayendo modelo…", style = MaterialTheme.typography.bodySmall)
                }
                is DownloadState.Installed -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isActive) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = WisprColors.Success,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Modelo activo",
                                    color = WisprColors.Success,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                )
                            }
                        } else {
                            Button(
                                onClick = onSelect,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = WisprColors.Primary),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            ) {
                                Text("Usar este modelo", fontSize = 13.sp)
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Eliminar modelo",
                                tint = WisprColors.TextSecondary,
                            )
                        }
                    }
                }
                is DownloadState.Error -> {
                    Text(
                        "Error: ${state.message}",
                        color = WisprColors.Danger,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onDownload,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, WisprColors.Primary),
                    ) {
                        Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reintentar descarga", fontSize = 13.sp)
                    }
                }
                DownloadState.Idle -> {
                    OutlinedButton(
                        onClick = onDownload,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, WisprColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = WisprColors.TextPrimary),
                    ) {
                        Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Descargar (${model.sizeMb} MB)", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

// ==================== SETTINGS TAB ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(
    settings: WisprSettings,
    onUpdateSettings: ((WisprSettings) -> WisprSettings) -> Unit,
) {
    var apiKeyVisible by remember { mutableStateOf(false) }
    var showAdvancedGemini by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Ajustes", style = MaterialTheme.typography.headlineSmall)
        }

        // Floating Bubble Behavior & Appearance
        item {
            WisprCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Burbuja flotante", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Personaliza visibilidad, forma, icono, tamaño y transparencia. Mantén pulsada ~2 s para abrir la app.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    // Live bubble preview
                    val previewShape = if (settings.bubbleShape == BubbleShape.ROUNDED_SQUARE) {
                        RoundedCornerShape((settings.bubbleSizeDp * 0.28f).dp)
                    } else {
                        CircleShape
                    }
                    Box(
                        modifier = Modifier
                            .size((settings.bubbleSizeDp + 10).dp)
                            .alpha(settings.bubbleAlpha),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = previewShape,
                            color = Color(0xEB131620),
                            border = BorderStroke(1.5.dp, Color(0x33FFFFFF)),
                            modifier = Modifier.size(settings.bubbleSizeDp.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(
                                        if (settings.bubbleIconStyle == BubbleIconStyle.MICROPHONE) {
                                            R.drawable.ic_mic
                                        } else {
                                            R.drawable.ic_wave
                                        },
                                    ),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size((settings.bubbleSizeDp * 0.5f).dp),
                                )
                            }
                        }
                        Surface(
                            color = WisprColors.Primary,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, WisprColors.Background),
                            modifier = Modifier.align(Alignment.BottomEnd),
                        ) {
                            Text(
                                text = settings.language.shortBadge,
                                color = Color.White,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                SwitchSettingRow(
                    title = "Mostrar solo al escribir",
                    subtitle = "La burbuja aparece únicamente al tocar un campo de texto y se oculta al salir.",
                    checked = settings.showOnlyWhenEditing,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(showOnlyWhenEditing = v) } },
                )

                HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 10.dp))
                Text("Forma del botón", style = MaterialTheme.typography.labelMedium, color = WisprColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BubbleShape.entries.forEach { shapeOption ->
                        val selected = settings.bubbleShape == shapeOption
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(bubbleShape = shapeOption) } },
                            label = { Text(shapeOption.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WisprColors.Primary,
                                selectedLabelColor = Color.White,
                                containerColor = WisprColors.SurfaceElevated,
                                labelColor = WisprColors.TextPrimary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = WisprColors.Border,
                                selectedBorderColor = WisprColors.Primary,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Icono del botón", style = MaterialTheme.typography.labelMedium, color = WisprColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BubbleIconStyle.entries.forEach { style ->
                        val selected = settings.bubbleIconStyle == style
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(bubbleIconStyle = style) } },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(
                                        if (style == BubbleIconStyle.MICROPHONE) R.drawable.ic_mic else R.drawable.ic_wave,
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(style.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WisprColors.Primary,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White,
                                containerColor = WisprColors.SurfaceElevated,
                                labelColor = WisprColors.TextPrimary,
                                iconColor = WisprColors.TextSecondary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = WisprColors.Border,
                                selectedBorderColor = WisprColors.Primary,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Tamaño del botón", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("${settings.bubbleSizeDp} dp", style = MaterialTheme.typography.bodySmall, color = WisprColors.PrimarySoft)
                }
                Slider(
                    value = settings.bubbleSizeDp.toFloat(),
                    onValueChange = { v -> onUpdateSettings { it.copy(bubbleSizeDp = v.roundToInt()) } },
                    valueRange = WisprSettings.MIN_BUBBLE_SIZE_DP.toFloat()..WisprSettings.MAX_BUBBLE_SIZE_DP.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = WisprColors.Primary,
                        activeTrackColor = WisprColors.Primary,
                        inactiveTrackColor = WisprColors.SurfaceElevated,
                    ),
                )

                val opacityPct = (settings.bubbleAlpha * 100f).roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Opacidad (transparencia)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("$opacityPct%", style = MaterialTheme.typography.bodySmall, color = WisprColors.PrimarySoft)
                }
                Slider(
                    value = settings.bubbleAlpha,
                    onValueChange = { v -> onUpdateSettings { it.copy(bubbleAlpha = v) } },
                    valueRange = WisprSettings.MIN_BUBBLE_ALPHA..WisprSettings.MAX_BUBBLE_ALPHA,
                    colors = SliderDefaults.colors(
                        thumbColor = WisprColors.Primary,
                        activeTrackColor = WisprColors.Primary,
                        inactiveTrackColor = WisprColors.SurfaceElevated,
                    ),
                )

                HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 8.dp))
                SwitchSettingRow(
                    title = "Vibración háptica",
                    subtitle = "Toque sutil al iniciar y finalizar el dictado.",
                    checked = settings.hapticFeedback,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(hapticFeedback = v) } },
                )
            }
        }

        // Dictation Insertion Timing & Clipboard
        item {
            WisprCard {
                Text("Escritura y portapapeles", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Elige cuándo se aplica el texto dictado y si deseas copiarlo siempre al portapapeles.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    InsertionTimingMode.entries.forEach { mode ->
                        val selected = settings.insertionTimingMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(insertionTimingMode = mode) } },
                            label = { Text(mode.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WisprColors.Primary,
                                selectedLabelColor = Color.White,
                                containerColor = WisprColors.SurfaceElevated,
                                labelColor = WisprColors.TextPrimary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = WisprColors.Border,
                                selectedBorderColor = WisprColors.Primary,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(settings.insertionTimingMode.description, style = MaterialTheme.typography.bodySmall)

                if (settings.insertionTimingMode == InsertionTimingMode.ON_PAUSE) {
                    Spacer(Modifier.height(10.dp))
                    Text("Duración de pausa para escribir", style = MaterialTheme.typography.labelMedium, color = WisprColors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    val pauseOptions = listOf(800 to "Corta (0,8 s)", 1200 to "Normal (1,2 s)", 1800 to "Larga (1,8 s)")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pauseOptions.forEach { (ms, label) ->
                            val selected = settings.pauseDurationMs == ms
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateSettings { it.copy(pauseDurationMs = ms) } },
                                label = { Text(label, fontSize = 12.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = WisprColors.Primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = WisprColors.SurfaceElevated,
                                    labelColor = WisprColors.TextPrimary,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = WisprColors.Border,
                                    selectedBorderColor = WisprColors.Primary,
                                ),
                            )
                        }
                    }
                }

                HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 10.dp))
                SwitchSettingRow(
                    title = "Copiar todo al portapapeles",
                    subtitle = "Copia automáticamente cada transcripción al portapapeles además de insertarla en el recuadro.",
                    checked = settings.alwaysCopyToClipboard,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(alwaysCopyToClipboard = v) } },
                )
            }
        }

        // Writing Style (Normal vs Informal) & Per-App Messaging/Email Rules
        item {
            var showAppRules by remember { mutableStateOf(false) }
            val customCount = settings.appWritingStyleOverrides.size

            WisprCard {
                Text("Estilo de escritura", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Elige el estilo por defecto y personalízalo por cada app de mensajería o correo.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                Text("Por defecto (resto de apps)", style = MaterialTheme.typography.labelMedium, color = WisprColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WritingStyle.entries.forEach { style ->
                        val selected = settings.defaultWritingStyle == style
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(defaultWritingStyle = style) } },
                            label = { Text(style.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WisprColors.Primary,
                                selectedLabelColor = Color.White,
                                containerColor = WisprColors.SurfaceElevated,
                                labelColor = WisprColors.TextPrimary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = WisprColors.Border,
                                selectedBorderColor = WisprColors.Primary,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(settings.defaultWritingStyle.description, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WisprColors.SurfaceElevated,
                    border = BorderStroke(1.dp, WisprColors.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (settings.defaultWritingStyle == WritingStyle.NORMAL) {
                            "Ejemplo: «¡Hola! ¿Cómo estás? Nos vemos luego.»"
                        } else {
                            "Ejemplo: «Hola! Cómo estás? Nos vemos luego»"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = WisprColors.PrimarySoft,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }

                HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAppRules = !showAppRules }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Apps de mensajería y correo",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (customCount == 0) {
                                "Todas usan el estilo por defecto (${settings.defaultWritingStyle.label})"
                            } else {
                                "$customCount apps con estilo personalizado"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = if (showAppRules) "Ocultar" else "Configurar",
                        color = WisprColors.PrimarySoft,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (showAppRules) {
                    Spacer(Modifier.height(10.dp))
                    AppCategory.entries.forEach { category ->
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = WisprColors.PrimarySoft,
                            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
                        )
                        KnownAppsCatalog.apps.filter { it.category == category }.forEach { app ->
                            AppWritingStyleRow(
                                app = app,
                                overrideStyle = settings.appWritingStyleOverrides[app.id],
                                onSelect = { chosen ->
                                    onUpdateSettings { cur ->
                                        val next = cur.appWritingStyleOverrides.toMutableMap()
                                        if (chosen == null) next.remove(app.id) else next[app.id] = chosen
                                        cur.copy(appWritingStyleOverrides = next)
                                    }
                                },
                            )
                            HorizontalDivider(color = WisprColors.Border.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 6.dp))
                        }
                    }
                }
            }
        }

        // Language Settings
        item {
            WisprCard {
                Text("Idioma de transcripción", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Cambia el idioma aquí sin tener que mantener pulsada la burbuja.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DictationLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { onUpdateSettings { it.copy(language = lang) } },
                            label = { Text(lang.displayName, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WisprColors.Primary,
                                selectedLabelColor = Color.White,
                                containerColor = WisprColors.SurfaceElevated,
                                labelColor = WisprColors.TextPrimary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = settings.language == lang,
                                borderColor = WisprColors.Border,
                                selectedBorderColor = WisprColors.Primary,
                            ),
                        )
                    }
                }
            }
        }

        // Google Gemini Cloud Section
        item {
            WisprCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_sparkles), contentDescription = null, tint = WisprColors.PrimarySoft, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Google Gemini (Cloud)", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Una sola clave de Google AI Studio (aistudio.google.com/apikey) para transcripción en directo y pulido IA.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = settings.geminiApiKey,
                    onValueChange = { key -> onUpdateSettings { it.copy(geminiApiKey = key) } },
                    label = { Text("API Key de Google Gemini") },
                    placeholder = { Text("AIza…", color = WisprColors.TextSecondary) },
                    singleLine = true,
                    visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                            Icon(
                                painterResource(if (apiKeyVisible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                                contentDescription = "Mostrar clave",
                                tint = WisprColors.TextSecondary,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = textFieldColors(),
                )

                Spacer(Modifier.height(12.dp))
                Text("Modo de envío en nube", style = MaterialTheme.typography.labelMedium, color = WisprColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.geminiCloudMode == GeminiCloudMode.LIVE_STREAM,
                        onClick = { onUpdateSettings { it.copy(geminiCloudMode = GeminiCloudMode.LIVE_STREAM) } },
                        label = { Text("Live en tiempo real") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WisprColors.Primary,
                            selectedLabelColor = Color.White,
                            containerColor = WisprColors.SurfaceElevated,
                            labelColor = WisprColors.TextPrimary,
                        ),
                    )
                    FilterChip(
                        selected = settings.geminiCloudMode == GeminiCloudMode.BATCH_REST,
                        onClick = { onUpdateSettings { it.copy(geminiCloudMode = GeminiCloudMode.BATCH_REST) } },
                        label = { Text("REST al terminar") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WisprColors.Primary,
                            selectedLabelColor = Color.White,
                            containerColor = WisprColors.SurfaceElevated,
                            labelColor = WisprColors.TextPrimary,
                        ),
                    )
                }

                Spacer(Modifier.height(10.dp))
                SwitchSettingRow(
                    title = "Smart Transcription (estilo Wispr)",
                    subtitle = "Elimina muletillas, corrige puntuación y autocorrecciones directamente en Gemini.",
                    checked = settings.geminiSmartTranscription,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(geminiSmartTranscription = v) } },
                )
                HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 10.dp))
                SwitchSettingRow(
                    title = "Respaldo automático local",
                    subtitle = "Si pierdes conexión en modo nube, transcribe con tu modelo local sin perder el audio.",
                    checked = settings.autoFallbackToLocal,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autoFallbackToLocal = v) } },
                )

                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { showAdvancedGemini = !showAdvancedGemini },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp), tint = WisprColors.PrimarySoft)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (showAdvancedGemini) "Ocultar modelos Gemini avanzados" else "Personalizar modelos Gemini",
                        color = WisprColors.PrimarySoft,
                        fontSize = 12.5.sp,
                    )
                }

                if (showAdvancedGemini) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.geminiLiveModel,
                        onValueChange = { m -> onUpdateSettings { it.copy(geminiLiveModel = m) } },
                        label = { Text("Modelo Live Streaming") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.geminiRestModel,
                        onValueChange = { m -> onUpdateSettings { it.copy(geminiRestModel = m) } },
                        label = { Text("Modelo REST / Pulido IA") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors(),
                    )
                }
            }
        }

        // Wispr-style AI Polish & Personal Dictionary
        item {
            WisprCard {
                Text("Pulido inteligente (estilo Wispr)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Usa Google Gemini para limpiar y dar formato a tus dictados (también funciona tras transcribir en local).",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                SwitchSettingRow(
                    title = "Activar pulido con Gemini",
                    subtitle = if (settings.geminiApiKey.isBlank()) "Requiere API Key de Gemini arriba" else "Limpia muletillas y mejora redacción antes de insertar",
                    checked = settings.enableGeminiPolish,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(enableGeminiPolish = v) } },
                )

                if (settings.enableGeminiPolish) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PolishStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.polishStyle == style,
                                onClick = { onUpdateSettings { it.copy(polishStyle = style) } },
                                label = { Text(style.label, fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = WisprColors.Primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = WisprColors.SurfaceElevated,
                                    labelColor = WisprColors.TextPrimary,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(settings.polishStyle.description, style = MaterialTheme.typography.bodySmall)

                    HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 10.dp))
                    SwitchSettingRow(
                        title = "Contexto de pantalla (opcional)",
                        subtitle = "Lee el nombre de la app y el texto antes del cursor (nunca contraseñas) para acertar nombres y mayúsculas.",
                        checked = settings.useScreenContext,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(useScreenContext = v) } },
                    )
                }

                HorizontalDivider(color = WisprColors.Border, modifier = Modifier.padding(vertical = 10.dp))
                Text("Diccionario personal", style = MaterialTheme.typography.labelMedium, color = WisprColors.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Nombres propios, empresas o jerga técnica (separados por coma o línea) para mejorar la precisión en Gemini.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.customVocabulary,
                    onValueChange = { v -> onUpdateSettings { it.copy(customVocabulary = v) } },
                    placeholder = { Text("Ej: Local Wispr, Sherpa-ONNX, Iñaki…", color = WisprColors.TextSecondary) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors(),
                )
            }
        }
    }
}

// ==================== SHARED COMPONENTS ====================

@Composable
private fun WisprCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = WisprColors.Surface),
        border = BorderStroke(1.dp, WisprColors.Border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    color: Color,
    textColor: Color = Color.White,
) {
    Surface(
        color = color.copy(alpha = if (color == WisprColors.SurfaceElevated) 1f else 0.18f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            color = if (color == WisprColors.SurfaceElevated) textColor else color,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun SetupStepRow(
    title: String,
    subtitle: String,
    done: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = WisprColors.Success,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_mic),
                contentDescription = null,
                tint = WisprColors.Warning,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        if (!done) {
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = WisprColors.Primary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(actionLabel, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun ModeTile(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color(0xFF202544) else WisprColors.SurfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) WisprColors.Primary else WisprColors.Border,
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (selected) WisprColors.PrimarySoft else WisprColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = WisprColors.TextPrimary)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = WisprColors.Primary,
                uncheckedThumbColor = WisprColors.TextSecondary,
                uncheckedTrackColor = WisprColors.SurfaceElevated,
                uncheckedBorderColor = WisprColors.Border,
            ),
        )
    }
}

@Composable
private fun HistoryItemCard(entry: DictationEntry) {
    val ctx = LocalContext.current
    val timeLabel = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.timestampMs))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WisprColors.Surface),
        border = BorderStroke(1.dp, WisprColors.Border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.finalText, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "$timeLabel · ${entry.languageCode.uppercase()} · ${entry.engineLabel}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            IconButton(
                onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Local Wispr", entry.finalText))
                    Toast.makeText(ctx, "Copiado", Toast.LENGTH_SHORT).show()
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copiar",
                    tint = WisprColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AppWritingStyleRow(
    app: KnownApp,
    overrideStyle: WritingStyle?,
    onSelect: (WritingStyle?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = app.name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val options = listOf(
                null to "Defecto",
                WritingStyle.NORMAL to "Normal",
                WritingStyle.INFORMAL to "Informal",
            )
            options.forEach { (value, label) ->
                val selected = overrideStyle == value
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) WisprColors.Primary else WisprColors.SurfaceElevated,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) WisprColors.Primary else WisprColors.Border,
                    ),
                    modifier = Modifier.clickable { onSelect(value) },
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else WisprColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun textFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = WisprColors.Primary,
    unfocusedBorderColor = WisprColors.Border,
    focusedTextColor = WisprColors.TextPrimary,
    unfocusedTextColor = WisprColors.TextPrimary,
    cursorColor = WisprColors.PrimarySoft,
    focusedLabelColor = WisprColors.PrimarySoft,
    unfocusedLabelColor = WisprColors.TextSecondary,
    focusedContainerColor = WisprColors.SurfaceElevated,
    unfocusedContainerColor = WisprColors.SurfaceElevated,
)
