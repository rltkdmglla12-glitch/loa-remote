# LOA 리모트

PC에서 실행 중인 게임을 안드로이드 폰으로 스트리밍하면서 터치 버튼으로 조작하는 앱입니다.
[Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) 12.2를 수정해 만들었습니다.
Moonlight 및 게임 제작사와는 관계없는 비공식 개인 프로젝트입니다.

## 추가한 기능

- 이동 스틱, 공격, 회피, 아이템, 초각성 스킬(Caps), F5 버튼
- 각성기 버튼 하나: 누르면 초각성기(Alt+V), 위로 밀었다 떼면 각성기(V). 한 번 누를 때 키는 한 번만 들어갑니다
- QWER(바깥), ASDF(안쪽) 스킬 버튼 8개, 가운데에 스페이스 이동기 버튼
- 왼쪽 위 메뉴 버튼: 누르면 펼쳐져서 가방(I), 탈것(F3), 카던·에포나(Alt+Q), 지도(M), 겹쳐보기(Tab), 캐릭터(P), 모험가 의뢰(Alt+A), 재련(=), 동료·원정대(Alt+-), 에포나 의뢰(Alt+J), 악보(F2), 비프로스트(Alt+W), 통합거래소(Ctrl+=), 게임 종료(Alt+F4, 두 번 눌러야 실행)를 아이콘 격자로 표시
- 타겟 스킬: 누르면 범위를 띄우고, 드래그로 조준한 뒤 떼면 시전
- 화면 트랙패드(설정에서 켜기): 게임 화면을 끌면 마우스 포인터만 움직이고(끄는 동안 클릭 없음), 한 손가락으로 톡 치면 포인터 자리에 왼쪽 클릭. 스킬은 포인터 쪽으로 나감. 두 손가락으로 톡 치면 포인터 자리에 우클릭
- 방향키 모드: 왼쪽 위 방향키 버튼을 누르면 기본 버튼 대신 방향키(↑↓←→)와 스페이스 버튼이 나옴
- 버튼을 빗나간 터치가 게임을 클릭하지 않게 막는 터치 잠금
- 받은 영상에서 잘라 보여주는 실제 스킬 그림
- 버튼 위치와 크기 편집 (폴드처럼 펼치는 폰은 펼친 화면 배치를 따로 저장)
- 영상에서 마우스 커서 숨기기
- GitHub Releases를 통한 앱 안 업데이트
- 회선이 계속 나쁘면 화질을 낮춰 다시 연결하는 버튼 표시

터치 한 번에 키 하나만 입력하며, 드래그로 조준한 스킬만 뗄 때 같은 키를 한 번 더 눌러 확정합니다. 자동 반복이나 매크로 기능은 없습니다.

## 필요한 것

- PC: [Sunshine](https://github.com/LizardByte/Sunshine), 16:9 화면
- 폰: 안드로이드, arm64

## 빌드

1. JDK 21과 Android SDK, NDK를 설치합니다.
2. `git submodule update --init --recursive`
3. `gradlew assembleNonRootDebug`

추가한 코드는 `app/src/main/java/com/limelight/loa`에 있습니다.

## 라이선스

원작과 같은 GPL-3.0입니다. [LICENSE.txt](LICENSE.txt)를 참고하세요.
원작자: Cameron Gutman, Diego Waxemberg, Aaron Neyer, Andrew Hennessy와 Moonlight 기여자들.
