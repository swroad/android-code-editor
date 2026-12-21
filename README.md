# Pocket Code

안드로이드 휴대폰에서 쓰는 VS Code 스타일 코드 에디터예요. **C, Java, Kotlin, Python, JavaScript** 프로그램을 앱 안에서 바로 실행할 수 있고, **HTML/CSS**는 편집과 미리보기를 지원해요. Termux 같은 앱을 따로 설치하거나 설정할 필요가 없어요.

## 지금 되는 것 (0.1.0)

| 영역 | 내용 |
|---|---|
| 화면 | VS Code와 같은 구성: 탐색기, 편집기 탭, 터미널, 파란 상태 표시줄. **휴대폰**은 편집기와 터미널을 한 번에 하나씩 크게 보여 주고 아래쪽 `편집기 / 터미널` 탭으로 오가요(실행하면 터미널로, 파일을 고르면 편집기로 자동 전환). **태블릿**처럼 큰 화면은 둘을 함께 나눠 보여 주고, 가로로 넓으면 터미널이 오른쪽에 와요. 설정 → 화면에서 "항상 전환 / 항상 분할"로 바꿀 수 있어요. 큰 화면에서는 왼쪽 활동 막대와 사이드바가 항상 보이고, 휴대폰에서는 탐색기가 서랍처럼 열려요. |
| 테마 | VS Code 기본 테마 6종(Dark Modern, Dark+, Dark 2026, Light Modern, Light+, Light 2026)을 VS Code 파일 그대로 써요. 문법 색칠도 VS Code의 TextMate 문법 파일을 그대로 써서 똑같이 보여요. 아이콘은 VS Code의 Codicons, 파일 아이콘은 VS Code 기본 파일 아이콘 테마(Seti)예요. |
| 편집 | 줄 번호, 현재 줄 강조, 자동 들여쓰기(Python `if x:` 같은 줄 끝 `:`, C/Java/JS의 `{`, HTML 태그 다음 줄을 한 칸 더, `return`·`pass` 다음은 한 칸 덜), VS Code 같은 **미니맵**(오른쪽 위 코드 전체 축소 보기, 끌어서 이동), 괄호와 따옴표 자동 닫기(닫는 괄호 위로 덮어 쓰기, 빈 괄호 한 번에 지우기), 들여쓰기 안에서 지우기 한 번에 한 단계씩, 짝 괄호 표시(VS Code처럼 글자 뒤 상자), 주석은 회색(설정에서 테마 원래 색으로), 블록 첫 줄 고정(VS Code의 sticky scroll)은 기본으로 꺼져 있어요(설정에서 켜기), 스크롤은 손을 뗄 때까지 처음 정한 방향(세로/가로)만 움직여요, 간단한 자동 완성, 찾기/바꾸기(대소문자·단어·정규식), 줄로 이동, 실행 취소/다시 실행, 두 손가락 확대, 키보드 위 기호 줄, **볼륨 버튼으로 커서 이동**(− 앞으로, + 뒤로, 설정에서 끄거나 방향 반대로) |
| 파일 | 기기의 파일과 폴더를 열고 **원래 파일에 바로 저장**(입력 후 1초 자동 저장, 끌 수 있음). 새 파일·폴더, 이름 바꾸기, **잘라내기·복사·붙여넣기·다른 폴더로 이동**(탐색기에서 길게 누르기), 삭제, 최근 항목, 다른 앱에서 "Pocket Code로 열기". 앱에서 만들거나 옮긴 파일은 바로 다른 파일 앱과 PC(USB 연결)에도 보여요. UTF-8, CP949(한국어 윈도우), CRLF 줄바꿈을 원래대로 유지해요. |
| 실행 | ▶ 버튼이나 F5로 실행하면 터미널 패널에 결과가 나와요. `input()`, `scanf`, `Scanner`, `prompt()` 입력은 터미널을 눌러 직접 치거나 입력 칸(한글 입력이 잘 돼요)으로 보내요. ■ 버튼이나 `^C`로 멈춰요. |
| 터미널 | 실행 터미널과 셸 터미널(`/system/bin/sh`, 안에서 `python`, `pip`, `tcc`, `qjs` 명령 사용)을 탭으로 오가요. 휴대폰에서 터미널 화면으로 넘어가면 위쪽 탭 줄에 파일 대신 열린 터미널들이 나와요. ANSI 색을 지원해요. |
| 패키지 | **pip**이 들어 있어요. 셸에서 `pip install requests`처럼 쓰거나, VS Code 확장 화면처럼 생긴 **Python 패키지** 화면(⋯ 메뉴 → "Python 패키지 (pip)...")에서 이름으로 찾고, 추천 목록에서 고르고, 설치·업데이트·제거해요. 설치한 패키지는 앱을 업데이트해도 남아요. C 코드가 든 패키지(numpy 등)는 휴대폰에서 컴파일할 수 없어서, 안드로이드용으로 미리 빌드된 Chaquopy 저장소에 있는 것만 설치돼요. |

## 언어별 실행 방식

| 언어 | 엔진 | 방식 |
|---|---|---|
| Python | CPython 3.13 (Chaquopy 프로젝트의 안드로이드 빌드) | 표준 라이브러리 전체(sqlite3, ssl, json 등). 별도 프로세스로 실행돼서 Ctrl+C, `sys.exit()`가 PC와 똑같이 동작해요. |
| C | TinyCC 0.9.28 | 파일을 메모리에서 컴파일하고 바로 실행해요(`tcc -run`). 안드로이드 표준 C 라이브러리(bionic) 헤더가 들어 있어요. 잘못된 메모리 접근 같은 오류는 줄 번호와 함께 알려 줘요. |
| Java | ECJ(Eclipse 컴파일러) + D8 | Java 17 문법(record, switch 식, 텍스트 블록, var, 람다, 스트림). 같은 폴더의 다른 `.java` 파일도 함께 컴파일해요. 프로그램은 별도 프로세스에서 돌아서 `System.exit()`나 오류가 에디터를 멈추게 하지 않아요. |
| Kotlin | 공식 Kotlin 컴파일러 2.2 (kotlin-compiler-embeddable) + D8 | 휴대폰 안에서 컴파일해요. `fun main()`, `readln()`, 데이터 클래스, 컬렉션과 람다 등 표준 라이브러리를 써요. 같은 폴더의 다른 `.kt` 파일도 함께 컴파일해요. 첫 컴파일은 컴파일러를 불러오느라 오래 걸리고(수십 초), 그 뒤로는 빨라져요. `.kts` 스크립트는 아직 실행할 수 없어요. |
| JavaScript | QuickJS-ng | 최신 JavaScript(ES2023+). 입력은 `prompt()` 또는 `input()`, 파일·OS 기능은 `std`, `os` 객체로 써요. Node.js 전용 모듈(`require('fs')` 등)은 아직 없어요. |
| HTML/CSS | WebView | ▶ 버튼이 미리보기 화면을 열어요. 같은 폴더의 CSS, JS, 이미지도 불러와요. |

## 설치

**가장 쉬운 방법:** 휴대폰 브라우저에서 이 저장소의 **Releases** → `dev-latest`(최신 개발 빌드)를 열고 `pocket-code.apk`를 받아 설치해요. 빌드가 성공할 때마다 이 릴리스가 새 APK로 바뀌어요. "출처를 알 수 없는 앱" 설치를 허용해야 할 수 있어요.

다른 방법: **Actions** 탭의 최근 실행 → 아래쪽 **Artifacts**의 `pocket-code-apk`(zip 안에 `app-release.apk`)

모든 빌드가 같은 개발용 키로 서명되기 때문에, 새 버전을 받으면 지우지 않고 그대로 덮어 설치하면 돼요.

### 처음 실행할 때
- 탐색기에 **"기기 파일에 바로 저장하기"** 안내가 나와요. **권한 허용**을 누르고 "모든 파일 접근"을 켜면 기기의 어떤 폴더든 열고 그 자리에서 저장·실행할 수 있어요.
- 처음 실행하면 **파일을 저장할 위치**를 물어봐요. 추천은 `문서(Documents)/PocketCode`이고, "다른 폴더 고르기"로 원하는 곳을 고르면 그 안에 `PocketCode` 폴더가 생겨요. 나중에 설정 → 파일 → "파일 저장 위치"나 탐색기 ⋯ 메뉴에서 바꿀 수 있고, 바꾸면 **기존 파일(예제, workspace, 그 밖의 파일)도 새 위치로 같이 옮겨지고** 열린 탭과 최근 항목도 따라가요.
- 앱의 기본 폴더는 이렇게 생겼어요. 권한을 허용하면 기기의 `문서(Documents)` 안에 있어서 파일 관리자 앱이나 PC에서 바로 열고 고칠 수 있어요.

  ```
  Documents/PocketCode/
      examples/     예제 (hello.py, hello.c, Main.java, hello.js, index.html …)
      workspace/    내 파일 (새 파일은 기본으로 여기에 만들어져요)
  ```
- 권한을 허용하지 않으면 같은 구조의 폴더가 앱 안에 만들어져요(다른 앱에서는 안 보여요). 나중에 권한을 허용하면 그 안의 파일이 `Documents/PocketCode`로 자동으로 옮겨져요. 예전 버전의 앱 내부 `workspace` 폴더와 `Documents/PocketCode` 바로 아래의 예제도 이 구조로 옮겨져요.
- 권한 없이 "파일 열기"(안드로이드 파일 선택기)로 연 파일은 복사본으로 실행하기 때문에, 같은 폴더의 다른 파일을 읽는 프로그램은 제대로 안 될 수 있어요.
- Python, C는 처음 실행할 때 한 번 준비 과정(몇 초)이 있어요.

## 단축키 (블루투스 키보드)

| 키 | 동작 |
|---|---|
| F5 | 실행 |
| Ctrl+S / Ctrl+Shift+S | 저장 / 다른 이름으로 저장 |
| Ctrl+N, Ctrl+O | 새 파일, 파일 열기 |
| Ctrl+F, Ctrl+H, Ctrl+G | 찾기, 바꾸기, 줄로 이동 |
| Ctrl+W, Ctrl+Tab | 탭 닫기, 다음 탭 |
| Ctrl+B, Ctrl+\` | 탐색기, 터미널 열기/닫기 |
| Ctrl+= / Ctrl+- | 글꼴 크게 / 작게 |

## 프로젝트 구조

```
app/                       안드로이드 앱 (Kotlin, Jetpack Compose)
  src/main/java/app/pocketcode/
    ui/                    화면: 탭 줄, 탐색기, 편집기, 터미널 패널, 상태 표시줄, 대화상자
    editor/                문서 모델, 언어 정의, Sora Editor + TextMate 설정
    files/                 실제 경로와 SAF 문서를 같은 방식으로 다루는 파일 작업
    run/                   런타임 설치, 실행 컨트롤러, 자바 컴파일러/실행 서비스
  src/main/cpp/            네이티브: TinyCC, QuickJS, Python 실행 파일, pty JNI
  src/main/assets/         VS Code 문법·테마, 예제 파일, JS 보조 스크립트
  src/androidTest/         에뮬레이터에서 각 언어를 실제로 실행해 보는 테스트
terminal-emulator/         Termux 터미널 에뮬레이터 (Apache-2.0, 수정 내용은 MODIFICATIONS.md)
terminal-view/             Termux 터미널 뷰 (Apache-2.0)
third_party/tinycc/        TinyCC 소스
third_party/quickjs-ng/    QuickJS-ng 소스
tools/                     VS Code 문법·테마를 가져오는 스크립트
```

### 실행 파일을 넣는 방법
안드로이드 10부터 앱은 자기 데이터 폴더의 파일을 실행할 수 없어요. 그래서 `python`, `tcc`, `qjs`를 `libpocket_*.so`라는 이름으로 APK에 넣어요. 그러면 안드로이드가 설치할 때 실행이 허용되는 `nativeLibraryDir`에 풀어 줘요. 표준 라이브러리나 헤더 같은 데이터 파일만 처음 실행할 때 앱 폴더에 풀어요.

## 직접 빌드하기

- Android Studio 최신 버전으로 이 폴더를 열면 돼요. 필요한 것: JDK 17 이상, Android SDK 36, NDK `29.0.14206865`, CMake `3.31.6`.
- 명령줄: `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`
- 에뮬레이터 테스트: `./gradlew connectedDebugAndroidTest`
- Python 런타임은 빌드할 때 Maven Central의 `com.chaquo.python:target`에서 받아요.

## 다음에 할 일 (같이 정해요)
- 명령 팔레트, 여러 파일 검색, 분할 편집기
- 언어별 자동 완성·오류 표시(LSP)
- `pip install`, Node.js 호환 모듈
- C++ 지원, 프로그램 실행 인자 입력
- 서명된 정식 배포

## 라이선스
제3자 구성 요소와 라이선스는 [NOTICE.md](NOTICE.md)에 있어요.
