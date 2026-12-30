# Embedded terminal components

Source: https://github.com/termux/termux-app

Pinned tag: `v0.118.0`; commit `6e2689f55295fa444be8ac8592c527c2c5ef3253`.
Only `terminal-emulator`, `terminal-view` and license notices are used. The Termux application,
bootstrap and package repository are not included or required. Native `libtermux.so` is built
from the included C source using Google's Android NDK r27c, API 26, ARM64 and x86_64.

Upstream repository: GPL-3.0-only, with Apache-2.0 exceptions described in LICENSE.md.
Original notices and source headers are preserved. Full license texts are included here
and in APK assets/licenses. Distribute the corresponding Mobile Terminal source archive
alongside this APK; do not describe the combined application as proprietary.

Local changes (2026-12-29):
- Removed three AndroidX RequiresApi annotations; minSdk is already 26.
- Replaced private FileDescriptor reflection and System.exit with public
  ParcelFileDescriptor APIs and separately owned input/output descriptors.
- Fixed mismatched JNI ReleaseStringUTFChars argument (cwd vs cmd).
- Close PTY on setup failure and retry waitpid after EINTR.
- 2026-12-30: allow the reader up to 250 ms to drain final output before the wait thread posts the exit event.

Host JUnit tests are the included upstream tests; the host-only Base64 shim is under
tests/stubs, not packaged in the application. Host tests do not validate Android PTY/JNI.
