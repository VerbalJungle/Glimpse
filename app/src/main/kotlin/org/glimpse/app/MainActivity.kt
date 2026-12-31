package org.glimpse.app

import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import org.glimpse.core.assist.AssistantStatusHelper
import org.glimpse.core.assist.GlimpseShareActivity
import org.glimpse.core.model.AiAppInfo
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
    var selectedLanguageTag by remember { mutableStateOf(AppLanguageManager.currentLanguageTag(context)) }
    var ocrStatus by remember { mutableStateOf<OcrStatus?>(null) }
    var importFeedback by remember { mutableStateOf<String?>(null) }
    var translationProviders by remember { mutableStateOf<List<TranslationProviderInfo>>(emptyList()) }
    var installedBrowsers by remember { mutableStateOf<List<BrowserInfo>>(emptyList()) }
    var installedAiApps by remember { mutableStateOf<List<AiAppInfo>>(emptyList()) }
    var showAllAiApps by remember { mutableStateOf(false) }

    fun refreshSystemState() {
        isDefaultAssistant = AssistantStatusHelper.isDefaultAssistant(context)
        isScreenshotEnabled = AssistantStatusHelper.isAssistScreenshotEnabled(context)
        selectedLanguageTag = AppLanguageManager.currentLanguageTag(context)
        translationProviders = app.translationManager.discoverProviders()
        installedBrowsers = app.browserDiscoveryManager.discoverBrowsers()
        installedAiApps = app.aiAppDiscoveryManager.discoverAiApps()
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
                    if (result.imported.isNotEmpty()) {
                        append(context.getString(R.string.ocr_import_imported, result.imported.joinToString()))
                    }
                    if (result.skipped.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(context.getString(R.string.ocr_import_skipped, result.skipped.joinToString()))
                    }
                    if (result.missing.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(context.getString(R.string.ocr_import_missing, result.missing.joinToString()))
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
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
                            text = stringResource(
                                if (BuildConfig.HAS_UPLOAD_MODULE) R.string.flavor_standard else R.string.flavor_offline,
                            ),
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
            // 1. Assistant
            SectionCard(title = stringResource(R.string.section_assistant)) {
                Text(
                    text = stringResource(
                        if (isDefaultAssistant) R.string.status_active else R.string.status_not_configured,
                    ),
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
                        text = stringResource(R.string.assistant_screenshot_disabled_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { context.startActivity(AssistantStatusHelper.assistantSettingsIntent()) }) {
                        Text(stringResource(R.string.action_settings))
                    }
                    OutlinedButton(onClick = { testImagePicker.launch("image/*") }) {
                        Text(stringResource(R.string.action_test_image))
                    }
                }
            }

            // 2. Search
            SectionCard(title = stringResource(R.string.section_search)) {
                val defaultBrowser = installedBrowsers.firstOrNull { it.isDefault }
                val otherBrowsers = installedBrowsers.filterNot { it.isDefault }
                val selectedExists = settings.selectedBrowserPackage.isEmpty() ||
                    installedBrowsers.any { it.packageName == settings.selectedBrowserPackage }

                Text(stringResource(R.string.label_browser), style = MaterialTheme.typography.labelMedium)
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
                                    stringResource(R.string.default_browser_with_name, defaultBrowser.displayName)
                                } else {
                                    stringResource(R.string.default_browser)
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
                Text(stringResource(R.string.label_search_engine), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (preset in SearchEnginePreset.DEFAULTS) {
                        FilterChip(
                            selected = settings.selectedSearchEngineId == preset.id,
                            onClick = {
                                app.settingsStore.update { it.copy(selectedSearchEngineId = preset.id) }
                            },
                            label = {
                                Text(
                                    if (preset.id == SearchEnginePreset.CUSTOM_ID) {
                                        stringResource(R.string.option_custom)
                                    } else {
                                        preset.name
                                    },
                                )
                            },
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
                        label = { Text(stringResource(R.string.label_custom_url_template)) },
                        placeholder = { Text("https://searx.example/search?q=%s") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 3. Image search
            SectionCard(title = stringResource(R.string.section_image_search)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.toggle_browser_image_search),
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
                    Text(stringResource(R.string.label_provider), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (provider in BrowserImageSearchProvider.DEFAULTS) {
                            FilterChip(
                                selected = settings.selectedImageSearchProviderId == provider.id,
                                onClick = {
                                    app.settingsStore.update { it.copy(selectedImageSearchProviderId = provider.id) }
                                },
                                label = {
                                    Text(
                                        if (provider.id == BrowserImageSearchProvider.CUSTOM_ID) {
                                            stringResource(R.string.option_custom)
                                        } else {
                                            provider.name
                                        },
                                    )
                                },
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
                            label = { Text(stringResource(R.string.label_image_search_url)) },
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
                            Text(
                                text = stringResource(R.string.toggle_photo_picker),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(R.string.toggle_photo_picker_subtitle),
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
                            text = stringResource(R.string.toggle_direct_upload),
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
                                    label = {
                                        Text(
                                            if (provider.id == ImageUploadProviderConfig.CUSTOM_ID) {
                                                stringResource(R.string.option_custom_endpoint)
                                            } else {
                                                provider.name
                                            },
                                        )
                                    },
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
                                label = { Text(stringResource(R.string.label_upload_url)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = settings.customUploadFileFieldName,
                                onValueChange = { value ->
                                    app.settingsStore.update { it.copy(customUploadFileFieldName = value) }
                                },
                                label = { Text(stringResource(R.string.label_field_name)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 4. Translation
            SectionCard(title = stringResource(R.string.section_translation)) {
                val hasAidl = translationProviders.any { it.isAidl }
                if (hasAidl) {
                    Text(
                        text = stringResource(R.string.translation_inline_active),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (translationProviders.isEmpty()) {
                    Text(
                        text = stringResource(R.string.translation_no_service),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.translation_inline_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (translationProviders.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.label_provider), style = MaterialTheme.typography.labelMedium)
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
                Text(stringResource(R.string.label_target_language), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((code, label) in listOf(
                        "" to stringResource(R.string.target_language_app_default),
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

            // 5. AI Assistant (BYOK)
            SectionCard(title = stringResource(R.string.section_ai_assistant)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.toggle_ai_assistant),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.enableAiAssistant,
                        onCheckedChange = { checked ->
                            app.settingsStore.update { it.copy(enableAiAssistant = checked) }
                        },
                    )
                }
                if (settings.enableAiAssistant) {
                    val hasOtherAiApps = installedAiApps.any { !it.isKnownAiApp }
                    val visibleAiApps = if (showAllAiApps) {
                        installedAiApps
                    } else {
                        installedAiApps.filter {
                            it.isKnownAiApp || it.packageName == settings.selectedAiAppPackage
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.label_ai_app), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.selectedAiAppPackage.isEmpty(),
                            onClick = {
                                app.settingsStore.update { it.copy(selectedAiAppPackage = "") }
                            },
                            label = { Text(stringResource(R.string.option_ask_every_time)) },
                        )
                        for (aiApp in visibleAiApps) {
                            FilterChip(
                                selected = settings.selectedAiAppPackage == aiApp.packageName,
                                onClick = {
                                    app.settingsStore.update { it.copy(selectedAiAppPackage = aiApp.packageName) }
                                },
                                label = { Text(aiApp.displayName) },
                            )
                        }
                        if (hasOtherAiApps) {
                            FilterChip(
                                selected = showAllAiApps,
                                onClick = { showAllAiApps = !showAllAiApps },
                                label = {
                                    Text(
                                        stringResource(
                                            if (showAllAiApps) R.string.option_fewer_apps else R.string.option_all_apps,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = settings.aiPromptPrefix,
                        onValueChange = { value ->
                            app.settingsStore.update { it.copy(aiPromptPrefix = value) }
                        },
                        label = { Text(stringResource(R.string.label_ai_prompt_prefix)) },
                        placeholder = { Text(stringResource(R.string.placeholder_ai_prompt_prefix)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 6. Text recognition
            SectionCard(title = stringResource(R.string.section_ocr)) {
                val modelSource = remember(ocrStatus, importFeedback) { app.ocrModelStore.resolveSource() }
                val statusText = when (ocrStatus) {
                    null -> stringResource(R.string.ocr_status_checking)
                    OcrStatus.Ready -> when (modelSource) {
                        OcrModelStore.ModelSource.CustomFiles -> stringResource(R.string.ocr_status_ready_custom)
                        OcrModelStore.ModelSource.BundledAssets -> stringResource(R.string.ocr_status_ready_bundled)
                        is OcrModelStore.ModelSource.Missing -> stringResource(R.string.ocr_status_ready)
                    }
                    OcrStatus.NativeRuntimeMissing -> stringResource(R.string.ocr_status_runtime_missing)
                    is OcrStatus.ModelFilesMissing -> stringResource(R.string.ocr_status_models_missing)
                    is OcrStatus.Error -> stringResource(R.string.ocr_status_error)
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
                Text(stringResource(R.string.label_resolution), style = MaterialTheme.typography.labelMedium)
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
                        Text(stringResource(R.string.action_custom_models))
                    }
                    if (modelSource is OcrModelStore.ModelSource.CustomFiles) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    app.ocrModelStore.clearAll()
                                    app.ocrEngine.resetEngine()
                                    ocrStatus = app.ocrEngine.status()
                                    importFeedback = context.getString(R.string.ocr_default_model_restored)
                                }
                            },
                        ) {
                            Text(stringResource(R.string.action_reset))
                        }
                    }
                }
            }

            // 6. Privacy
            SectionCard(title = stringResource(R.string.section_privacy)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.toggle_block_lockscreen),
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

            // 7. Language
            SectionCard(title = stringResource(R.string.section_language)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedLanguageTag.isEmpty(),
                        onClick = {
                            selectedLanguageTag = ""
                            AppLanguageManager.setLanguageTag(context, "")
                        },
                        label = { Text(stringResource(R.string.language_system_default)) },
                    )
                    for (option in AppLanguageManager.SUPPORTED_LANGUAGES) {
                        FilterChip(
                            selected = selectedLanguageTag == option.languageTag,
                            onClick = {
                                selectedLanguageTag = option.languageTag
                                AppLanguageManager.setLanguageTag(context, option.languageTag)
                            },
                            label = { Text(option.nativeLabel) },
                        )
                    }
                }
            }

            val (installedVersionName, installedVersionCode) = remember(context) {
                runCatching {
                    val info = context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0L),
                    )
                    (info.versionName ?: BuildConfig.VERSION_NAME) to info.longVersionCode
                }.getOrElse {
                    BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong()
                }
            }
            Text(
                text = stringResource(R.string.version_footer, installedVersionName, installedVersionCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )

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
