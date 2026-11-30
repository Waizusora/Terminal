# Terminal Archive (TA) Package Format

Status: Draft 1
Package manager command: `ta`
Package suffix: `.ta`

## 1. Goals

TA is the native package format for the Terminal Android userspace. It is designed for the app-private prefix, transactional installation, reproducible package metadata, and the supported Android ABIs only: `arm64-v8a` and `x86_64`.

The first implementation is intentionally local-file-first. It must not execute package-provided install scripts.

## 2. Archive encoding

Version 1 uses a POSIX/PAX TAR stream compressed with gzip (RFC 1952). A file named `busybox.ta` is therefore a gzip-compressed TAR archive, not a ZIP archive.

Reasons:
- TAR preserves Unix file modes and directory layout.
- gzip is widely supported and has a permissive zlib license.
- The archive can be inspected with standard tools after decompressing it.
- No native compression library is required by the Android app.

The archive reader must enforce extraction limits, reject absolute paths and traversal, reject duplicate paths, and reject links and special device entries in format version 1. It must not trust archive paths or metadata.

## 3. Required archive layout

```
+MANIFEST
+CHECKSUMS
data/
  bin/
  lib/
  lib64/
  usr/
  etc/
  share/
```

Only `+MANIFEST`, `+CHECKSUMS`, and descendants of `data/` are permitted in version 1. Empty directories may be omitted.

## 4. Manifest

The manifest is UTF-8 text containing one `key=value` pair per line. Keys are unique. Values must not contain newlines. Unknown keys are ignored only when they begin with `x-`; all other unknown keys are rejected.

Required keys:

- `format=1`
- `id`: package identifier, matching `[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}`
- `version`: SemVer 2.0.0
- `arch`: `all`, `aarch64`, or `x86_64`
- `license`: SPDX identifier or `LicenseRef-...`

Optional keys:

- `description`
- `maintainer`
- `depends`: comma-separated package IDs
- `conflicts`: comma-separated package IDs
- `requires.<package-id>`: SemVer constraint for a declared dependency

The package manager must reject an ABI-specific package when its architecture does not match the running Android process ABI. `all` packages are architecture-independent.

## 5. Checksums

`+CHECKSUMS` contains one SHA-256 digest and relative path per payload file:

```
<64 lowercase hexadecimal characters>  data/bin/example
```

Every regular payload file must appear exactly once. Paths must be sorted lexicographically. The installer verifies all checksums before promoting the staging directory. Checksums detect corruption; they do not authenticate the publisher.

Repository metadata and package signatures are a later protocol layer. A future repository index must be signed and bind package filename, size, SHA-256, package ID, version, and architecture.

## 6. Installation semantics

The command interface is:

- `ta install ./name.ta`
- `ta remove <package-id>`
- `ta list`
- `ta info <package-id>`

The install operation must:
1. Parse and validate the manifest before extraction.
2. Resolve installed dependencies and SemVer constraints.
3. Check architecture compatibility and declared conflicts.
4. Extract into a private staging directory under `files/opt/.staging`.
5. Verify file count, expanded size, path safety, and every SHA-256 digest.
6. Write the internal package marker only after validation.
7. Promote atomically, retaining a rollback copy until promotion is confirmed.

No pre-install, post-install, or uninstall script is executed in format version 1. Runtime activation is performed by the host package manager using the existing ownership-tracked activation mechanism.

## 7. Compression and implementation licenses

The preferred initial implementation is Apache Commons Compress for TAR/PAX parsing (Apache License 2.0) with Java's built-in GZIP stream implementation. This avoids introducing a native compressor into the Android app for the first format version.

Zstandard may be evaluated for a future format revision. The reference Zstandard implementation is dual-licensed BSD OR GPLv2; use of its BSD option is permissible when its notices are retained. It should not be required for version 1.

XBPS is a useful design reference, not a required fork. Its source is Simplified BSD 2-Clause and it demonstrates package checksums, dependency handling, package states, and repository signing. The Terminal package database and Android-specific lifecycle remain purpose-built.

## 8. Compatibility policy

The meaning of an existing format version never changes. Incompatible archive or manifest changes require a new `format` value. Readers may support multiple versions, but writers emit only the newest supported version.
