package com.openvoice.tts.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openvoice.tts.download.ModelDownloadState
import com.openvoice.tts.model.TtsEngineType
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelSpec
import java.util.Locale

private enum class ModelFilter(val label: String) {
    ALL("전체"),
    KO("한국어"),
    EN("영어"),
    INSTALLED("설치됨"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceModelsScreen(
    uiState: TtsUiState,
    onDownload: (TtsModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDelete: (TtsModelSpec) -> Unit,
    onSelectForLanguage: (TtsLanguage, TtsModelSpec) -> Unit,
    onAddCustomUrlModel: (String, String, TtsEngineType, Set<TtsLanguage>, Int) -> Unit,
    onImportLocalArchive: (String, Uri, TtsEngineType, Set<TtsLanguage>, Int) -> Unit,
) {
    var selectedFilter by remember { mutableStateOf(ModelFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredModels = remember(uiState.allModels, uiState.installedModelIds, selectedFilter) {
        when (selectedFilter) {
            ModelFilter.ALL -> uiState.allModels
            ModelFilter.KO -> uiState.allModels.filter { it.supports(TtsLanguage.KO) }
            ModelFilter.EN -> uiState.allModels.filter { it.supports(TtsLanguage.EN) }
            ModelFilter.INSTALLED -> uiState.allModels.filter { it.id in uiState.installedModelIds }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "공개 음성 모델 다운로드",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "오픈소스 Sherpa-ONNX 모델을 기기에 내려받아 완전 오프라인으로 사용합니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("직접 추가")
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ModelFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                    )
                }
            }
        }

        if (filteredModels.isEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "조건에 해당하는 음성 모델이 없습니다.",
                        modifier = Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(filteredModels, key = { it.id }) { spec ->
                val isInstalled = spec.id in uiState.installedModelIds
                val downloadState = uiState.downloadStates[spec.id] ?: ModelDownloadState.Idle
                val isKoActive = uiState.settings.koModelId == spec.id && isInstalled
                val isEnActive = uiState.settings.enModelId == spec.id && isInstalled

                ModelCard(
                    spec = spec,
                    isInstalled = isInstalled,
                    isKoActive = isKoActive,
                    isEnActive = isEnActive,
                    downloadState = downloadState,
                    onDownload = { onDownload(spec) },
                    onCancel = { onCancelDownload(spec.id) },
                    onDelete = { onDelete(spec) },
                    onSelectForLanguage = { lang -> onSelectForLanguage(lang, spec) },
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showAddDialog) {
        CustomModelDialog(
            onDismiss = { showAddDialog = false },
            onAddUrl = { name, url, type, langs, speakers ->
                showAddDialog = false
                onAddCustomUrlModel(name, url, type, langs, speakers)
            },
            onImportUri = { name, uri, type, langs, speakers ->
                showAddDialog = false
                onImportLocalArchive(name, uri, type, langs, speakers)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(
    spec: TtsModelSpec,
    isInstalled: Boolean,
    isKoActive: Boolean,
    isEnActive: Boolean,
    downloadState: ModelDownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onSelectForLanguage: (TtsLanguage) -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = spec.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AssistChip(onClick = {}, label = { Text(spec.engineType.badge) })
                spec.languages.forEach { lang ->
                    AssistChip(onClick = {}, label = { Text(lang.displayNameKo) })
                }
                if (spec.approxSizeMb > 0) {
                    AssistChip(onClick = {}, label = { Text("~${spec.approxSizeMb} MB") })
                }
                if (spec.speakers.size > 1) {
                    AssistChip(onClick = {}, label = { Text("화자 ${spec.speakers.size}종") })
                }
            }

            when (downloadState) {
                is ModelDownloadState.Downloading -> {
                    val downloadedMb = downloadState.bytesDownloaded / (1024f * 1024f)
                    val totalMb = downloadState.totalBytes / (1024f * 1024f)
                    if (downloadState.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "다운로드 중... %.1f MB / %.1f MB (%d%%)",
                                downloadedMb,
                                totalMb,
                                (downloadState.progress * 100).toInt(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = String.format(Locale.US, "다운로드 중... %.1f MB", downloadedMb),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("취소")
                    }
                }

                is ModelDownloadState.Extracting -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "압축 해제 및 모델 검증 중...",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                is ModelDownloadState.Error -> {
                    Text(
                        text = "오류: ${downloadState.message}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = onDownload) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("다시 시도")
                    }
                }

                ModelDownloadState.Idle -> {
                    if (isInstalled) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (spec.supports(TtsLanguage.KO)) {
                                if (isKoActive) {
                                    FilledTonalButton(onClick = {}) {
                                        Icon(Icons.Rounded.Check, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("한국어 사용 중")
                                    }
                                } else {
                                    OutlinedButton(onClick = { onSelectForLanguage(TtsLanguage.KO) }) {
                                        Text("한국어 기본 적용")
                                    }
                                }
                            }
                            if (spec.supports(TtsLanguage.EN)) {
                                if (isEnActive) {
                                    FilledTonalButton(onClick = {}) {
                                        Icon(Icons.Rounded.Check, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("영어 사용 중")
                                    }
                                } else {
                                    OutlinedButton(onClick = { onSelectForLanguage(TtsLanguage.EN) }) {
                                        Text("영어 기본 적용")
                                    }
                                }
                            }
                            TextButton(onClick = onDelete) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("삭제", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    } else {
                        Button(onClick = onDownload) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("모델 다운로드")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomModelDialog(
    onDismiss: () -> Unit,
    onAddUrl: (String, String, TtsEngineType, Set<TtsLanguage>, Int) -> Unit,
    onImportUri: (String, Uri, TtsEngineType, Set<TtsLanguage>, Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(TtsEngineType.VITS_PIPER) }
    var supportKo by remember { mutableStateOf(true) }
    var supportEn by remember { mutableStateOf(true) }
    var speakerCountText by remember { mutableStateOf("1") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val langs = buildSet {
                if (supportKo) add(TtsLanguage.KO)
                if (supportEn) add(TtsLanguage.EN)
            }
            onImportUri(
                name.ifBlank { "로컬 Sherpa 모델" },
                uri,
                selectedType,
                langs,
                speakerCountText.toIntOrNull() ?: 1,
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("커스텀 Sherpa-ONNX 모델 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("모델 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("다운로드 URL (.tar.bz2 / .tar.gz)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("엔진 타입", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TtsEngineType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.badge) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = supportKo, onCheckedChange = { supportKo = it })
                    Text("한국어")
                    Spacer(Modifier.width(12.dp))
                    Checkbox(checked = supportEn, onCheckedChange = { supportEn = it })
                    Text("영어")
                }
                OutlinedTextField(
                    value = speakerCountText,
                    onValueChange = { speakerCountText = it.filter(Char::isDigit) },
                    label = { Text("화자 수 (기본 1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("기기에서 .tar.bz2 / .tar.gz 파일 가져오기")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = url.startsWith("http://") || url.startsWith("https://"),
                onClick = {
                    val langs = buildSet {
                        if (supportKo) add(TtsLanguage.KO)
                        if (supportEn) add(TtsLanguage.EN)
                    }
                    onAddUrl(
                        name.ifBlank { "URL 커스텀 모델" },
                        url,
                        selectedType,
                        langs,
                        speakerCountText.toIntOrNull() ?: 1,
                    )
                },
            ) {
                Text("URL 다운로드")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        },
    )
}
