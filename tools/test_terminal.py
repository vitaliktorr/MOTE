"""Run the vendored emulator's upstream JUnit suite on the host (NOT PTY/device tests)."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser()
p.add_argument('--java-home', default=os.environ.get('JAVA_HOME'))
args = p.parse_args()
if not args.java_home:
    raise SystemExit('Pass --java-home <JDK17>')
cache = Path(os.environ['LOCALAPPDATA']) / 'PocketWorkbench/sdk'
dependencies = [
    ('junit/junit/4.13.2/junit-4.13.2.jar', '8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3'),
    ('org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar', '66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9'),
]
jars = []
for relative, expected in dependencies:
    dest = cache / relative.rsplit('/', 1)[1]
    if not dest.exists():
        urllib.request.urlretrieve('https://repo.maven.apache.org/maven2/' + relative, dest)
    if hashlib.sha256(dest.read_bytes()).hexdigest() != expected:
        raise SystemExit('Dependency checksum mismatch: ' + str(dest))
    jars.append(dest)
android = cache / 'platforms/android-35/android.jar'
out = ROOT / 'build/terminal-tests'
out.mkdir(parents=True, exist_ok=True)
module = ROOT / 'third_party/termux/terminal-emulator/src'
sources = list((module/'main/java').rglob('*.java')) + list((module/'test/java').rglob('*.java'))
sources += list((ROOT/'tests/stubs').rglob('*.java'))
source_list = out/'sources.txt'
source_list.write_text('\n'.join('"'+str(s).replace('\\','/')+'"' for s in sources),encoding='utf-8')
bin_dir = Path(args.java_home)/'bin'
subprocess.run([str(bin_dir/'javac.exe'),'-encoding','UTF-8','-cp',os.pathsep.join(map(str,[android]+jars)),
                '-d',str(out),'@'+str(source_list)],check=True)
tests = ['com.termux.terminal.'+f.stem for f in (module/'test/java').rglob('*Test.java')]
subprocess.run([str(bin_dir/'java.exe'),'-cp',os.pathsep.join(map(str,[out,android]+jars)),
                'org.junit.runner.JUnitCore']+tests,check=True)
