# Terminal

A native Android terminal emulator focused on a clean, keyboard-first command-line experience.

## Project identity

- **Application name:** Terminal
- **Android application ID:** `com.waizusora.terminal`
- **Repository:** [Waizusora/Terminal](https://github.com/Waizusora/Terminal)
- **Primary branch:** `main`
- **Application license:** MIT

## Direction

The application is intended to provide a terminal-first interface rather than a Linux desktop environment.

Planned foundations:

- Kotlin-based Android application and UI.
- Native PTY and process runtime.
- [libvterm](https://github.com/neovim/libvterm) as the terminal emulation engine.
- One Dark visual theme across the terminal and session UI.
- Independent terminal sessions with a swipe-accessible session drawer.
- Zsh with Oh My Zsh as the interactive shell environment.
- uutils as a source of portable command-line utilities, subject to Android compatibility work.

## Interface principles

- Keep the terminal as the primary full-screen surface.
- Avoid persistent app bars, dashboards, and decorative text.
- Use the One Dark palette consistently.
- Provide a compact extra-key row for terminal keys commonly missing from Android keyboards.
- Open the session drawer with a left-edge swipe.
- Place the add-session control at the top center.
- Name sessions `Terminal 1`, `Terminal 2`, and so on; provide a close control for each session.

## Development status

This repository is being initialized. The items above describe project direction and planned work; they are not claims that those features are already implemented.

## Licensing

The application source code in this repository is distributed under the MIT License. Third-party components retain their own licenses and notices. Bundled dependencies must be reviewed and documented individually; the application's MIT license does not relicense third-party code.
