# QCTap — Google Play 스토어 정식 출시 실전 가이드 (`v1.0.0`, API 36)

최종 확정된 Google Play 출시 브랜드 **`QCTap` (`com.qctap.app`)** `v1.0.0` (`versionCode = 14`, `targetSdk = 36` Android 16 대응, 16KB 페이지 크기 호환) `.aab` 번들을 Play Console에 바로 등록·심사 통과하고 **AdMob + `QCTap Pro` 1회성 영구 인앱결제(`qctap_pro_lifetime`)** 하이브리드 수익화를 시작하기 위한 최종 복붙용 런칭 패키지입니다.

- **확정 패키지명:** `com.qctap.app` *(상표권 보호를 위해 `bose` 미포함)*
- **확정 런처 앱명:** `QCTap`
- **전용 Play/Galaxy 업로드 키스토어:** `C:\Users\Woosik Kim\.android\qctap-play-upload.jks` *(git 외부, 별도 안전 백업 권장)*
- **필요 시 `local.properties` 오버라이드:** `PLAY_APPLICATION_ID` / `PLAY_APP_NAME` 설정으로 코드 수정 없이 재빌드 가능.

### 활성화된 라이브 웹사이트 & 정책 URL (복붙용 — GitHub Pages 활성화 완료)
- **개발자 웹사이트 URL:** `https://soccer8199-code.github.io/bose-control-android/`
- **개인정보처리방침 URL:** `https://soccer8199-code.github.io/bose-control-android/privacy-policy.html`
- **AdMob `app-ads.txt` URL:** `https://soccer8199-code.github.io/bose-control-android/app-ads.txt`

### 준비된 스토어 제출 폴더 & 필수 그래픽 에셋
- **로컬 일괄 제출 폴더:** `release-dist\store-submission\` (`v1.0.0` 최종 파일만 정리)
  - Google Play 업로드용 AAB: `QCTap-v1.0.0-play-release.aab` *(Android 16 `targetSdk=36` + 실 AdMob 운영 ID + Play Billing v7 `qctap_pro_lifetime` 내장, `libandroidx.graphics.path.so` 4개 ABI 전량 ELF `0x4000` 16KB 페이지 정렬 검증 완료)*
  - 삼성 갤럭시 스토어 / Play 정책 검증용 서명 APK: `QCTap-v1.0.0-play-signed.apk` *(`targetSdk=36`, 실 AdMob 운영 ID + Play Billing v7 내장)*
  - 고해상도 앱 아이콘 (`512×512` PNG, 안 D `QC Bold Mark`): `qctap-icon-512.png` (`docs/store-assets/qctap-icon-512.png`)
  - Google Play 그래픽 이미지 (`1024×500` PNG, 배너 2 `One UI 클린 블루`): `qctap-feature-1024x500.png` (`docs/store-assets/qctap-feature-1024x500.png`)
  - 스토어 휴대전화 스크린샷 4장 (`1080×1920` 9:16 RGB PNG): `screenshots/` (`docs/store-assets/screenshots/`)
    - `01-home-light.png` (One UI 라이트 모드 홈 · 버스/지하철 프리셋 · ANC 슬라이더)
    - `02-eq-10band.png` (정밀 10밴드 EQ & 지하철/버스 저주파 커브)
    - `03-home-dark.png` (One UI 다크 모드 홈 & 3-way 테마)
    - `04-home-widget.png` (4×2 올인원 & 4×1 컴팩트 홈 화면 위젯)

### 1분 Play Console `QCTap Pro` 인앱 상품 생성 가이드 (1회성 영구 결제)
> `v1.0.0` 앱은 Google Play Billing Library v7(`com.android.billingclient:billing-ktx:7.1.1`)로 상품 ID **`qctap_pro_lifetime`**을 자동 조회·결제·승인(`acknowledgePurchase`)·구매 복원합니다. (스토어 등록 전에는 `"₩5,900 (스토어 연결 대기)"` 안내가 안전하게 표시됩니다.)

1. **Google Play Console** → `QCTap` 앱 선택 → 좌측 메뉴 **수익 창출(Monetize) > 상품(Products) > 인앱 상품(In-app products)** 이동
   *(최초 1회 `.aab`를 내부 테스트 또는 비공개 테스트 트랙에 업로드하면 인앱 상품 메뉴가 활성화됩니다.)*
2. **상품 만들기(Create product)** 클릭:
   - **상품 ID (Product ID):** `qctap_pro_lifetime` *(정확히 일치 필수, 대소문자 구분)*
   - **이름 (Name):** `QCTap Pro (평생 잠금 해제)` / `QCTap Pro (Lifetime Unlock)`
   - **설명 (Description):** `구독 없이 1회 결제로 광고 영구 제거, 10밴드 정밀 EQ, 홈 화면 위젯(4×2·4×1), 퀵세팅 타일, 무제한 커스텀 프리셋을 평생 잠금 해제합니다.`
   - **가격 (Price):** 추천가 **`₩5,900`** (글로벌 기본가 **`$4.99`**) 설정 후 저장
3. 우측 하단 **활성화(Activate)** 클릭 → 즉시 앱 내 Paywall 버튼에 현지 통화 가격이 실시간 반영됩니다!
   - *(무료 유저는 짧은 보상형 광고 1회 시청으로 24시간 Pro 전체 기능을 체험한 뒤 마음에 들면 1회 결제로 전환할 수 있습니다.)*

### Google AdMob 운영 연동 현황
- **AdMob 앱 (`QCTap`) & 광고 단위 2종(`QCTap_Bottom_Banner`, `QCTap_Rewarded_Hide24h`) 생성 및 `docs/app-ads.txt` 실 게시자 ID(`pub-8216504797843573`) 반영 완료!**
- **결제 프로필 등록 완료 → 구글 계정 확인 진행 중(보통 24시간 내 완료).**
- **스토어 정식 출시 후 AdMob 콘솔(`앱 설정 > 앱 스토어`)에서 Google Play / 갤럭시 스토어 링크를 연결해 주세요.**
- *(주의: 실광고 ID가 들어간 빌드를 테스트할 때 개발자 본인이 자기 광고를 직접 클릭하면 무효 트래픽 정책 위반으로 AdMob 계정이 제한될 수 있으므로 절대 자가 클릭하지 마세요.)*

---

## 1. 스토어 등록정보 최종 복붙 초안 (한국어 + 영문)

### 1.1 앱 제목 (30자 이내)
- **한국어 제목 A (우선 시도):** `QCTap - 보스(Bose) 원탭 컨트롤러` *(23자)*
- **한국어 제목 B (상표권 봇 반려 시 백업):** `QCTap - 빠른 노캔·10밴드 EQ·위젯` *(21자)*
- **영문 제목 A (우선 시도):** `QCTap: Fast Control for Bose` *(28자)*
- **영문 제목 B (상표권 봇 반려 시 백업):** `QCTap: Fast ANC, EQ & Widget` *(28자)*

### 1.2 짧은 설명 (80자 이내, ASO 최적화)
- **한국어 (64자):**
  > 계정·클라우드 없이 로컬 블루투스로 보스(Bose) 헤드폰·이어버드의 노캔(0~10), 10밴드 EQ, 홈 위젯을 원탭 제어하세요.
- **영문 (77자):**
  > Fast local Bluetooth ANC (0-10), 10-band EQ, 1-tap presets & widgets for Bose.

### 1.3 상세 설명 (복붙용 — 최상단 비공식 면책 문구 포함)

#### 한국어 상세 설명
```text
※ 안내: QCTap은 독립 개발자가 제작한 비공식 유틸리티 앱이며, Bose Corporation과 제휴하거나 승인받은 공식 앱이 아닙니다. "Bose" 및 제품명은 각 권리자의 상표이며 호환성 표기를 위해서만 언급됩니다.

계정 로그인도, 클라우드 동기화도 없이.
내 안드로이드 폰·태블릿에서 블루투스로 즉시 제어하는 초경량 원탭 노이즈 캔슬링 & 이퀄라이저 컨트롤러, QCTap.

■ 핵심 기능
1. 정밀 노이즈 캔슬링(ANC) 원탭 제어
- 촉각적 0~10 캡슐 슬라이더로 노이즈 캔슬링 강도를 1단계 단위로 세밀하게 조절
- 구형 모델(QC35/35 II)의 이산 ANR(강함/약함/바람/끔) 자동 대응
- 몰입 오디오(끔/정적/동적), 바람 차단, ActiveSense 원탭 제어

2. 상황별 1탭 프리셋 & 커스텀 CRUD
- 버스·차량(저주파 울림·귀 압박 완화), 지하철(터널 소음·돌풍 완화), 집중, 영화, 카페, 주변 소리, 산책·도보 등 7종 기본 탑재
- 현재 설정 덮어쓰기, 나만의 프리셋 추가·편집·삭제 지원

3. 하이브리드 사운드 EQ (내장 3밴드 + Android 정밀 10밴드)
- 헤드폰 내장 3밴드 EQ (폰·태블릿·PC 모든 연결 기기에서 유지) + 최적 프리셋 7종
- 무루팅 Android 정밀 10밴드 EQ (31Hz~16kHz, 0.5dB 스텝, 클리핑 방지 오토 프리앰프, 0dB 리미터, 라이브 베지어 커브) + 기본 9종(버스 저주파 완화·지하철 포함) & 커스텀 프리셋 무제한 생성

4. 홈 화면 위젯 2종, 퀵세팅 타일 & 3-way 테마
- 4×2 올인원 위젯 & 4×1 컴팩트 위젯: 앱을 열지 않고 바탕화면에서 버스·지하철·집중·주변 1탭 프리셋·ANC 조절
- 시스템 / 라이트 / 다크 3-way 테마 직접 전환 및 상단 퀵패널 타일 지원

5. 광범위한 Bose BMAP 호환 모델
- QC Ultra Headphones (Gen 1 / Gen 2)
- QC Ultra Earbuds (Gen 1 / Gen 2), QC Earbuds II (좌/우/케이스 배터리 표시)
- Ultra Open Earbuds
- QuietComfort Headphones (2023/SC), QC45, NC 700, QC35 / QC35 II 등

■ 프라이버시 우선 & 쾌적한 UX
- 로그인/계정 불필요, 블루투스 명령은 오직 기기 간 로컬로만 통신합니다.
- 강제 전면 광고 없음! 하단 배너만 표시되며, 원할 때 짧은 보상형 광고 1회 시청으로 24시간 배너를 숨길 수 있습니다.
```

#### 영문 상세 설명
```text
Disclaimer: QCTap is an independent, unofficial utility app and is not affiliated with, endorsed by, or sponsored by Bose Corporation. "Bose" and related product names are trademarks of their respective owners and are used solely to indicate compatibility.

Control your compatible Bose headphones and earbuds over local Bluetooth in one tap — no account, no cloud, no bloat.

KEY FEATURES
• Tactile ANC Control: Smooth 0–10 capsule ANC slider, discrete 4-mode ANR for legacy models (High/Low/Wind/Off), Immersive Audio, and Wind Block toggles.
• 1-Tap Situation Presets: 7 curated presets (Bus & Vehicle, Subway, Focus, Cinema, Cafe, Ambient, Walk) with full custom preset creation, editing, and overwrite.
• Hybrid Sound EQ:
  - On-device 3-Band EQ (persists across your phone, tablet, and PC)
  - Precision 10-Band Android EQ (31Hz–16kHz, 0.5 dB steps, automatic anti-clipping preamp, 0 dB limiter, live Bézier curve, 9 built-in profiles including Bus Rumble Relief & Subway + unlimited custom presets)
• Home Screen Widgets, Quick Tile & 3-Way Theme: 4×2 All-in-One and 4×1 Compact Material You widgets, System/Light/Dark theme switcher, and Quick Settings tile — zero ads in widgets.
• Broad Model Support: QC Ultra Headphones (Gen 1/2), QC Ultra Earbuds (Gen 1/2), QC Earbuds II, Ultra Open Earbuds, QuietComfort Headphones (2023/SC), QC45, NC 700, QC35 / QC35 II, and more.
• Fair & Respectful Ads: No forced interstitial popups. Only a subtle bottom banner, with a voluntary 1-tap option to hide ads for 24 hours.
```

---

## 2. Play Console 데이터 보안(Data Safety) 설문 정확한 체크표

| 항목 | 선택 값 | 사유 |
| --- | --- | --- |
| 앱에서 필수 사용자 데이터 유형을 수집하거나 공유하나요? | **예** | Google AdMob SDK가 광고 ID·기기/진단 데이터를 수집 |
| 수집된 데이터가 전송 중에 암호화되나요? | **예** | AdMob/UMP HTTPS TLS 전송 |
| 사용자가 데이터 삭제를 요청할 수 있는 방법을 제공하나요? | **아니요 (계정 미생성 앱)** | 자체 계정/서버 저장 없음 (Android 광고 ID 재설정 안내) |
| **기기 또는 기타 ID** (광고 ID) | **수집 O / 공유 O** | 용도: 광고 또는 마케팅, 분석, 사기 방지 및 보안 |
| **앱 활동** (앱 상호작용 — 광고 클릭/노출) | **수집 O / 공유 O** | 용도: 광고 또는 마케팅, 분석 |
| **대략적인 위치** (IP 기반 AdMob 추정) | **수집 O / 공유 O** | 용도: 광고 또는 마케팅, 사기 방지 |
| **앱 정보 및 성능** (비정상 종료 로그/진단 — AdMob SDK) | **수집 O / 공유 O** | 용도: 분석, 사기 방지 및 보안 |
| **개인정보·금융·건강·오디오·정확한 위치·연락처** | **수집 안 함** | 블루투스 제어는 100% 기기 로컬 처리 |
| **광고 포함 여부 (App Content > Ads)** | **예, 앱에 광고가 포함되어 있습니다** | Google AdMob 배너 + 선택형 보상형 광고 |
| **개인정보처리방침 URL** | GitHub Pages 호스팅 URL | `https://soccer8199-code.github.io/bose-control-android/privacy-policy.html` |

> **GitHub Pages 상태:** `main:/docs` 배포가 이미 활성화되어 있어 위 3개 URL(`index.html`, `privacy-policy.html`, `app-ads.txt`)을 스토어 콘솔에 바로 붙여넣으면 됩니다.

---

## 2.5 삼성 갤럭시 스토어 ($0 무료) 선출시 5분 등록 순서

Google Play 신규 개인 계정 14일 비공개 테스트(12명)를 기다리는 동안, **등록비 $0 무료 · 12명 테스트 불필요**인 삼성 갤럭시 스토어에 먼저 정식 출시해 갤럭시 폴드/탭 사용자에게 배포할 수 있습니다!

1. **Samsung Galaxy Store Seller Portal 접속 & 무료 개인 판매자 가입** (`https://seller.samsungapps.com`, 삼성 계정 로그인 → 등록비 무료)
2. **새 앱 추가 (`Add New Application`) → Android 선택 → 기본 언어(한국어 / English) 설정**
3. **바이너리 업로드 (`Binary` 탭):**
   - `release-dist\store-submission\QCTap-v1.0.0-play-signed.apk` 업로드 (`com.qctap.app`, `versionCode=14`, `targetSdk=36`, 실 AdMob ID + Play Billing v7 내장, `v1+v2+v3` 서명·`zipalign` 검증 완료, `REQUEST_INSTALL_PACKAGES` 0건)
   - 지원 기기: 자동(Android 7.0+ / API 24~36, Z 폴드·갤럭시 탭 포함)
4. **앱 정보 & 그래픽 입력 (`App Information` 탭):**
   - 앱 제목: `QCTap - 보스(Bose) 원탭 컨트롤러` / `QCTap: Fast Control for Bose` (반려 시 제목 B 사용)
   - 설명: 위 1.3절 한국어/영문 상세 설명 복붙
   - 앱 아이콘: `release-dist\store-submission\qctap-icon-512.png` (`512×512`)
   - 스크린샷: `release-dist\store-submission\screenshots\01-home-light.png` ~ `04-home-widget.png` (4장 기본 제공, 실기 캡처 교체 가능)
   - 개인정보처리방침 URL: `https://soccer8199-code.github.io/bose-control-android/privacy-policy.html`
   - 웹사이트 URL: `https://soccer8199-code.github.io/bose-control-android/`
   - 광고 포함 여부: **예** (AdMob 배너 + 선택형 보상형)
5. **심사 제출 (`Submit`):** 보통 **2~5영업일** 내 심사 완료 후 갤럭시 스토어 정식 노출! *(출시 후 AdMob 콘솔에서 스토어 앱 연결 완료)*

---

## 3. 신규 개인 개발자 계정 14일 비공개 테스트(12명) 통과 체크리스트

1. [ ] **Play Console 앱 만들기** → 패키지명 `com.qctap.app` 확인
2. [ ] **앱 서명(Play App Signing)** 활성화 후 첫 업로드를 `QCTap-v1.0.0-play-release.aab` (전용 업로드 키 `qctap-play-upload.jks` 서명, `targetSdk=36`, 실 AdMob ID + Play Billing v7 `qctap_pro_lifetime` 내장)로 진행
3. [ ] **인앱 상품 `qctap_pro_lifetime` (`₩5,900` / `$4.99`) 생성 및 활성화** (위 1분 가이드 참고)
4. [ ] **스토어 등록정보 + 그래픽 에셋 업로드:**
   - 앱 아이콘 `512×512 PNG` (`qctap-icon-512.png`), 그래픽 이미지 `1024×500 PNG` (`qctap-feature-1024x500.png`)
   - 휴대전화 스크린샷 4장 (`screenshots/01-home-light.png` ~ `04-home-widget.png`, `1080×1920` 9:16) 바로 업로드 가능 (선택: 태블릿 7"/10" 실기 캡처 추가)
5. [ ] **비공개 테스트 트랙(Closed Testing)** 생성 → 테스터 이메일 12명 이상(권장 15~20명, 중도 이탈 대비) 등록
6. [ ] **14일 연속 옵트인 유지:** 12명 이상이 옵트인 링크 수락 후 앱 설치, 14일 동안 유지하며 최소 1회 버전 업데이트(`versionCode` +1) 배포 권장
7. [ ] **프로덕션 액세스 신청 설문 작성:** 테스터 피드백 반영 내역(멀티모델 프로브 안정화, 버스·지하철 프리셋 고도화, 위젯 레이아웃 개선 등) 구체적 기술
8. [ ] **스토어 정식 출시 후 AdMob에서 앱-스토어 연결 & `app-ads.txt` 크롤링 검증 확인!**

---

## 4. AdMob 실 ID 교체 후 `.aab` 재빌드 1줄 명령어

`local.properties` (git 추적 제외)에 발급받은 실제 AdMob ID를 추가하세요:

```properties
# local.properties
ADMOB_APP_ID=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
ADMOB_BANNER_ID=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ
ADMOB_REWARDED_ID=ca-app-pub-XXXXXXXXXXXXXXXX/WWWWWWWWWW
```

그다음 Windows PowerShell에서 아래 **1줄 명령어**로 Google Play 업로드용 서명 `.aab`를 즉시 재빌드합니다:

```powershell
$env:JAVA_HOME='C:\Users\Woosik Kim\orca\projects\logi-switch-android\.tools0\jdk17.0.21_1'; $env:GRADLE_USER_HOME='C:\Users\Woosik Kim\.gradle'; .\gradlew.bat :app:bundlePlayRelease
```

생성된 업로드 파일 경로:
- `app\build\outputs\bundle\playRelease\app-play-release.aab`
