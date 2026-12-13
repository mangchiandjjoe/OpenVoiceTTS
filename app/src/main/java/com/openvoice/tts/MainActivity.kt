package com.openvoice.tts

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openvoice.tts.ui.AdvancedSettingsScreen
import com.openvoice.tts.ui.ControlPanelScreen
import com.openvoice.tts.ui.TtsViewModel
import com.openvoice.tts.ui.VoiceModelsScreen
import com.openvoice.tts.ui.theme.OpenVoiceTheme

class MainActivity : ComponentActivity() {

    private val viewModel: TtsViewModel by viewModels()
    private var selectedTab by mutableIntStateOf(TAB_CONTROL)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        setContent {
            OpenVoiceTheme {
                OpenVoiceAppScaffold(
                    viewModel = viewModel,
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                    onOpenSystemTtsSettings = { openAndroidTtsSettings() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemEngineStatus()
    }

    private fun handleIntent(intent: Intent?) {
        val tab = intent?.getIntExtra(EXTRA_INITIAL_TAB, -1) ?: -1
        if (tab in TAB_CONTROL..TAB_ADVANCED) {
            selectedTab = tab
        }
    }

    private fun openAndroidTtsSettings() {
        val ttsSettingsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(ttsSettingsIntent) }
            .onFailure {
                // Fallback to general Accessibility Settings if vendor removed direct TTS intent
                runCatching {
                    startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val TAB_CONTROL = 0
        const val TAB_MODELS = 1
        const val TAB_ADVANCED = 2
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenVoiceAppScaffold(
    viewModel: TtsViewModel,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onOpenSystemTtsSettings: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val topTitle = when (selectedTab) {
        MainActivity.TAB_CONTROL -> "OpenVoice TTS 제어판"
        MainActivity.TAB_MODELS -> "음성 모델 관리"
        else -> "고급 설정"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(title = { Text(topTitle) })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == MainActivity.TAB_CONTROL,
                    onClick = { onTabSelected(MainActivity.TAB_CONTROL) },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    label = { Text("제어판") },
                )
                NavigationBarItem(
                    selected = selectedTab == MainActivity.TAB_MODELS,
                    onClick = { onTabSelected(MainActivity.TAB_MODELS) },
                    icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    label = { Text("음성 모델") },
                )
                NavigationBarItem(
                    selected = selectedTab == MainActivity.TAB_ADVANCED,
                    onClick = { onTabSelected(MainActivity.TAB_ADVANCED) },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("고급 설정") },
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                MainActivity.TAB_CONTROL -> ControlPanelScreen(
                    uiState = uiState,
                    onOpenSystemTtsSettings = onOpenSystemTtsSettings,
                    onNavigateToModels = { onTabSelected(MainActivity.TAB_MODELS) },
                    onSelectModel = viewModel::setActiveModel,
                    onSelectSpeaker = viewModel::setSpeakerId,
                    onSpeedChange = viewModel::setSpeechRate,
                    onPitchChange = viewModel::setPitch,
                    onVolumeChange = viewModel::setVolumeGain,
                    onInterSentencePauseChange = viewModel::setInterSentencePauseMs,
                    onResetAudioControls = viewModel::resetAudioControls,
                    onPlayPreview = { text -> viewModel.playPreview(text) },
                    onStopPreview = viewModel::stopPreview,
                )

                MainActivity.TAB_MODELS -> VoiceModelsScreen(
                    uiState = uiState,
                    onDownload = viewModel::downloadModel,
                    onCancelDownload = viewModel::cancelDownload,
                    onDelete = viewModel::deleteModel,
                    onSelectForLanguage = { lang, spec -> viewModel.setActiveModel(lang, spec.id, 0) },
                    onAddCustomUrlModel = viewModel::addCustomUrlModel,
                    onImportLocalArchive = viewModel::importLocalModelArchive,
                )

                else -> AdvancedSettingsScreen(
                    uiState = uiState,
                    onToggleCombineSystemRatePitch = viewModel::setCombineWithSystemRatePitch,
                    onTogglePreferControlPanelVoice = viewModel::setPreferControlPanelVoice,
                    onToggleAutoDetectMixedLanguage = viewModel::setAutoDetectMixedLanguage,
                    onNumThreadsChange = viewModel::setNumThreads,
                    onSupertonicStepsChange = viewModel::setSupertonicSteps,
                )
            }
        }
    }
}
