# Terminal

A native Android terminal emulator focused on a clean, keyboard-first command-line experience.

## Project identity

- Application: Terminal
- Android application ID: com.waizusora.terminal
- Repository: https://github.com/Waizusora/Terminal
- Primary branch: main
- Application source license: MIT

## Technology

- Kotlin with Android Gradle Plugin built-in Kotlin support.
- Android native Views and Canvas for the initial interface.
- C++20, Android NDK and CMake for native components.
- JNI boundary between Kotlin and native code.
- libvterm is the planned terminal emulation engine.
- Zsh, Oh My Zsh and uutils are planned userspace components.

## Current foundation

- Android application module and Gradle Wrapper.
- Native ABI targets restricted to arm64-v8a (AArch64) and x86_64, with ABI-specific APK splits.
- Private userspace root under Context.filesDir, with bin, lib, lib64, usr, etc, home, tmp, var, opt and share directories.
- Optional removable microSD directory grant through Android Storage Access Framework; the persisted tree URI is retained and the card may be unavailable when removed.
- Host command registry for terminal-permit storage|microsd and open-source.
- Isolated userspace package manager foundation under files/opt/packages, with bounded ZIP extraction, path traversal checks, staging and rollback.
- Third-party license inventory in THIRD_PARTY_NOTICES.md.
- One Dark color palette and terminal-first screen scaffold.
- Extra terminal-key row.
- Session drawer opened by swiping from the left edge.
- Session creation, selection and closing UI state.
- Native CMake/JNI scaffold.
- Unit tests for application identity, license catalog and package manager.
- CI builds debug and release APKs, runs unit tests and lint, and uploads APK and report artifacts.

The package manager currently installs isolated package directories under files/opt/packages. It does not yet activate package executables into the shared files/bin or library search paths. That activation layer will be added with the shell and runtime loader integration.

The terminal screen and session list are currently UI scaffolding. A real PTY, shell process, libvterm integration, terminal input/output, scrollback and session persistence have not yet been implemented.

## Build

Requirements:

- JDK 17
- Android SDK Platform 36
- Android NDK 28.2.13676358
- CMake 3.31.6

Build and test:

    ./gradlew testDebugUnitTest lintDebug assembleDebug

The debug APK is written to app/build/outputs/apk/debug/.

## CI signing

GitHub Actions uses the four optional repository secrets below for release signing:

- ANDROID_KEYSTORE_BASE64
- ANDROID_KEY_ALIAS
- ANDROID_KEYSTORE_PASSWORD
- ANDROID_KEY_PASSWORD

When all four are absent, CI creates a temporary test keystore for that run. Partial configuration fails the job. The temporary key is never committed and must not be used for distribution.

## Licensing

The application source code in this repository is distributed under the MIT License. Third-party components retain their own licenses and notices. The Gradle Wrapper scripts and JAR retain their upstream Apache-2.0 licensing. Bundled dependencies must be reviewed and documented individually.
