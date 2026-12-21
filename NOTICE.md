# Third-party components

Pocket Code bundles the following software. License texts are in `licenses/`
unless noted otherwise.

| Component | Use | License |
|---|---|---|
| [Sora Editor](https://github.com/Rosemoe/sora-editor) 0.23.6 | Code editor view, TextMate support | LGPL-2.1 (`licenses/sora-editor-LGPL-2.1.txt`) |
| [VS Code](https://github.com/microsoft/vscode) grammars, language configurations and themes | Syntax highlighting, colors (`app/src/main/assets/textmate`) | MIT (`licenses/vscode-MIT.txt`); individual grammars carry their upstream MIT licenses |
| [Kotlin compiler](https://github.com/JetBrains/kotlin) (kotlin-compiler-embeddable, kotlin-stdlib) | Compiles Kotlin programs on the device | Apache-2.0 |
| [vscode-kotlin](https://github.com/fwcd/vscode-kotlin) grammar | Kotlin syntax highlighting (`tools/extra-languages/kotlin`) | MIT (`licenses/vscode-kotlin-MIT.txt`) |
| [Seti UI](https://github.com/jesseweed/seti-ui) via VS Code's theme-seti | File icon font and mapping (`app/src/main/res/font/seti.ttf`, `app/src/main/assets/seti/`, made by `tools/import_seti_icons.py`) | MIT (`licenses/seti-ui-MIT.txt`) |
| [Codicons](https://github.com/microsoft/vscode-codicons) | Icon font (`app/src/main/res/font/codicon.ttf`) | CC BY 4.0 (`licenses/codicons-CC-BY-4.0.txt`), code MIT |
| [CPython](https://www.python.org/) 3.13, built for Android by [Chaquopy](https://github.com/chaquo/chaquopy) | Python runtime and standard library (downloaded at build time) | PSF License; Chaquopy MIT |
| [TinyCC](https://repo.or.cz/tinycc.git) (`third_party/tinycc`) | C compiler | LGPL-2.1 (`licenses/tinycc-LGPL-2.1.txt`) |
| [QuickJS-ng](https://github.com/quickjs-ng/quickjs) (`third_party/quickjs-ng`) | JavaScript engine | MIT (`licenses/quickjs-ng-MIT.txt`) |
| [Eclipse Compiler for Java (ECJ)](https://www.eclipse.org/jdt/core/) 3.33 | Java compiler | EPL-2.0 |
| [D8/R8](https://r8.googlesource.com/r8) 8.13 | Class file to dex conversion | BSD-3-Clause |
| [Termux terminal-emulator and terminal-view](https://github.com/termux/termux-app) | Terminal panel (`terminal-emulator`, `terminal-view`) | Apache-2.0 (`licenses/termux-terminal-Apache-2.0.txt`) |
| Android NDK bionic headers | C headers shipped for TinyCC (copied at build time) | BSD / Apache-2.0 (AOSP) |
| AndroidX, Jetpack Compose, Kotlin | App framework | Apache-2.0 |
