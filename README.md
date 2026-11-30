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
- Native ABI targets restricted to arm64-v8a (AArch64) and x86_64 using NDK ABI filters.
- Private userspace root under Context.filesDir, with bin, lib, lib64, usr, etc, home, tmp, var, opt and share directories.
- Optional removable microSD directory grant through Android Storage Access Framework.
- Host command registry for terminal-permit storage|microsd and open-source.
- Isolated userspace package manager under files/opt/packages, with bounded ZIP extraction, path traversal checks, staging and rollback.
- Runtime Activation Layer maps package bin/usr/bin and lib/lib64/usr/lib files into the shared runtime directories using tracked symbolic links. Existing files are never overwritten.
- Third-party license inventory in THIRD_PARTY_NOTICES.md.
- One Dark color palette and terminal-first screen scaffold.
- Extra terminal-key row and session drawer UI.
- Native CMake/JNI scaffold.
- Unit tests for application identity, license catalog, package installation and runtime activation.
- CI builds debug and release APKs, runs unit tests and lint, and uploads APK and report artifacts.

Runtime package installation and activation are library foundations only. They are not yet exposed as shell commands because the PTY and shell process have not been implemented. The package manager does not yet resolve dependencies or configure the dynamic linker's search path automatically.

## Build

Requirements: JDK 17, Android SDK Platform 36, Android NDK 28.2.13676358 and CMake 3.31.6.

    ./gradlew testDebugUnitTest lintDebug assembleDebug

## CI signing

GitHub Actions uses the four optional repository secrets below for release signing:
- ANDROID_KEYSTORE_BASE64
- ANDROID_KEY_ALIAS
- ANDROID_KEYSTORE_PASSWORD
- ANDROID_KEY_PASSWORD

When all four are absent, CI creates a temporary test keystore for that run. Partial configuration fails the job. The temporary key must not be used for distribution.

## Licensing

The application source code is distributed under MIT. Third-party components retain their own licenses and notices. Bundled dependencies must be reviewed and documented individually.
