"""Build/install a separate instrumentation APK. Always requires explicit ADB device serial."""
import argparse
import os
from pathlib import Path
import subprocess
import zipfile
import re
from mote_version import CODE, VERSION, STANDARD_APK

ROOT=Path(__file__).resolve().parents[1]
SDK=Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk'
p=argparse.ArgumentParser()
p.add_argument('--java-home',required=True)
p.add_argument('--serial',required=True,help='e.g. emulator-5580; never defaults to a connected phone')
p.add_argument('--rootfs',action='store_true',help='Run isolated rootfs tests instead of PTY/UI tests')
p.add_argument('--monitor',action='store_true',help='Run resource monitor sampling/UI/lifecycle tests')
p.add_argument('--workbench',action='store_true',help='Offline LAN loopback and update guards on emulator-5580')
p.add_argument('--upgrade-before',action='store_true',help='Stage a disposable project before upgrading emulator-5580')
p.add_argument('--stage-update',action='store_true',help='Also cache the signed standard APK for manual installer UI testing on emulator-5580')
p.add_argument('--proot',action='store_true',help='Run offline PRoot/Linux ELF/PTy tests on a disposable emulator')
p.add_argument('--debian',action='store_true',help='Run real Debian/glibc shell/PTy integration; requires --download-rootfs and emulator')
p.add_argument('--debian-network',action='store_true',help='Opt in to guest DNS, signed apt indexes, ca-certificates/curl install and HTTPS; requires --debian')
p.add_argument('--opencode',action='store_true',help='Download and test pinned OpenCode 2.7.0 in disposable Debian, no model requests; requires --debian')
p.add_argument('--xingchi-profile',action='store_true',help='Inspect five configured models with an invalid fixture key, no model prompts')
p.add_argument('--download-rootfs',action='store_true',help='Opt in to official HTTPS rootfs download/extraction inside isolated test storage; requires --rootfs and emulator')
args=p.parse_args()
if args.workbench and args.serial!='emulator-5580':p.error('Disposable emulator-5580 only')
if args.upgrade_before and not args.workbench:p.error('Use --workbench --upgrade-before')
if args.stage_update and not args.upgrade_before:p.error('Use --stage-update with --workbench --upgrade-before')
if sum((args.rootfs,args.monitor,args.proot,args.debian,args.workbench))>1:
    p.error('Select only one test suite')
if args.proot and not args.serial.startswith('emulator-'):
    p.error('--proot currently requires a disposable emulator serial')
if args.download_rootfs and (not (args.rootfs or args.debian) or not args.serial.startswith('emulator-')):
    p.error('--download-rootfs requires --rootfs or --debian and a disposable emulator serial')
if args.debian and (not args.download_rootfs or not args.serial.startswith('emulator-')):
    p.error('--debian requires --download-rootfs and a disposable emulator serial')
if args.debian_network and not args.debian:
    p.error('--debian-network requires --debian')
if args.opencode and (not args.debian or not re.fullmatch(r'emulator-[0-9]+',args.serial)):
    p.error('--opencode requires --debian and a disposable emulator serial')
if args.xingchi_profile and (not args.opencode or args.debian_network):
    p.error('--xingchi-profile requires --opencode without --debian-network')
java=Path(args.java_home)/'bin'
tools=SDK/'build-tools/35.0.0'
android=SDK/'platforms/android-35/android.jar'
out=ROOT/'build/android-tests'
out.mkdir(parents=True,exist_ok=True)
classes=out/'classes';classes.mkdir(exist_ok=True)
dex=out/'dex';dex.mkdir(exist_ok=True)
def run(command):
    subprocess.run(list(map(str,command)),check=True,cwd=ROOT)
run([tools/'aapt2.exe','link','--manifest',ROOT/'tests/android/AndroidManifest.xml','-I',android,'-o',out/'unsigned.apk'])
run([java/'javac.exe','-encoding','UTF-8','-cp',str(android)+os.pathsep+str(ROOT/'build/manual/classes'),
     '-d',classes,*sorted((ROOT/'tests/android').glob('*.java'))])
jar=out/'tests.jar'
with zipfile.ZipFile(jar,'w')as z:
    for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
run([java/'java.exe','-cp',tools/'lib/d8.jar','com.android.tools.r8.D8','--lib',android,
     '--classpath',ROOT/'build/manual/classes.jar','--min-api','26','--output',dex,jar])
if args.workbench:
    for version in (1,2):
        run([tools/'aapt2.exe','link','--manifest',ROOT/'tests/android/Fixture.xml','-I',android,
             '--version-code',str(version),'--version-name','1.'+str(version-1),'-o',out/'fixture.apk'])
        run([java/'java.exe','-jar',tools/'lib/apksigner.jar','sign','--ks',ROOT/'local-debug.jks','--ks-key-alias','pocket-debug',
             '--ks-pass','pass:android','--key-pass','pass:android','--out',out/f'fixture-{version}.apk',out/'fixture.apk'])
    # Manifest-only package for offline signature/version checks. Never sent to PackageInstaller.
    run([tools/'aapt2.exe','link','--manifest',ROOT/'app/src/main/AndroidManifest.xml','-I',android,
         '--version-code',str(CODE+1),'--version-name',VERSION+'-test','-o',out/'probe.apk',ROOT/'build/manual/resources.zip'])
    run([java/'java.exe','-jar',tools/'lib/apksigner.jar','sign','--ks',ROOT/'local-debug.jks','--ks-key-alias','pocket-debug',
         '--ks-pass','pass:android','--key-pass','pass:android','--out',out/'probe-signed.apk',out/'probe.apk'])
with zipfile.ZipFile(out/'unsigned.apk','a')as z:
    if args.workbench:
        z.write(out/'probe-signed.apk','assets/probe.apk')
        z.write(out/'fixture-2.apk','assets/fixture.apk')
        if args.stage_update:
            with zipfile.ZipFile(ROOT/'dist'/STANDARD_APK) as zapp:
                if 'assets/mote-opencode.json' in zapp.namelist():raise SystemExit('Standard build only')
            z.write(ROOT/'dist'/STANDARD_APK,'assets/upgrade.apk')
    if args.xingchi_profile:
        from personal_apk import ASSET,profile
        z.writestr(ASSET,profile('invalid-offline-test-only'))
    for f in dex.glob('*.dex'):z.write(f,f.name)
    if args.proot:
        cc=SDK/'android-ndk-r27c/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe'
        for abi,target in [('arm64-v8a','aarch64-linux-android26'),('x86_64','x86_64-linux-android26')]:
            for name,defines in [('linux-probe',[]),('linux-env',['-DENV_WRAPPER'])]:
                probe=out/(name+'-'+abi)
                run([cc,'--target='+target,'-O2','-fno-builtin','-fno-stack-protector','-static','-nostdlib',
                     *defines,'-Wl,-e,_start,-z,noexecstack,-z,max-page-size=16384',ROOT/'tests/native/linux_probe.c','-o',probe])
                z.write(probe,'assets/'+name+'-'+abi)
run([tools/'zipalign.exe','-f','4',out/'unsigned.apk',out/'aligned.apk'])
run([java/'java.exe','-jar',tools/'lib/apksigner.jar','sign','--ks',ROOT/'local-debug.jks','--ks-key-alias','pocket-debug',
     '--ks-pass','pass:android','--key-pass','pass:android','--out',out/'tests.apk',out/'aligned.apk'])
adb=[SDK/'platform-tools/adb.exe','-s',args.serial]
if not args.upgrade_before:run(adb+['install','-r',ROOT/'dist'/STANDARD_APK])
run(adb+['install','-r',out/'tests.apk'])
instrumentation='DebianInstrumentation' if args.debian else 'ProotInstrumentation' if args.proot else 'MonitorInstrumentation' if args.monitor else 'RootfsInstrumentation' if args.rootfs else 'TerminalInstrumentation'
options=['-e','download','true'] if args.download_rootfs else []
if args.upgrade_before:options+=['-e','upgrade','before']
if args.debian_network: options+=['-e','network','true']
if args.opencode: options+=['-e','opencode','true']
if args.xingchi_profile: options+=['-e','profile','true']
component='dev.mobileterminal.tests/dev.mobileterminal.WorkbenchInstrumentation' if args.workbench else 'dev.mobileterminal.tests/.'+instrumentation
result=subprocess.run(list(map(str,adb+['shell','am','instrument','-w','-r',*options,component])),capture_output=True,text=True,encoding='utf-8',errors='replace',check=True)
print(result.stdout)
if 'PASS:' not in result.stdout or 'FAIL:' in result.stdout:
    raise SystemExit('Android instrumentation failed')
if args.workbench and not args.upgrade_before:
    for stage in ('grid','share','shutdown'):
        result=subprocess.check_output(adb+['shell','am','instrument','-w','-r','-e','upgrade',stage,component])
        print(result.decode('utf8',errors='replace'))
        if b'PASS:' not in result or b'FAIL:' in result:raise SystemExit(stage+' instrumentation failed')
    if b'package:' in subprocess.run(adb+['shell','pm','path','dev.mote.fixture'],capture_output=True).stdout:raise SystemExit('Unexpected existing fixture')
    run(adb+['install',out/'fixture-1.apk'])
    try:
        result=subprocess.check_output(adb+['shell','am','instrument','-w','-r','-e','upgrade','catalog',component])
        print(result.decode('utf8',errors='replace'))
        if b'PASS:' not in result or b'FAIL:' in result:raise SystemExit('Catalog instrumentation failed')
    finally:run(adb+['uninstall','dev.mote.fixture'])
