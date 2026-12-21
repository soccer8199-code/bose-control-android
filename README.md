# BoseControl Android (`v0.3.1`)

**Bose QuietComfort Ultra Headphones (2nd Gen, QC Ultra 2 HP / `wolverine`, PID `0x4082`)**를 공식 보스 앱·계정·클라우드 없이 로컬 블루투스(BMAP)로 직접 제어하는 개인용 안드로이드 컨트롤러 앱입니다.

## 주요 기능

- **이중 전송 계층 (RFCOMM + BLE GATT 자동 전환 / 수동 선택)**
  - `LinkPolicy` (`AUTO` 기본 / `CLASSIC_ONLY` / `LE_ONLY`)
  - Classic BT 오디오가 현재 기기에 연결된 경우 RFCOMM(Ch 2 리플렉션 → Bose UUID → SPP) 우선, 타 기기(PC 등)에서 재생 중이거나 RFCOMM 실패 시 BLE GATT(`0000febe`, Secure RWN 우선, MTU 247, 세그먼테이션/재조립)로 자동 폴백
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
./gradlew :bmap:test :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

> 릴리즈 서명 키스토어 설정은 git 외부(`~/.android/bose-control-signing.properties` 또는 `BOSE_SIGNING_PROPS` 환경 변수)에서 로드하며, 레포지토리에는 키스토어나 비밀번호를 포함하지 않습니다.
