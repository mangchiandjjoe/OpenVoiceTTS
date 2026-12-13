# OpenVoice TTS (Android 시스템 TTS 엔진 대체 앱)

안드로이드 운영체제에서 **Google TTS 엔진을 대체**하여 사용할 수 있는 완전 오프라인 오픈소스 TTS 엔진 앱입니다.  
`k2-fsa/sherpa-onnx` 온디바이스 추론 엔진을 기반으로 공개된 **한국어·영어 음성 모델**을 앱 내에서 직접 다운로드하고, **제어판에서 음성(모델/화자), 속도, 음높이(피치), 음량**을 실시간으로 조절할 수 있습니다.

---

## 주요 기능

1. **Android 시스템 `TextToSpeechService` 완전 통합**
   - 안드로이드 **설정 → 접근성(또는 시스템) → 글자 읽어주기 출력(TTS)** 에서 기본 엔진으로 선택 가능
   - `CheckVoiceDataActivity`, `InstallVoiceDataActivity`, `GetSampleTextActivity`, `tts_engine.xml` 설정 연결 포함
   - TalkBack, 전자책 리더, 내비게이션 등 안드로이드 표준 TTS API를 사용하는 모든 앱과 호환
   - 설치된 모델 및 화자를 Android 네이티브 `Voice` 목록으로 자동 노출

2. **공개 한국어·영어 음성 모델 매니저 (오프라인 동작)**
   - **Supertonic 3 다국어 (한/영, 10개 화자, int8)** — 한국어와 영어를 단일 경량 모델로 자연스럽게 낭독
   - **Mimic3 한국어 여성 (KSS, 초경량 VITS)** — 저사양 기기용 초고속 한국어 모델
   - **Piper 영어 모델 (Lessac / Amy / Ryan / LibriTTS-R 다화자)** — 다양한 미국 영어 여성·남성 음성
   - **직접 추가 지원**: GitHub Releases / Hugging Face `.tar.bz2` / `.tar.gz` URL 다운로드 또는 기기 로컬 파일 가져오기 지원

3. **음성 제어판 (Control Panel)**
   - 언어별(한국어 / 영어) 기본 모델 및 화자(Speaker ID) 선택
   - **말하기 속도 (0.50x ~ 2.50x)**: Sherpa-ONNX 네이티브 속도 제어
   - **음높이 / 피치 (0.50x ~ 2.00x)**: 내장 순수 Kotlin WSOLA + Cubic Resampling DSP로 재생 길이 왜곡 없이 독립 피치 조절
   - **출력 음량 게인 (20% ~ 150%)**: Soft-clipping 리미터 포함
   - **실시간 미리듣기**: 한국어 / 영어 / 한·영 혼용 테스트 문장 즉시 재생
   - **한/영 혼용 자동 언어 감지**: 한 문장에 한국어와 영어가 섞여 있을 때 각 언어에 맞는 모델/언어 코드로 자동 전환 (다른 샘플레이트 모델 간 자동 리샘플링 포함)

---

## 프로젝트 구조

```text
OpenVoiceTTS/
├── app/
│   ├── build.gradle.kts                # Compose, DataStore, OkHttp, Commons Compress + AAR 다운로드 태스크
│   ├── libs/                           # 여기에 sherpa-onnx-<version>.aar 배치
│   └── src/main/
│       ├── AndroidManifest.xml         # TextToSpeechService 및 시스템 TTS 인텐트 등록
│       ├── res/xml/tts_engine.xml      # 시스템 TTS 설정 톱니바퀴 -> 제어판 연결
│       └── java/com/openvoice/tts/
│           ├── OpenVoiceApplication.kt
│           ├── MainActivity.kt         # 3탭 제어판 / 음성 모델 / 고급 설정
│           ├── model/
│           │   └── TtsModelSpec.kt     # 공개 한국어/영어 모델 카탈로그 및 언어 정규화
│           ├── data/
│           │   └── TtsPreferencesRepository.kt  # DataStore 영속 설정
│           ├── download/
│           │   └── ModelDownloadManager.kt      # OkHttp 스트리밍 다운로드 + tar.bz2/gz 안전 압축 해제
│           ├── engine/
│           │   ├── SherpaTtsEngine.kt           # Sherpa-ONNX OfflineTts (Supertonic/VITS/Kokoro)
│           │   ├── PitchShiftProcessor.kt       # WSOLA 피치 시프팅 + 리샘플링 + PCM16 변환
│           │   ├── TextSegmenter.kt             # 문장 분리 및 한/영 혼용 구간 감지
│           │   └── PreviewAudioPlayer.kt        # 제어판 실시간 AudioTrack 재생기
│           ├── service/
│           │   ├── OpenVoiceTtsService.kt       # Android TextToSpeechService 구현
│           │   ├── CheckVoiceDataActivity.kt
│           │   ├── InstallVoiceDataActivity.kt
│           │   └── GetSampleTextActivity.kt
│           └── ui/
│               ├── TtsViewModel.kt
│               ├── ControlPanelScreen.kt
│               ├── VoiceModelsScreen.kt
│               ├── AdvancedSettingsScreen.kt
│               └── theme/Theme.kt
└── app/src/test/java/com/openvoice/tts/         # DSP, 세그멘터, 모델 스펙 단위 테스트
```

---

## 빌드 및 실행 방법

> 요구 사항: **Android Studio Ladybug (2024.2) 이상**, **JDK 17**, **Android SDK 35**

### 1. Sherpa-ONNX Android AAR 준비
`sherpa-onnx` 공식 릴리즈에서 최신 Android `.aar` 파일을 받아 `app/libs/` 폴더에 넣어야 합니다. (Supertonic 지원을 위해 최신 릴리즈 권장)

- **방법 A (Gradle 태스크 자동 다운로드):**
  ```bash
  ./gradlew :app:downloadSherpaOnnxAar
  ```
- **방법 B (수동 다운로드):**
  1. [k2-fsa/sherpa-onnx Releases](https://github.com/k2-fsa/sherpa-onnx/releases) 또는 [Hugging Face `csukuangfj2/sherpa-onnx-libs`](https://huggingface.co/csukuangfj2/sherpa-onnx-libs) 에서 `sherpa-onnx-<version>.aar` 다운로드
  2. 다운로드한 파일을 `app/libs/` 폴더로 복사

### 2. Android Studio에서 빌드 및 설치
1. Android Studio에서 본 프로젝트 폴더(`c:\Users\pitecus\project`)를 엽니다.
2. Gradle Sync 후 안드로이드 기기 또는 에뮬레이터에 `app` 모듈을 실행(Run)합니다.
3. 단위 테스트 실행:
   ```bash
   ./gradlew testDebugUnitTest
   ```

### 3. 안드로이드에서 Google TTS 대체 설정하기
1. 앱을 실행하고 **음성 모델** 탭에서 **Supertonic 3 다국어 (한/영 추천)** 또는 원하는 한국어/영어 모델을 다운로드합니다.
2. **제어판** 탭 상단의 **안드로이드 시스템 TTS 설정 열기** 버튼을 누릅니다.
3. **기본 엔진** 항목에서 **OpenVoice TTS 엔진**을 선택합니다.
4. 제어판에서 화자, 말하기 속도, 음높이(피치), 음량을 조절하고 미리듣기로 확인합니다.
