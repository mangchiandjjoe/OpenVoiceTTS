package com.openvoice.tts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelSpec
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlPanelScreen(
    uiState: TtsUiState,
    onOpenSystemTtsSettings: () -> Unit,
    onNavigateToModels: () -> Unit,
    onSelectModel: (TtsLanguage, String, Int) -> Unit,
    onSelectSpeaker: (TtsLanguage, Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onInterSentencePauseChange: (Int) -> Unit,
    onResetAudioControls: () -> Unit,
    onPlayPreview: (String) -> Unit,
    onStopPreview: () -> Unit,
) {
    var previewText by rememberSaveable {
        mutableStateOf("안녕하세요. OpenVoice 오프라인 TTS 엔진입니다. Hello from Android!")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Android System TTS Engine Status Banner
        SystemEngineStatusCard(
            isDefault = uiState.isDefaultSystemEngine,
            currentEngine = uiState.currentDefaultEnginePackage,
            onOpenSettings = onOpenSystemTtsSettings,
        )

        // 2. Active Voices (Korean & English)
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "언어별 기본 음성",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                LanguageVoiceSelector(
                    language = TtsLanguage.KO,
                    installedModels = uiState.installedModelsFor(TtsLanguage.KO),
                    activeModel = uiState.activeModelFor(TtsLanguage.KO),
                    activeSpeakerId = uiState.settings.koSpeakerId,
                    onSelectModel = { model ->
                        onSelectModel(TtsLanguage.KO, model.id, 0)
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                    onSelectSpeaker = { sid ->
                        onSelectSpeaker(TtsLanguage.KO, sid)
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                    onNavigateToModels = onNavigateToModels,
                )

                HorizontalDivider()

                LanguageVoiceSelector(
                    language = TtsLanguage.EN,
                    installedModels = uiState.installedModelsFor(TtsLanguage.EN),
                    activeModel = uiState.activeModelFor(TtsLanguage.EN),
                    activeSpeakerId = uiState.settings.enSpeakerId,
                    onSelectModel = { model ->
                        onSelectModel(TtsLanguage.EN, model.id, 0)
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                    onSelectSpeaker = { sid ->
                        onSelectSpeaker(TtsLanguage.EN, sid)
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                    onNavigateToModels = onNavigateToModels,
                )
            }
        }

        // 3. Speed / Pitch / Volume Control Sliders
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "음성 제어판 (속도 · 피치 · 음량)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(onClick = onResetAudioControls) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("초기화")
                    }
                }

                ControlSliderRow(
                    icon = Icons.Rounded.Speed,
                    label = "말하기 속도",
                    valueText = String.format(Locale.US, "%.2fx", uiState.settings.speechRate),
                    value = uiState.settings.speechRate,
                    valueRange = 0.5f..2.5f,
                    onValueChange = onSpeedChange,
                    onValueChangeFinished = {
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                )

                ControlSliderRow(
                    icon = Icons.Rounded.GraphicEq,
                    label = "음높이 (피치)",
                    valueText = String.format(Locale.US, "%.2fx", uiState.settings.pitch),
                    value = uiState.settings.pitch,
                    valueRange = 0.5f..2.0f,
                    onValueChange = onPitchChange,
                    onValueChangeFinished = {
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                )

                ControlSliderRow(
                    icon = Icons.Rounded.VolumeUp,
                    label = "출력 음량 게인",
                    valueText = "${(uiState.settings.volumeGain * 100).toInt()}%",
                    value = uiState.settings.volumeGain,
                    valueRange = 0.2f..1.5f,
                    onValueChange = onVolumeChange,
                    onValueChangeFinished = {
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                )

                HorizontalDivider()

                InterSentencePauseSelector(
                    pauseMs = uiState.settings.interSentencePauseMs,
                    onPauseChange = onInterSentencePauseChange,
                    onChangeFinished = {
                        if (uiState.isSpeakingPreview) onPlayPreview(previewText)
                    },
                )
            }
        }

        // 4. Live Test Playground
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "실시간 미리듣기",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AssistChip(
                        onClick = {
                            previewText = "안녕하세요. 오픈보이스 음성 합성 엔진입니다. 속도와 음높이를 자유롭게 조절해 보세요."
                        },
                        label = { Text("한국어 예시") },
                    )
                    AssistChip(
                        onClick = {
                            previewText = "Hello! OpenVoice runs completely offline on Android with natural speech synthesis."
                        },
                        label = { Text("영어 예시") },
                    )
                    AssistChip(
                        onClick = {
                            previewText = "오늘 Android 기기에서 Supertonic 3 오프라인 TTS 모델을 테스트합니다."
                        },
                        label = { Text("한/영 혼용") },
                    )
                }

                OutlinedTextField(
                    value = previewText,
                    onValueChange = { previewText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    label = { Text("테스트할 문장을 입력하세요") },
                )

                if (!uiState.previewMessage.isNullOrBlank()) {
                    Text(
                        text = uiState.previewMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (uiState.isSpeakingPreview) {
                        Button(
                            onClick = onStopPreview,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("재생 중지")
                        }
                    } else {
                        Button(
                            onClick = { onPlayPreview(previewText) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("미리듣기 재생")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SystemEngineStatusCard(
    isDefault: Boolean,
    currentEngine: String?,
    onOpenSettings: () -> Unit,
) {
    val containerColor = if (isDefault) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isDefault) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (isDefault) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                )
                Text(
                    text = if (isDefault) {
                        "기본 안드로이드 TTS 엔진으로 활성화됨"
                    } else {
                        "기본 TTS 엔진이 아직 설정되지 않음"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            Text(
                text = if (isDefault) {
                    "이제 구글 TTS 대신 OpenVoice가 시스템 전역(TalkBack, 전자책, 내비게이션 등)에서 사용됩니다."
                } else {
                    val engineLabel = currentEngine?.takeIf { it.isNotBlank() } ?: "Google TTS"
                    "현재 기본 엔진: $engineLabel\n아래 버튼으로 안드로이드 TTS 설정을 열어 'OpenVoice TTS 엔진'을 선택해 주세요."
                },
                style = MaterialTheme.typography.bodySmall,
            )

            FilledTonalButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("안드로이드 시스템 TTS 설정 열기")
            }
        }
    }
}

@Composable
private fun LanguageVoiceSelector(
    language: TtsLanguage,
    installedModels: List<TtsModelSpec>,
    activeModel: TtsModelSpec?,
    activeSpeakerId: Int,
    onSelectModel: (TtsModelSpec) -> Unit,
    onSelectSpeaker: (Int) -> Unit,
    onNavigateToModels: () -> Unit,
) {
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var speakerMenuExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "${language.displayNameKo} (${language.displayNameEn})",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )

        if (installedModels.isEmpty() || activeModel == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "설치된 ${language.displayNameKo} 모델이 없습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = onNavigateToModels) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("다운로드")
                }
            }
        } else {
            Box {
                OutlinedButton(
                    onClick = { modelMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "모델: ${activeModel.displayName}",
                        modifier = Modifier.weight(1f),
                    )
                }
                DropdownMenu(
                    expanded = modelMenuExpanded,
                    onDismissRequest = { modelMenuExpanded = false },
                ) {
                    installedModels.forEach { model ->
                        DropdownMenuItem(
                            text = { Text("${model.displayName} (${model.engineType.badge})") },
                            onClick = {
                                modelMenuExpanded = false
                                onSelectModel(model)
                            },
                        )
                    }
                }
            }

            if (activeModel.speakers.size > 1) {
                val activeSpeaker = activeModel.speakers.firstOrNull { it.id == activeSpeakerId }
                    ?: activeModel.speakers.first()
                Box {
                    OutlinedButton(
                        onClick = { speakerMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "화자: ${activeSpeaker.name}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DropdownMenu(
                        expanded = speakerMenuExpanded,
                        onDismissRequest = { speakerMenuExpanded = false },
                    ) {
                        activeModel.speakers.forEach { speaker ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(speaker.name, fontWeight = FontWeight.Medium)
                                        if (speaker.description.isNotBlank()) {
                                            Text(
                                                text = speaker.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    speakerMenuExpanded = false
                                    onSelectSpeaker(speaker.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlSliderRow(
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = { raw ->
                val stepped = (raw * 20f).roundToInt() / 20f
                onValueChange(stepped.coerceIn(valueRange.start, valueRange.endInclusive))
            },
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InterSentencePauseSelector(
    pauseMs: Int,
    onPauseChange: (Int) -> Unit,
    onChangeFinished: () -> Unit = {},
) {
    val presets = listOf(
        0 to "없음 (0ms)",
        30 to "최소 (30ms)",
        70 to "짧게 (70ms)",
        180 to "보통 (180ms)",
        400 to "길게 (400ms)",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.HourglassBottom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("문장 간 무음 간격", style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = "${pauseMs} ms",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Slider(
            value = pauseMs.toFloat(),
            onValueChange = { raw ->
                val stepped = ((raw / 10f).roundToInt() * 10).coerceIn(0, 800)
                onPauseChange(stepped)
            },
            onValueChangeFinished = onChangeFinished,
            valueRange = 0f..800f,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            presets.forEach { (ms, label) ->
                FilterChip(
                    selected = pauseMs == ms,
                    onClick = {
                        onPauseChange(ms)
                        onChangeFinished()
                    },
                    label = { Text(label) },
                )
            }
        }
    }
}
