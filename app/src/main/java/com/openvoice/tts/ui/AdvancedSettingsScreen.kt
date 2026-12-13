package com.openvoice.tts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AdvancedSettingsScreen(
    uiState: TtsUiState,
    onToggleCombineSystemRatePitch: (Boolean) -> Unit,
    onTogglePreferControlPanelVoice: (Boolean) -> Unit,
    onToggleAutoDetectMixedLanguage: (Boolean) -> Unit,
    onNumThreadsChange: (Int) -> Unit,
    onSupertonicStepsChange: (Int) -> Unit,
) {
    val settings = uiState.settings
    val storageMb = uiState.totalStorageBytes / (1024f * 1024f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "시스템 연동 및 언어 처리",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                SwitchSettingRow(
                    title = "제어판 음성·화자 즉시 우선 적용",
                    subtitle = "켜짐: 다른 앱(문 리더 등)이 연결 시점의 이전 화자 이름을 계속 보내더라도 제어판에서 변경한 모델과 화자가 다음 문장부터 즉시 적용됩니다.",
                    checked = settings.preferControlPanelVoice,
                    onCheckedChange = onTogglePreferControlPanelVoice,
                )

                HorizontalDivider()

                SwitchSettingRow(
                    title = "안드로이드 시스템 속도·피치와 연동",
                    subtitle = "켜짐: Android 시스템 TTS 설정 및 타 앱이 요청한 속도·피치에 앱 제어판 값을 곱하여 적용합니다.\n꺼짐: 앱 제어판 값으로 고정합니다.",
                    checked = settings.combineWithSystemRatePitch,
                    onCheckedChange = onToggleCombineSystemRatePitch,
                )

                HorizontalDivider()

                SwitchSettingRow(
                    title = "한/영 혼용 문장 자동 언어 감지",
                    subtitle = "한 문장 안에 한국어와 영어가 섞여 있을 때 각 구간에 맞는 한국어/영어 음성 모델로 자동 전환합니다.",
                    checked = settings.autoDetectMixedLanguage,
                    onCheckedChange = onToggleAutoDetectMixedLanguage,
                )
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "온디바이스 추론 성능",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("ONNX CPU 스레드 수", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${settings.numThreads} 스레드",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = settings.numThreads.toFloat(),
                        onValueChange = { onNumThreadsChange(it.roundToInt().coerceIn(1, 4)) },
                        valueRange = 1f..4f,
                        steps = 2,
                    )
                    Text(
                        text = "스레드가 많을수록 합성이 빨라지지만 배터리 소모가 증가할 수 있습니다 (권장: 2).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider()

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Supertonic 추론 스텝 (음질 vs 속도)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${settings.supertonicSteps} steps",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = settings.supertonicSteps.toFloat(),
                        onValueChange = { onSupertonicStepsChange(it.roundToInt().coerceIn(2, 10)) },
                        valueRange = 2f..10f,
                        steps = 7,
                    )
                    Text(
                        text = "낮을수록 초저지연(2~4), 높을수록 더 자연스러운 음질(5~8)을 제공합니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "저장 공간 및 오픈소스 정보",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "설치된 음성 모델: %d개 (사용 용량: %.1f MB)",
                        uiState.installedModelIds.size,
                        storageMb,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "추론 엔진: k2-fsa/sherpa-onnx (Apache 2.0)\n음성 모델: Supertonic / Piper / Mimic3 공개 오프라인 모델\n피치 조절: 내장 WSOLA + Cubic Resampling DSP",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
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
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
