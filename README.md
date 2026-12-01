# Terminal

A native Android terminal emulator with an isolated userspace and a lightweight package manager.

## Project identity

- Application: Terminal
- Android application ID: com.waizusora.terminal
- Repository: https://github.com/Waizusora/Terminal
- Primary branch: main
- Application source license: MIT

## Supported runtime

- Android ABIs: arm64-v8a (AArch64) and x86_64 only.
- Private userspace root: `Context.filesDir`.
- Standard directories: `bin`, `lib`, `lib64`, `usr`, `etc`, `home`, `tmp`, `var`, `opt`, and `share`.
- Native shell process attached through a POSIX PTY.
- Shell selection: `files/bin/zsh` when present; otherwise Android `/system/bin/sh`.
- Shell environment exports `PREFIX`, `HOME`, `TMPDIR`, `TERM`, and a userspace-first `PATH`.
- Multiple independent terminal sessions, each with its own PTY process.
- One Dark interface and an on-screen row for terminal control keys.

PTY output is parsed by a vendored upstream libvterm 0.3.3 screen instance per session. The Android Canvas renderer draws terminal cells with foreground/background colors, bold, italic, underline, strike-through, wide-cell spacing, and libvterm-controlled cursor visibility, blink mode, and block/underline/bar cursor shapes using the One Dark palette for default colors. Each session keeps its own screen grid and resizes with the view. The native scrollback ring retains up to 2,000 completed primary-screen lines per emulator, preserves libvterm cell data for resize backfill, and exposes a chronological text snapshot through the Kotlin emulator API. A downward swipe on the terminal opens a scrollable history panel; its LIVE control returns to the active screen. Full combining-mark shaping in the Android Canvas renderer is not implemented yet. Android IME text is forwarded incrementally to the PTY, with suffix backspace and host-side buffering for `ta`, `terminal-permit`, and `open-source` commands. IME composing text is held until committed. Extra-key Ctrl/Alt modifiers and physical keyboard Ctrl/Alt combinations are encoded by a session-local input encoder. Physical Escape, Tab, arrows, Home/End, and Page Up/Down are routed to the PTY, including xterm-style modified navigation sequences. Physical dead-key composition remains delegated to Android. Switching or creating a session clears the shared command-entry buffer.

## Native terminal engine

- **libvterm:** upstream 0.3.3 source is vendored under `app/src/main/cpp/third_party/libvterm`; no FetchContent or build-time network fetch is required.
- **C language policy:** vendored libvterm is compiled as C99 to preserve its upstream language baseline. Terminal-owned C17 adapters handle terminal properties and other platform-facing extensions without patching upstream code.
- **C++ language policy:** the JNI/native runtime and bounded scrollback ring use C++20.
- **Provenance:** see `app/src/main/cpp/third_party/libvterm/UPSTREAM.md` for source origin, imported mirror snapshot, license, and update policy.

## TA package manager

The `.ta` format is gzip-compressed POSIX/PAX TAR with:

- `+MANIFEST`: UTF-8 key/value package metadata.
- `+CHECKSUMS`: sorted SHA-256 checksums for every payload file.
- `data/`: package payload rooted at the userspace prefix.

The reader validates package identity, SemVer, architecture, dependencies, conflicts, archive paths, entry types, payload size limits, and SHA-256 checksums before promotion. Installation uses a staging directory and rollback-safe promotion. Format 1 does not run package scripts and rejects links and special files.

Commands are routed to the Android host from the terminal input:

    ta install ./package.ta
    ta list
    ta info package-id
    ta activate package-id
    ta deactivate package-id
    ta remove package-id

A successful install attempts to activate the package. Activation creates tracked symbolic links for executable and shared-library directories; it never overwrites an existing runtime path. Dependencies are activated in dependency order. Removing or deactivating a package is refused when active or installed dependents require it.

## Android storage

The private userspace is stored under `Context.filesDir`. Removable storage selection uses Android's Storage Access Framework and persists the granted tree URI. SAF access is document-provider access; it is not a direct POSIX mount into the shell filesystem.

## Technology

- Kotlin and Android native Views.
- C17 for new Terminal-owned C modules.
- C++20, Android NDK, CMake, and JNI.
- POSIX PTY process backend.
- Apache Commons Compress for TAR/PAX archive parsing (Apache-2.0).
- libvterm 0.3.3 (MIT), vendored from the upstream source mirror; see its provenance record.
- Zsh, Oh My Zsh, and uutils are optional/future userspace components, not bundled by this app yet.

## Build

Requirements: JDK 17, Android SDK Platform 36, Android NDK 28.2.13676358 and CMake 3.31.6.

    ./gradlew testDebugUnitTest lintDebug assembleDebug

CI runs unit tests, lint, Debug and Release builds, and uploads APK and report artifacts.

## CI signing

GitHub Actions uses these optional repository secrets for release signing:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_PASSWORD`

When all four are absent, CI creates a temporary test keystore for that run. Partial configuration fails the job. The temporary key must not be used for distribution.

## Licensing

The application source code is distributed under MIT. Third-party components retain their own licenses and notices. Bundled dependencies must be reviewed and documented individually.
