"""Mobile Terminal: dependency-free Windows APK build with official SDK and JDK 17.

No Gradle required. Downloads SDK platform/build-tools from Google's official repository.
Build tools cached outside source tree. Signing key stays local; never commit it.
"""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
from mote_version import CODE, VERSION, STANDARD_APK

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path(os.environ.get('LOCALAPPDATA', str(Path.home()))) / 'PocketWorkbench' / 'sdk'


def run(args):
    subprocess.run([str(x) for x in args], check=True, cwd=ROOT)


def get_sdk():
    platform = CACHE / 'platforms' / 'android-35'
    tools = CACHE / 'build-tools' / '35.0.0'
    if (platform / 'android.jar').exists() and (tools / 'aapt2.exe').exists():
        return platform, tools
    CACHE.mkdir(parents=True, exist_ok=True)
    print('Reading official Google SDK repository...', flush=True)
    with urllib.request.urlopen('https://dl.google.com/android/repository/repository2-1.xml', timeout=90) as r:
        doc = ET.fromstring(r.read())
    for package, dest in [('platforms;android-35', platform), ('build-tools;35.0.0', tools)]:
        if dest.exists():
            continue
        node = next(e for e in doc.iter('remotePackage') if e.get('path') == package)
        archives = node.find('archives').findall('archive')
        archive = next(a for a in archives if a.findtext('host-os') in (None, 'windows'))
        complete = archive.find('complete')
        url = 'https://dl.google.com/android/repository/' + complete.findtext('url')
        download = CACHE / (package.replace(';', '-') + '.zip')
        print('Downloading', url, flush=True)
        urllib.request.urlretrieve(url, download)
        checksum = complete.find('checksum')
        digest = hashlib.new(checksum.get('type', 'sha1'), download.read_bytes()).hexdigest()
        if digest != checksum.text.strip():
            raise RuntimeError('Google SDK archive checksum mismatch')
        extract = CACHE / ('extract-' + package.replace(';', '-'))
        extract.mkdir(exist_ok=True)
        with zipfile.ZipFile(download) as z:
            z.extractall(extract)
        candidates = list(extract.rglob('android.jar' if package.startswith('platforms') else 'aapt2.exe'))
        if len(candidates) != 1:
            raise RuntimeError('Unexpected SDK archive layout')
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(candidates[0].parent), str(dest))
    return platform, tools


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--java-home', default=os.environ.get('JAVA_HOME'))
    p.add_argument('--ndk', default=str(CACHE / 'android-ndk-r27c'))
    p.add_argument('--pin',action='store_true',help='Build a separate local-only PIN variant')
    p.add_argument('--fork',action='store_true',help='Build MOTE Local with a separate application ID and development key')
    args = p.parse_args()
    if args.pin and args.fork:p.error('Choose --pin or --fork')
    activation = Path(os.environ['LOCALAPPDATA'])/'MOTE/private/activation.bin'
    if args.pin and (not activation.is_file() or activation.stat().st_size!=48):
        raise SystemExit('Run python tools/setup_pin.py before building')
    java_home = Path(args.java_home) if args.java_home else None
    if not java_home:
        detected = shutil.which('javac')
        if not detected:
            raise SystemExit('Set JAVA_HOME to an installed JDK 17, or pass --java-home.')
        java_home = Path(detected).resolve().parents[1]
    java = java_home / 'bin' / 'java.exe'
    javac = java_home / 'bin' / 'javac.exe'
    platform, tools = get_sdk()
    build = ROOT / 'build' / ('manual-pin' if args.pin else 'manual-fork' if args.fork else 'manual')
    build.mkdir(parents=True, exist_ok=True)
    generated = build / 'generated'
    classes = build / 'classes'
    dex = build / 'dex'
    # Only clean this script's generated files, never projects or user source.
    for folder in (generated, classes, dex):
        if folder.exists():
            shutil.rmtree(folder)
        folder.mkdir()
    app = ROOT / 'app' / 'src' / 'main'
    android = platform / 'android.jar'
    vendor = ROOT / 'third_party' / 'termux'
    native = build / 'native'
    native.mkdir(exist_ok=True)
    cc = Path(args.ndk) / 'toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe'
    if not cc.exists():
        raise SystemExit('Android NDK r27c required; pass --ndk <directory>')
    from build_runtime import build as build_runtime
    runtime_native = build_runtime(args.ndk)
    for abi, target in [('arm64-v8a', 'aarch64-linux-android26'), ('x86_64', 'x86_64-linux-android26')]:
        dest = native / abi
        dest.mkdir(exist_ok=True)
        run([cc, '--target=' + target, '-shared', '-fPIC', '-O2', '-Wall', '-Wextra',
             '-Wl,-z,max-page-size=16384', '-Wl,-z,relro,-z,now',
             vendor / 'terminal-emulator/src/main/jni/termux.c', '-o', dest / 'libtermux.so'])
        for name in ('libproot.so', 'libproot-loader.so'):
            shutil.copyfile(runtime_native / abi / name, dest / name)
    resources = build / 'resources.zip'
    run([tools / 'aapt2.exe', 'compile', '--dir', app / 'res', '-o', resources])
    terminal_resources = build / 'terminal-resources.zip'
    run([tools / 'aapt2.exe', 'compile', '--dir', vendor / 'terminal-view/src/main/res', '-o', terminal_resources])
    unsigned = build / 'unsigned.apk'
    manifest=app/'AndroidManifest.xml'
    if args.fork:
        xml=manifest.read_text(encoding='utf-8').replace('android:label="Mobile Terminal"','android:label="MOTE Local"')
        manifest=build/'AndroidManifest.xml'
        manifest.write_text(xml,encoding='utf-8')
    run([tools / 'aapt2.exe', 'link', '-o', unsigned, '--manifest', manifest,
         *(['--rename-manifest-package','dev.mobileterminal.local'] if args.fork else []),
         '-I', android, '--java', generated, '--extra-packages', 'com.termux.view',
         '--version-code', str(CODE),
         '--version-name', VERSION, resources, terminal_resources])
    sources = list((app / 'java').rglob('*.java')) + list(generated.rglob('*.java'))
    for module in ('terminal-emulator', 'terminal-view'):
        sources += list((vendor / module / 'src/main/java').rglob('*.java'))
    source_list = build / 'sources.txt'
    source_list.write_text('\n'.join('"' + str(s).replace('\\', '/') + '"' for s in sources), encoding='utf-8')
    qr = ROOT / 'third_party/zxing/core-3.5.3-sources.jar'
    if hashlib.sha256(qr.read_bytes()).hexdigest() != 'f983454400d73652ad5236413ba7eba48072e042982a84b10e1468506f4b28ae':
        raise SystemExit('ZXing source checksum mismatch')
    run([javac, '-encoding', 'UTF-8', '-source', '8', '-target', '8', '-classpath', android,
         '-sourcepath', qr, '-implicit:class',
         '-d', classes, '@' + str(source_list)])
    classjar = build / 'classes.jar'
    with zipfile.ZipFile(classjar, 'w', zipfile.ZIP_DEFLATED) as z:
        for file in classes.rglob('*.class'):
            z.write(file, file.relative_to(classes).as_posix())
    run([java, '-cp', tools / 'lib' / 'd8.jar', 'com.android.tools.r8.D8', '--lib', android,
         '--min-api', '26', '--output', dex, classjar])
    # Editable offline source tree. Only build inputs; never include build outputs or local credentials.
    source=build/'mote-source.zip'
    with zipfile.ZipFile(source,'w',zipfile.ZIP_DEFLATED) as tree:
        inputs=[ROOT/name for name in ['AGENTS.md','BUILD.md','NOTICE.md','README.md','apps/index.json',
            'tools/build.py','tools/build_runtime.py','tools/mote_version.py']]
        for folder in (app, ROOT/'third_party'):
            inputs.extend(f for f in folder.rglob('*') if f.is_file())
        for f in sorted(inputs):
            name=f.relative_to(ROOT).as_posix()
            if f.resolve()!=f.absolute() or f.name.lower().startswith('.env') or name.lower().endswith(('activation.bin','mote-opencode.json','.key','.jks','.keystore','.apk','.pem','.p12','.pyc')):
                raise SystemExit('Unexpected private source entry')
            tree.write(f,name)
    with zipfile.ZipFile(unsigned, 'a', zipfile.ZIP_DEFLATED) as z:
        z.write(source,'assets/mote-source.zip',zipfile.ZIP_STORED)
        if args.pin:z.write(activation, 'assets/activation.bin')
        else:z.writestr('assets/public-start',b'MOTE')
        z.write(ROOT/'apps/index.json','assets/apps.json')
        # Windows aapt2 can mix backslashes in nested asset local headers. Use POSIX ZIP paths.
        for file in (app / 'assets').rglob('*'):
            if file.is_file():
                if file.name.lower() in {'activation.bin','mote-opencode.json','xingchi.key','public-start'}:
                    raise SystemExit('Unexpected private asset')
                z.write(file, 'assets/' + file.relative_to(app / 'assets').as_posix())
        for file in dex.glob('*.dex'):
            z.write(file, file.name)
        for file in native.glob('*/*.so'):
            z.write(file, 'lib/' + file.relative_to(native).as_posix())
    aligned = build / 'aligned.apk'
    run([tools / 'zipalign.exe', '-f', '-p', '4', unsigned, aligned])
    key = ROOT / ('fork-debug.jks' if args.fork else 'local-debug.jks')
    if not key.exists():
        run([java_home / 'bin' / 'keytool.exe', '-genkeypair', '-keystore', key, '-storepass',
             'android', '-keypass', 'android', '-alias', 'pocket-debug', '-keyalg', 'RSA',
             '-keysize', '2048', '-validity', '10000', '-dname', 'CN=Mobile Terminal Local Debug'])
    output = activation.parent/f'MOTE-{VERSION}-PIN.apk' if args.pin else ROOT/'dist'/STANDARD_APK
    if args.fork:output=ROOT/'dist'/f'MOTE-Local-{VERSION}.apk'
    output.parent.mkdir(exist_ok=True)
    run([java, '-jar', tools / 'lib' / 'apksigner.jar', 'sign', '--ks', key, '--ks-key-alias',
         'pocket-debug', '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', output, aligned])
    run([java, '-jar', tools / 'lib' / 'apksigner.jar', 'verify', '--verbose', output])
    with zipfile.ZipFile(output) as z:
        bad = z.testzip()
        if bad:
            raise RuntimeError('APK ZIP CRC failed: ' + bad)
    print('APK:', output)
    print('SHA256:', hashlib.sha256(output.read_bytes()).hexdigest())


if __name__ == '__main__':
    main()
