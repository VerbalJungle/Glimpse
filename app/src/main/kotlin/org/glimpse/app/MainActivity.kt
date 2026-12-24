package org.glimpse.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import org.glimpse.core.assist.AssistantStatusHelper
import org.glimpse.core.assist.GlimpseShareActivity
import org.glimpse.core.model.BrowserImageSearchProvider
import org.glimpse.core.model.BrowserInfo
import org.glimpse.core.model.ImageUploadProviderConfig
import org.glimpse.core.model.OcrStatus
import org.glimpse.core.model.SearchEnginePreset
import org.glimpse.core.model.TranslationProviderInfo
import org.glimpse.feature.ocr.OcrModelStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GlimpseApplication

        setContent {
            val darkTheme = isSystemInDarkTheme()
            val colorScheme = if (darkTheme) {
                dynamicDarkColorScheme(this)
            } else {
                dynamicLightColorScheme(this)
            }
            MaterialTheme(colorScheme = colorScheme) {
                GlimpseDashboardScreen(app = app)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GlimpseDashboardScreen(app: GlimpseApplication) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings by app.settingsStore.settings.collectAsState()

    var isDefaultAssistant by remember { mutableStateOf(AssistantStatusHelper.isDefaultAssistant(context)) }
    var isScreenshotEnabled by remember { mutableStateOf(AssistantStatusHelper.isAssistScreenshotEnabled(context)) }
    var ocrStatus by remember { mutableStateOf<OcrStatus?>(null) }
    var importFeedback by remember { mutableStateOf<String?>(null) }
    var translationProviders by remember { mutableStateOf<List<TranslationProviderInfo>>(emptyList()) }
    var installedBrowsers by remember { mutableStateOf<List<BrowserInfo>>(emptyList()) }

    fun refreshSystemState() {
        isDefaultAssistant = AssistantStatusHelper.isDefaultAssistant(context)
        isScreenshotEnabled = AssistantStatusHelper.isAssistScreenshotEnabled(context)
        translationProviders = app.translationManager.discoverProviders()
        installedBrowsers = app.browserDiscoveryManager.discoverBrowsers()
        scope.launch {
            ocrStatus = app.ocrEngine.status()
        }
    }

    LaunchedEffect(Unit) { refreshSystemState() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val testImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            val intent = Intent(context, GlimpseShareActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
    }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val result = app.ocrModelStore.importFromUris(uris)
                app.ocrEngine.resetEngine()
                ocrStatus = app.ocrEngine.status()
                importFeedback = buildString {
                    if (result.imported.isNotEmpty()) append("Importiert: ${result.imported.joinToString()}")
                    if (result.skipped.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("Übersprungen: ${result.skipped.joinToString()}")
                    }
                    if (result.missing.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("Fehlend: ${result.missing.joinToString()}")
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Glimpse") },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (BuildConfig.HAS_UPLOAD_MODULE) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        modifier = Modifier.padding(end = 16.dp),
                    ) {
                        Text(
                            text = if (BuildConfig.HAS_UPLOAD_MODULE) "Standard" else "Offline",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            // 1. Assistent
            SectionCard(title = "Assistent") {
                Text(
                    text = if (isDefaultAssistant) "Aktiv" else "Nicht eingerichtet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isDefaultAssistant) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
                if (isDefaultAssistant && !isScreenshotEnabled) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "„Screenshot verwenden“ ist deaktiviert.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { context.startActivity(AssistantStatusHelper.assistantSettingsIntent()) }) {
                        Text("Einstellungen")
                    }
                    OutlinedButton(onClick = { testImagePicker.launch("image/*") }) {
                        Text("Bild testen")
                    }
                }
            }

            // 2. Suche
            SectionCard(title = "Suche") {
                val defaultBrowser = installedBrowsers.firstOrNull { it.isDefault }
                val otherBrowsers = installedBrowsers.filterNot { it.isDefault }
                val selectedExists = settings.selectedBrowserPackage.isEmpty() ||
                    installedBrowsers.any { it.packageName == settings.selectedBrowserPackage }

                Text("Browser", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.selectedBrowserPackage.isEmpty() || !selectedExists,
                        onClick = {
                            app.settingsStore.update { it.copy(selectedBrowserPackage = "") }
                        },
                        label = {
                            Text(
                                if (defaultBrowser != null) {
                                    "Standardbrowser (${defaultBrowser.displayName})"
                                } else {
                                    "Standardbrowser"
                                },
                            )
                        },
                    )
                    for (browser in otherBrowsers) {
                        FilterChip(
                            selected = settings.selectedBrowserPackage == browser.packageName,
                            onClick = {
                                app.settingsStore.update { it.copy(selectedBrowserPackage = browser.packageName) }
                            },
                            label = { Text(browser.displayName) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Suchmaschine", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (preset in SearchEnginePreset.DEFAULTS) {
                        FilterChip(
                            selected = settings.selectedSearchEngineId == preset.id,
                            onClick = {
                                app.settingsStore.update { it.copy(selectedSearchEngineId = preset.id) }
                            },
                            label = { Text(preset.name) },
                        )
                    }
                }
                if (settings.selectedSearchEngineId == SearchEnginePreset.CUSTOM_ID) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.customSearchUrlTemplate,
                        onValueChange = { url ->
                            app.settingsStore.update { it.copy(customSearchUrlTemplate = url) }
                        },
                        label = { Text("URL mit %s") },
                        placeholder = { Text("https://searx.example/search?q=%s") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 3. Bildsuche
            SectionCard(title = "Bildsuche") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Bildsuche im Browser",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.enableBrowserImageSearch,
                        onCheckedChange = { checked ->
                            app.settingsStore.update { it.copy(enableBrowserImageSearch = checked) }
                            if (!checked) {
                                app.imageSearchLauncher.clearTemporaryGalleryCrop()
                            }
                        },
                    )
                }
                if (settings.enableBrowserImageSearch) {
                    Spacer(Modifier.height(10.dp))
                    Text("Anbieter", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (provider in BrowserImageSearchProvider.DEFAULTS) {
                            FilterChip(
                                selected = settings.selectedImageSearchProviderId == provider.id,
                                onClick = {
                                    app.settingsStore.update { it.copy(selectedImageSearchProviderId = provider.id) }
                                },
                                label = { Text(provider.name) },
                            )
                        }
                    }
                    if (settings.selectedImageSearchProviderId == BrowserImageSearchProvider.CUSTOM_ID) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = settings.customImageSearchUrl,
                            onValueChange = { value ->
                                app.settingsStore.update { it.copy(customImageSearchUrl = value) }
                            },
                            label = { Text("Bildsuche-URL") },
                            placeholder = { Text("https://tineye.com/") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Für Photo Picker bereitstellen", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Temporärer Ausschnitt, automatisch gelöscht",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.saveCropToGalleryForBrowserUpload,
                            onCheckedChange = { checked ->
                                app.settingsStore.update { it.copy(saveCropToGalleryForBrowserUpload = checked) }
                                if (!checked) {
                                    app.imageSearchLauncher.clearTemporaryGalleryCrop()
                                }
                            },
                        )
                    }
                }
                if (BuildConfig.HAS_UPLOAD_MODULE) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Direkt-Upload",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.enableReverseImageUpload,
                            onCheckedChange = { checked ->
                                app.settingsStore.update { it.copy(enableReverseImageUpload = checked) }
                            },
                        )
                    }
                    if (settings.enableReverseImageUpload) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (provider in ImageUploadProviderConfig.DEFAULTS) {
                                FilterChip(
                                    selected = settings.selectedUploadProviderId == provider.id,
                                    onClick = {
                                        app.settingsStore.update { it.copy(selectedUploadProviderId = provider.id) }
                                    },
                                    label = { Text(provider.name) },
                                )
                            }
                        }
                        if (settings.selectedUploadProviderId == ImageUploadProviderConfig.CUSTOM_ID) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = settings.customUploadEndpointUrl,
                                onValueChange = { value ->
                                    app.settingsStore.update { it.copy(customUploadEndpointUrl = value) }
                                },
                                label = { Text("Upload-URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = settings.customUploadFileFieldName,
                                onValueChange = { value ->
                                    app.settingsStore.update { it.copy(customUploadFileFieldName = value) }
                                },
                                label = { Text("Feldname") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 4. Übersetzung
            SectionCard(title = "Übersetzung") {
                val hasAidl = translationProviders.any { it.isAidl }
                if (hasAidl) {
                    Text(
                        text = "Inline-Übersetzung aktiv",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (translationProviders.isEmpty()) {
                    Text(
                        text = "Kein Dienst gefunden",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (translationProviders.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Anbieter", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (provider in translationProviders) {
                            val badge = if (provider.isAidl) " (AIDL)" else ""
                            FilterChip(
                                selected = settings.preferredTranslationProviderId == provider.id,
                                onClick = {
                                    app.settingsStore.update { it.copy(preferredTranslationProviderId = provider.id) }
                                },
                                label = { Text(provider.displayName + badge) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Zielsprache", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((code, label) in listOf(
                        "" to "App-Standard",
                        "de" to "DE",
                        "en" to "EN",
                        "fr" to "FR",
                        "es" to "ES",
                        "it" to "IT",
                        "ja" to "JA",
                    )) {
                        FilterChip(
                            selected = settings.targetLanguageCode == code,
                            onClick = {
                                app.settingsStore.update { it.copy(targetLanguageCode = code) }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // 5. Texterkennung
            SectionCard(title = "Texterkennung") {
                val modelSource = remember(ocrStatus, importFeedback) { app.ocrModelStore.resolveSource() }
                val statusText = when (ocrStatus) {
                    null -> "Prüfe…"
                    OcrStatus.Ready -> when (modelSource) {
                        OcrModelStore.ModelSource.CustomFiles -> "Bereit (Eigene Modelle)"
                        OcrModelStore.ModelSource.BundledAssets -> "Bereit (Standard-Modell)"
                        is OcrModelStore.ModelSource.Missing -> "Bereit"
                    }
                    OcrStatus.NativeRuntimeMissing -> "Runtime fehlt"
                    is OcrStatus.ModelFilesMissing -> "Modelle fehlen"
                    is OcrStatus.Error -> "Fehler"
                }
                Text(text = statusText, style = MaterialTheme.typography.bodyMedium)
                importFeedback?.let { msg ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Auflösung", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((size, label) in listOf(
                        512 to "512 px",
                        736 to "736 px",
                        960 to "960 px",
                    )) {
                        FilterChip(
                            selected = settings.ocrMaxSideLen == size,
                            onClick = {
                                app.settingsStore.update { it.copy(ocrMaxSideLen = size) }
                            },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { modelPicker.launch(arrayOf("*/*")) }) {
                        Text("Eigene Modelle")
                    }
                    if (modelSource is OcrModelStore.ModelSource.CustomFiles) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    app.ocrModelStore.clearAll()
                                    app.ocrEngine.resetEngine()
                                    ocrStatus = app.ocrEngine.status()
                                    importFeedback = "Standard-Modell wiederhergestellt."
                                }
                            },
                        ) {
                            Text("Zurücksetzen")
                        }
                    }
                }
            }

            // 6. Datenschutz
            SectionCard(title = "Datenschutz") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Auf Sperrbildschirm blockieren",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.blockOnLockscreen,
                        onCheckedChange = { checked ->
                            app.settingsStore.update { it.copy(blockOnLockscreen = checked) }
                        },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}
