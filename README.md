# BoseControl Android (`v0.1.0`)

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
- **최적 EQ 프리셋 7종 (ANC/몰입 유지한 채 1탭 변경 + 커스텀 저장/편집/삭제)**
  - 원음 플랫 (`0/0/0`), 밸런스·오디오파일 (`-2/0/+2`), 장시간 클린 (`-1/+1/-1`), 보컬·팟캐스트 (`-2/+3/+1`), 팝·힙합·EDM 펀치 (`+3/-1/+2`), 시네마·대사 (`+3/+2/+1`, 몰입 오디오 사용 시 Treble -1 팁 포함), 버스 저주파 컷 (`-3/0/+1`)
- **홈 화면 위젯 2종 + 상단 퀵세팅 타일**
  - **올인원 위젯 (4×2, 리사이즈 가능):** 연결 상태·배터리·새로고침 + 상황별 프리셋 6종 1탭 + `[-]` / 클릭 가능한 11칸 ANC 세그먼트 바(`0~10`) / `[+]` + 몰입/바람차단 퀵토글
  - **컴팩트 위젯 (4×1):** 핵심 프리셋 4종 + `[-]` / 클릭 가능한 11칸 ANC 세그먼트 바 / `[+]`
  - **Quick Settings Tile:** 1탭 즐겨찾기 프리셋 순환 (버스 ↔ 집중 ↔ 투명)
- **반응형 Material 3 UI (다크/라이트):** 갤럭시 Z 폴드8(커버 단일 컬럼 / 펼침 2패널) 및 갤럭시 탭 S9 울트라 대응
- **1탭 진단 로거 (v0.1):** 연결 트레이스 + `[0.5]`~`[31.10]` 전체 BMAP 블록 원문 HEX 프로브 + MAC/시리얼 자동 마스킹 + 복사/공유
- **앱 내 1탭 업데이트 확인:** GitHub Releases 최신 버전 확인 → APK 다운로드 → 패키지 설치 인텐트 실행

## 빌드 방법

```bash
./gradlew :bmap:test :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

> 릴리즈 서명 키스토어 설정은 git 외부(`~/.android/bose-control-signing.properties` 또는 `BOSE_SIGNING_PROPS` 환경 변수)에서 로드하며, 레포지토리에는 키스토어나 비밀번호를 포함하지 않습니다.
