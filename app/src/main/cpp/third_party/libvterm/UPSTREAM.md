# libvterm upstream provenance

- Project: libvterm by Paul "LeoNerd" Evans.
- Official project page: https://www.leonerd.org.uk/code/libvterm/
- Primary upstream VCS: Bazaar branch documented by the upstream project at http://bazaar.leonerd.org.uk/c/libvterm/.
- Upstream release baseline: 0.3.3.
- License: MIT; the upstream LICENSE file is preserved alongside the vendored source.
- Import method: source files were taken from the `mirror` branch of the archived `neovim/libvterm` repository. The repository README explicitly identifies this branch as an exact mirror of upstream.
- Mirror repository: https://github.com/neovim/libvterm
- Mirror snapshot commit: `dfc4c5e5b3dd99247dc95031a8f40087f181dea5`.
- Mirror commit URL: https://github.com/neovim/libvterm/commit/dfc4c5e5b3dd99247dc95031a8f40087f181dea5

## Local policy

Vendored upstream files are kept unmodified. Terminal-specific features must be implemented in separate C17 or C++20 modules wherever possible. Any unavoidable upstream patch must be recorded as a minimal patch with rationale and tests. Do not silently replace upstream code with Neovim-specific changes.

## Update procedure

1. Verify a new upstream release or source snapshot from the official project.
2. Compare it with this imported snapshot, including public headers and generated tables.
3. Review API/ABI and behavior changes.
4. Run upstream and Terminal regression tests on Android AArch64 and x86_64.
5. Update this file with the new source revision and preserve the upstream license.
