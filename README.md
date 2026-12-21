# LOA 리모트

PC에서 실행 중인 게임을 안드로이드 폰으로 스트리밍하면서 터치 버튼으로 조작하는 앱입니다.
[Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) 12.2를 수정해 만들었습니다.
Moonlight 및 게임 제작사와는 관계없는 비공식 개인 프로젝트입니다.

## 추가한 기능

- 이동 스틱, 공격, 회피, 아이템 버튼
- 한 칸에 스킬 두 개를 담은 스킬 버튼
- 스킬 버튼 네 개를 QWER와 ASDF 사이에서 한 번에 바꾸는 스위칭 버튼
- 타겟 스킬: 누르면 범위를 띄우고, 드래그로 조준한 뒤 떼면 시전
- 버튼을 빗나간 터치가 게임을 클릭하지 않게 막는 터치 잠금
- 받은 영상에서 잘라 보여주는 실제 스킬 그림
- 버튼 위치와 크기 편집
- 영상에서 마우스 커서 숨기기
- GitHub Releases를 통한 앱 안 업데이트

터치 한 번에 키 하나만 입력하며, 타겟으로 지정한 스킬만 뗄 때 같은 키를 한 번 더 눌러 확정합니다. 자동 반복이나 매크로 기능은 없습니다.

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
