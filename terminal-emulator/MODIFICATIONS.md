# Changes to the vendored Termux terminal-emulator

Source: https://github.com/termux/termux-app/tree/master/terminal-emulator
(commit 8629e632fcb95da272221be327db653fb24befe9), Apache License 2.0.

Pocket Code changes, all in `TerminalSession.java`:

- `ExternalProcess` and a matching constructor, so a session can drive a process
  that runs in another Android process and was handed the slave side of a pty
  (used by the Java runner).
- `ExitMessageFormatter`, so the app can print its own line when a program ends.
- `isExternalProcess()`.
- The waiter thread waits briefly for the reader thread so output printed right
  before a program exits is not lost.

The Gradle build file was rewritten in Kotlin DSL.
