# Optional Debian rootfs profile

Profile: Debian 12 bookworm-slim, debuerreotype build 20261218 / 0.18.
These are the single gzip rootfs layers used by Docker Official Images, not a
Docker daemon, virtual machine, Termux bootstrap or a downloaded installer.
Bookworm/glibc 2.36 is selected as a conservative initial compatibility baseline,
not as the newest Debian release. Packages/development tools remain installable.

Upstream: https://github.com/debuerreotype/docker-debian-artifacts
Official-image mapping: https://github.com/docker-library/official-images/blob/master/library/debian
The mapping retrieved during this stage lists the two commits below for
`bookworm-20261218-slim`. Rootfs URLs use immutable commits, never moving branches.

| Android ABI | Debian arch | Commit | SHA-256 of `bookworm/slim/oci/blobs/rootfs.tar.gz` | Bytes |
| --- | --- | --- | --- | --- |
| arm64-v8a | arm64 | c6456e3451089a15330de6fa33c75d47fa1ef247 | e8aec582d9747d2837a39db4c7b4a443b1e28562159b1ad600f6237f25b83900 | 28154115 |
| x86_64 | amd64 | 487d9833dca11a746bb161bf9c7d7277a17c41b3 | 4f533ded413922a274cb1da49863b31e97ccade8007d1238b7644a7534bc3200 | 28253783 |

Download prefix: `https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/`.
Complete URLs are in `RootfsCatalog.java`. Digests/sizes are from pinned OCI
image manifests; Android downloaded, hashed and extracted both architectures.
Only x86_64 programs have been executed. ARM64/Honor remain unverified at runtime.

Pinned upstream package manifests, os-release, apt sources/snapshot references,
OCI manifests and debuerreotype version are retained under
`debian-bookworm-20261218/{amd64,arm64}`. These are metadata, not a redistributed
rootfs. The Debian packages have their own licenses, copyright notices and
corresponding-source obligations; the repository's build-script license does
not replace those. Package notices remain in `/usr/share/doc/*/copyright` in the
downloaded rootfs. Debian source packages are available from Debian mirrors and
the snapshot references included here (enable matching deb-src when needed).
No distribution or package archive is embedded in the APK/source ZIP.

Trust limit: SHA-256 pins bytes fetched over HTTPS and agrees with the pinned
upstream OCI manifest. This is NOT an independent GPG/Sigstore verification of
the rootfs or an audit of the upstream build. Do not present it as one. Guest apt
uses the Debian archive keyring to verify signed repository metadata and package
hashes; tests never enabled unauthenticated packages, disabled validity checks,
or disabled TLS certificate verification.

Preparation: bounded safe tar.gz extraction, absolute symlinks rewritten into
the rootfs, archive hardlinks materialized as bounded copies, no special devices
or setuid privilege. Shell/env/release/native ELF architecture checked before
atomic publication. Extraction does not execute programs. On explicit launch,
PRoot runs /usr/bin/env -i and /bin/sh -i; /dev, /proc and projects are bound.
`--link2symlink` emulates runtime hardlinks required by dpkg under Android SELinux.
These adaptations are compatibility measures, NOT security isolation.

Default rootfs has no OpenCode, curl or CA bundle installed by MOTE. The optional
network integration test installed ca-certificates/curl from signed Debian repos
in disposable cache only, then removed that test fixture. Guest DNS is a snapshot
of the Android active network, without a public-resolver fallback; it does not
implement Android Private DNS or guarantee VPN policy equivalence. No model
providers, API keys, root, privileged mounts or phone tests were used.
