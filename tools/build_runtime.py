"""Build pinned PRoot and its loaders with NDK r27c; no make, Termux APK or installers.

Inputs are vendored source archives (SHA-256 checked before every extraction).
Only generated build/runtime is modified. Does not download or start a guest.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tarfile

ROOT = Path(__file__).resolve().parents[1]
VENDOR = ROOT / 'third_party/runtime'
BUILD = ROOT / 'build/runtime'
NDK = Path(os.environ.get('LOCALAPPDATA', str(Path.home()))) / 'PocketWorkbench/sdk/android-ndk-r27c'
SOURCES = {
    'proot': ('proot-2977dee280e8f58643c53b3eb3d93fdf98a668e8', 'd6c52a2301069ff40546ed061f55d5a8c5a434aeb92e8a11e695a2464572abc0'),
    'talloc': ('talloc-2.4.3', 'dc46c40b9f46bb34dd97fe41f548b0e8b247b77a918576733c528e83abd854dd'),
    'libandroid-shmem': ('libandroid-shmem-0.7', '1e5ff8459bc0a8c229dd8a94b27d119987e09ef3414331c2b5ebfff20b98e867'),
}


def run(args, cwd):
    subprocess.run([str(x) for x in args], cwd=cwd, check=True)


def build(ndk=NDK):
    ndk = Path(ndk)
    if '27.2.12479018' not in (ndk / 'source.properties').read_text():
        raise RuntimeError('Runtime build requires pinned NDK r27c (27.2.12479018)')
    tool = ndk / 'toolchains/llvm/prebuilt/windows-x86_64/bin'
    BUILD.mkdir(parents=True, exist_ok=True)
    source = BUILD / 'sources'
    source.mkdir(exist_ok=True)
    for name, (directory, digest) in SOURCES.items():
        archive = VENDOR / (name + '.tar.gz')
        if hashlib.sha256(archive.read_bytes()).hexdigest() != digest:
            raise RuntimeError('Source checksum mismatch: ' + name)
        with tarfile.open(archive) as tar:
            tar.extractall(source, filter='data')
    proot = source / SOURCES['proot'][0] / 'src'
    talloc = source / SOURCES['talloc'][0]
    shmem = source / SOURCES['libandroid-shmem'][0]
    # Android has no global writable /tmp. Keep keyed shared-memory metadata
    # inside the explicitly supplied private TMPDIR and fail on path errors.
    shmem_text = (shmem / 'shmem.c').read_text()
    shmem_text = shmem_text.replace('#define ASHV_KEY_SYMLINK_PATH _PATH_TMP "ashv_key_%d"',
        '#define ASHV_KEY_SYMLINK_PATH "%s/ashv_key_%d"')
    shmem_text = shmem_text.replace('sprintf(symlink_path, ASHV_KEY_SYMLINK_PATH, key);', '''const char *tmp = getenv("TMPDIR");
        if (!tmp || snprintf(symlink_path, sizeof(symlink_path), ASHV_KEY_SYMLINK_PATH, tmp, key) >= sizeof(symlink_path)) {
            pthread_mutex_unlock(&mutex); errno = ENAMETOOLONG; return -1;
        }''')
    shmem_text = shmem_text.replace('if (symlink(num_buffer, symlink_path) == 0) break;', '''if (symlink(num_buffer, symlink_path) == 0) break;
            if (errno != EEXIST) { pthread_mutex_unlock(&mutex); return -1; }''')
    (shmem / 'shmem.c').write_text(shmem_text)
    # Match upstream's explicit object list, not every experimental .c file.
    make = (proot / 'GNUmakefile').read_text()
    objects = re.findall(r'[\w/-]+\.o', make.split('OBJECTS += \\', 1)[1].split('define define_from_arch.h', 1)[0])
    report = {'ndk': '27.2.12479018', 'sources': {k: v[1] for k, v in SOURCES.items()}, 'outputs': {}}
    for abi, target in [('arm64-v8a', 'aarch64-linux-android26'), ('x86_64', 'x86_64-linux-android26')]:
        out = BUILD / abi
        out.mkdir(exist_ok=True)
        (out / 'sys').mkdir(exist_ok=True)
        (out / 'sys/shm.h').write_bytes((shmem / 'shm.h').read_bytes())
        # Bionic API26 already provides the libc facilities talloc needs. This
        # replaces Samba's configure-generated portability wrapper, not talloc.
        (out / 'replace.h').write_text('''#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#include <stdlib.h>
#include <stdio.h>
#include <stdarg.h>
#include <string.h>
#include <errno.h>
#include <limits.h>
#include <unistd.h>
#include <sys/types.h>
#define MIN(a,b) ((a)<(b)?(a):(b))
#define HAVE_INTPTR_T 1
#define HAVE_VA_COPY 1
#define HAVE_CONSTRUCTOR_ATTRIBUTE 1
#define HAVE_SYS_AUXV_H 1
#define HAVE_GETAUXVAL 1
#define TALLOC_BUILD_VERSION_MAJOR 2
#define TALLOC_BUILD_VERSION_MINOR 4
#define TALLOC_BUILD_VERSION_RELEASE 3
''')
        cc = [tool / 'clang.exe', '--target=' + target, '-O2', '-g0', '-D_GNU_SOURCE', '-D_FILE_OFFSET_BITS=64',
              '-fstack-protector-strong', '-ffile-prefix-map=' + str(ROOT) + '=.', '-I' + str(out), '-I' + str(proot), '-I' + str(talloc)]
        features = '#define VERSION "mote-2977dee2"\n'
        for feature in ('process_vm', 'seccomp_filter'):
            run(cc + [proot / ('.check_' + feature + '.c'), '-o', out / ('check-' + feature)], out)
            features += '#define HAVE_' + feature.upper() + ' 1\n'
        (out / 'build.h').write_text(features)
        compiled = []

        def compile_file(src, name, flags=()):
            dest = out / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            run(cc + list(flags) + ['-c', src, '-o', dest], out)
            return dest

        compiled.append(compile_file(talloc / 'talloc.c', 'talloc.o', ['-fPIE']))
        compiled.append(compile_file(shmem / 'shmem.c', 'shmem.o', ['-fPIE']))
        for obj in objects:
            flags = ['-fPIE', '-DARG_MAX=131072', '-DWITH_LIBANDROID_SHMEM', '-I' + str(shmem)]
            if obj == 'execve/enter.o':
                flags.append('-DPROOT_UNBUNDLE_LOADER="/nonexistent-mote-loader"')
            compiled.append(compile_file(proot / (obj[:-2] + '.c'), obj,
                flags))
        # Separate loader: app passes PROOT_LOADER explicitly. The kernel may
        # execute packaged nativeLibraryDir files on targetSDK >=29, not files/.
        loader_objs = [compile_file(proot / 'loader/loader.c', 'loader/main.o', ['-fPIC', '-ffreestanding', '-fno-stack-protector']),
                       compile_file(proot / 'loader/assembly.S', 'loader/assembly.o', ['-fPIC', '-ffreestanding'])]
        loader = out / 'libproot-loader.so'
        address = '0x5400000000' if abi == 'arm64-v8a' else '0x600000000000'
        run(cc + ['-static', '-nostdlib', '-Wl,-z,max-page-size=16384,--build-id=none,-z,noexecstack,-Ttext=' + address] + loader_objs + ['-o', loader], out)
        if abi == 'arm64-v8a':
            symbols = subprocess.check_output([str(tool / 'llvm-nm.exe'), str(loader)], text=True)
            values = {m[2]: int(m[0], 16) for line in symbols.splitlines() if len(m := line.split()) == 3}
            info = out / 'loader-info.c'
            info.write_text('#include <unistd.h>\nconst ssize_t offset_to_pokedata_workaround=' + str(values['pokedata_workaround'] - values['_start']) + ';\n')
            compiled.append(compile_file(info, 'loader/info.o'))
        binary = out / 'libproot.so'
        run(cc + ['-pie', '-Wl,-z,noexecstack,-z,relro,-z,now,-z,max-page-size=16384,--build-id=sha1'] + compiled + ['-landroid', '-llog', '-o', binary], out)
        for file in (binary, loader):
            run([tool / 'llvm-strip.exe', '--strip-unneeded', file], out)
            report['outputs'][abi + '/' + file.name] = {'sha256': hashlib.sha256(file.read_bytes()).hexdigest(), 'bytes': file.stat().st_size}
        print('Built PRoot:', abi, flush=True)
    (BUILD / 'build-report.json').write_text(json.dumps(report, indent=2) + '\n')
    return BUILD


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ndk', default=str(NDK))
    build(parser.parse_args().ndk)
