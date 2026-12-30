# Native runtime source inputs

Original source archives are included, not downloaded by the build. Every build
checks SHA-256 before extracting into `build/runtime/sources`. No Termux APK,
bootstrap, remote installer or precompiled PRoot is used. The Android fork of
PRoot is from the Termux project; this is not a claim of independent authorship.

| Input | Upstream | SHA-256 of vendored archive |
| --- | --- | --- |
| `proot.tar.gz` | https://codeload.github.com/termux/proot/tar.gz/2977dee280e8f58643c53b3eb3d93fdf98a668e8 | `d6c52a2301069ff40546ed061f55d5a8c5a434aeb92e8a11e695a2464572abc0` |
| `talloc.tar.gz` | https://www.samba.org/ftp/talloc/talloc-2.4.3.tar.gz | `dc46c40b9f46bb34dd97fe41f548b0e8b247b77a918576733c528e83abd854dd` |
| `libandroid-shmem.tar.gz` | https://codeload.github.com/termux/libandroid-shmem/tar.gz/refs/tags/v0.7 | `1e5ff8459bc0a8c229dd8a94b27d119987e09ef3414331c2b5ebfff20b98e867` |

## Licenses and corresponding source

PRoot is GPL-2.0-or-later (see source headers and `COPYING`). talloc is
LGPL-3.0-or-later (`talloc.c` and `LICENSE`). libandroid-shmem is BSD-3-Clause
(`LICENSE`). The combined PRoot/talloc executable is distributed under GPLv3,
with original copyright notices and library rights preserved. Full license
texts are in APK `assets/licenses`, together with the already included GPLv3.
All original archives, build scripts, local adaptations and application sources
accompany the APK in the source ZIP. No toolchain binaries or signing key are
included. Users can modify and rebuild these debug binaries/APK with their own
key; changing the key requires uninstall/reinstall (export projects first).

## Build and local adaptations

`python tools/build_runtime.py` uses pinned NDK r27c / 27.2.12479018 on Windows.
`tools/build.py` builds and packages it automatically for ARM64 and x86_64.
It compiles upstream's explicit PRoot object list, checks compilation/linking
of upstream process_vm and seccomp probes, and links talloc and android-shmem
into PRoot. There is no dependency on a Termux prefix or shared library package.

- The talloc configure portability wrapper is replaced by a generated, explicit
  Bionic API26 header. talloc implementation is unchanged; getauxval-based
  initialization remains enabled.
- android-shmem's keyed metadata uses bounded `TMPDIR` paths instead of global
  `/tmp`. Symlink creation errors other than EEXIST return instead of looping
  forever. The exact source transformations live in `tools/build_runtime.py`.
- PRoot itself is unchanged. External native 64-bit loader is selected through
  `PROOT_LOADER`; no embedded loader or 32-bit loader is built. Native 32-bit
  and cross-architecture execution are NOT supported by this initial build.
- Packaged executables are named `libproot.so` and `libproot-loader.so` so Android
  extracts them into `nativeLibraryDir`. These are executables, not JNI libraries;
  do not call System.loadLibrary on them. Loader is static/freestanding;
  PRoot uses the Android linker. ELF LOAD alignment is at least 16 KiB.
- Compiler uses O2, no debug paths, PIE for PRoot, RELRO/NOW, non-executable stack,
  and stack protection for the hosted code (not the freestanding loader).
- ARM64's pokedata-workaround offset is generated from loader symbols, matching
  upstream `loader-info.awk`. Build report records hashes and sizes.

This is a repeatable source-pinned recipe; two consecutive local runtime builds
are compared during validation. It is not a claim of independent reproducibility
across arbitrary hosts or of an upstream signature audit. Upstream compiler
warnings remain (deprecated talloc APIs/mktemp and port_switch array-size use);
they are not silently suppressed. No rootfs or OpenCode binary is included.

PRoot is a compatibility layer, not a security sandbox. SYSV IPC code is compiled
but its complete feature set has not yet been exercised. Package-manager,
glibc-distribution, network and OpenCode compatibility need separate tests.
