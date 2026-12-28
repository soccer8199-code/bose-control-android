# BoseControl / QCTap Android (`v1.0.0`)

**Bose 헤드폰·이어버드 전 모델(QC Ultra 2 HP `0x4082`, QC Ultra 1/2 Earbuds, Ultra Open, QC Headphones 2023/SC, QC45, NC 700, QC35/35 II 등)**을 공식 보스 앱·계정·클라우드 없이 로컬 블루투스(BMAP)로 직접 제어하는 안드로이드 컨트롤러 앱입니다.

## v1.0.0 정식 출시 주요 변경
- **Android 16 (`compileSdk = 36`, `targetSdk = 36`) 완전 대응:** 2026년 Google Play 필수 요건 및 16KB 페이지 크기(네이티브 `.so` 0건)·Edge-to-Edge·`connectedDevice` FGS 준수
- **버스 저주파 재최적화 & 신규 `지하철` 프리셋 (상황별 7종 + 10밴드 EQ 9종):**
  - `버스·차량`: ANC 4단계 · 바람 차단 ON · 3밴드 EQ `-4 / +1 / +1` · 10밴드 `울림 줄이기` (`-7.0, -5.5, -3.5, -1.0, +0.5, +1.0, +1.5, +1.0, +0.5, +0.5`)
  - 신규 `지하철`: ANC 9단계 · 바람 차단 ON · 3밴드 EQ `-1 / +1 / -1` · 10밴드 `지하철` (`-3.0, -2.5, -1.5, 0.0, +0.5, +1.5, +1.0, -1.5, -2.0, -1.0`), 4×2 / 4×1 홈 위젯 상단에 `버스`와 나란히 즉시 배치
- **3단 화면 테마 (`시스템` / `라이트` / `다크`) & 3단 시각 계층 대비 + 자연어 UX 카피 완성**
- **Google Play 스토어 제출 에셋 완비:** 1080×1920 스토어 스크린샷 4장 (`docs/store-assets/screenshots/`), 512×512 아이콘, 1024×500 대표 배너, `QCTap-v1.0.0-play-release.aab`

## 듀얼 Flavor 아키텍처 (`v1.0.0`)

- **`github` flavor (`BoseControl`, `com.bosecontrol`):** 오너 개인 사이드로드용. **항상 `isPro = true` (100% 무료·무광고·잠금 없음)**, 광고/결제 SDK 0%, GitHub Releases 1탭 SHA-256 업데이터(`REQUEST_INSTALL_PACKAGES`), Classic BT RFCOMM Ch.2/8 리플렉션 + UUID SDP + BLE GATT 지원.
- **`play` flavor (`QCTap`, `com.qctap.app`):** Google Play 스토어 정식 출시용. `REQUEST_INSTALL_PACKAGES`·비공개 리플렉션 API 완전 제거(공개 Android SDK API 전용), **Freemium + 1회성 영구 `QCTap Pro` 인앱결제(Google Play Billing Library v7, `qctap_pro_lifetime`) + 24시간 보상형 Pro 체험** + Google AdMob(하단 적응형 배너) & UMP 동의 폼 탑재, 서명된 `.aab` 번들 빌드 및 `docs/` 스토어 등록 패키지 포함.
  - 필요 시 `local.properties`의 `PLAY_APPLICATION_ID` / `PLAY_APP_NAME`으로 오버라이드 가능.
  - 스토어 출시 가이드: [docs/PLAY_STORE_LAUNCH_GUIDE.md](docs/PLAY_STORE_LAUNCH_GUIDE.md) · [docs/privacy-policy.html](docs/privacy-policy.html) · [docs/app-ads.txt](docs/app-ads.txt)

## 주요 기능

- **범용 Bose 멀티모델 프로필 & 자동 Capability 프로브 (`v0.4.0`, `aaronsb/bosectl` 카탈로그 기반)**
  - 9종 데이터 주도 프로필(`qc_ultra2`, `qc_ultra2_earbuds`, `ultra_open`, `qc_prince`, `qc45`, `qc_earbuds`, `nc700`, `qc35`, `generic_bmap`) 자동 감지 + 기기 설정에서 수동 지정 지원
  - 모델별 RFCOMM 채널 우선순위(Ch 2 ↔ Ch 8) + Bose UUID / SPP / BLE GATT 자동 폴백
  - 프로토콜 방언 자동 라우팅: `[31.10]` AudioSettings(0~10), `[1.5]` CNC 반전 스텝(NC 700 ANC 토글 포함), `[1.6]` QC35 이산 ANR(강함/약함/바람/끔), `[0.1]` / NC700 `[9.2]` 초기화 시퀀스, 이어버드 다중 컴포넌트 배터리(L/R/케이스) 파싱
  - 기기 카테고리별 커스텀 실루엣(오버이어 헤드폰 / 인이어 이어버드 / 오픈이어 클립) 및 Capability 기반 UI·위젯·프리셋 자동 적응
- **이중 전송 계층 (RFCOMM + BLE GATT 자동 전환 / 수동 선택)**
  - `LinkPolicy` (`AUTO` 기본 / `CLASSIC_ONLY` / `LE_ONLY`)
  - Classic BT 오디오가 현재 기기에 연결된 경우 RFCOMM(프로필 권장 Ch 2/8 리플렉션 → Bose UUID → SPP) 우선, 타 기기(PC 등)에서 재생 중이거나 RFCOMM 실패 시 BLE GATT(`0000febe`, Secure RWN 우선, MTU 247, 세그먼테이션/재조립)로 자동 폴백
- **상황별 1탭 프리셋 6종 + 커스텀 CRUD**
  1. **버스·저주파 완화:** ANC 6 · 바람차단 ON · 몰입 끔 · EQ `-2 / 0 / +1`
  2. **완전 집중:** ANC 10 · 바람차단 OFF · 몰입 끔 · EQ `0 / 0 / 0`
  3. **영화·영상 몰입:** ANC 9 · 바람차단 OFF · 몰입 정적(Still) · EQ `+1 / 0 / +1`
  4. **도보·지하철 이동:** ANC 9 · 바람차단 ON · 몰입 동적(Motion) · EQ `+1 / 0 / 0`
  5. **카페·사무실 대화:** ANC 4 · 바람차단 OFF · 몰입 끔 · EQ `0 / +1 / 0`
  6. **외부 투명 (Aware):** ANC 0 (Aware) · ActiveSense ON(Error 8 시 Aware 안전 폴백) · 몰입 끔 · EQ `0 / 0 / 0`
  - 현재 설정으로 프리셋 덮어쓰기, 편집, 신규 추가, 삭제, 기본값 복원 지원
- **하이브리드 사운드 EQ (헤드폰 3밴드 BMAP + Android 정밀 10밴드 `DynamicsProcessing`):**
  - 헤드폰 내장 3밴드 EQ (`[1.7]`, 모든 기기 영구 유지) + 최적 3밴드 EQ 프리셋 7종
  - Android 9+(API 28+) 무루팅 `DynamicsProcessing` 10밴드 정밀 EQ (`31Hz~16kHz`, `-12~+12dB`, 0.5dB 스텝, 오토 클리핑 방지 프리앰프, 0dB 리미터, 라이브 10포인트 베지어 커브, 기본 8종 + 무제한 커스텀 프리셋 CRUD 및 상황별 프리셋 자동 연동)
- **홈 화면 위젯 2종 + 상단 퀵세팅 타일**
  - **올인원 위젯 (4×2, 4×3+ 자동 확장):** One UI 7 반투명 프로스트 글래스(`26dp` + `1dp` 헤어라인) + Material You v31 동적 컬러, 3×2 아이콘+라벨 스쿼클 프리셋 타일, 끊어짐 없는 일체형 캡슐 ANC(`0~10`) 바(0dp 밀착·우측 노브 하이라이트·낙관적 즉시 갱신), 4×3 이상 확장 시 몰입·바람차단 퀵토글 자동 노출, 위젯 피커 라이브 프리뷰(`previewLayout`) 지원
  - **컴팩트 위젯 (4×1):** 핵심 프리셋 4종 + 넓은 폭 미니 배터리 뱃지 + 동일한 일체형 캡슐 ANC(`0~10`) 바 + 라이브 프리뷰 지원
  - **Quick Settings Tile:** 1탭 즐겨찾기 프리셋 순환 (버스 ↔ 집중 ↔ 투명)
- **삼성 One UI 7 + Material You 미니멀 UI (`v0.2.0` 전면 리디자인):** Android 12+ Material You 동적 컬러, 커스텀 QC Ultra 2 헤드폰 실루엣 히어로 카드, 50dp One UI 캡슐 노캔 슬라이더(햅틱 틱), 라이브 3차 베지어 EQ 커브 비주얼라이저, One UI 스쿼클 프리셋 타일 및 `ModalBottomSheet` 편집기, 폴드8/탭 S9 울트라 2패널 적응형 대시보드, Material You 동적 컬러 홈 화면 위젯(`4×2`·`4×1`)
- **1탭 진단 로거 (v0.1):** 연결 트레이스 + `[0.5]`~`[31.10]` 전체 BMAP 블록 원문 HEX 프로브 + MAC/시리얼 자동 마스킹 + 복사/공유
- **상단 AppBar 1탭 업데이트 버튼 & 자동 체크 배지:** 앱 시작 시 조용히 GitHub Releases 최신 버전을 확인하고 새 버전이 있으면 상단 바에 `NEW vX.Y.Z` 강조 배지 표시, 어느 탭에서나 1탭으로 릴리즈 노트 확인·SHA-256 무결성 검증·APK 다운로드 및 설치 인텐트 실행

## 빌드 방법

```bash
./gradlew :bmap:test :app:testGithubDebugUnitTest :app:testPlayDebugUnitTest
./gradlew :app:assembleGithubRelease   # 개인용 BoseControl 서명 APK
./gradlew :app:bundlePlayRelease       # Google Play 업로드용 QCTap 서명 AAB
./gradlew :app:assemblePlayRelease     # Play 정책 검증용 APK
```

> 릴리즈 서명 키스토어(`~/.android/bose-control-signing.properties`, `~/.android/qctap-play-signing.properties`)와 AdMob 실 ID(`local.properties`)는 git 외부에서 로드하며 레포지토리에는 절대 커밋하지 않습니다.

Python 3로 `python scripts/qa-precheck.py`를 실행하면 현재 Git 상태와 앱 버전, 위 세 테스트 태스크가 이미 생성한 Gradle XML 결과를 한 번에 확인할 수 있습니다. `--require-reports`는 누락, 손상, 실패, 실행된 테스트가 없는 보고서에 종료 코드 1을 반환합니다. Git 또는 버전 조회 오류는 종료 코드 2입니다. 보고서는 이전 빌드에서 남았을 수 있으므로 QA 판정에는 해당 변경에서 실행한 Gradle의 성공 여부도 확인하세요. 실기·승인·배포 검증은 별도로 수행합니다.
