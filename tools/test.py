"""Host-side tests for the production project store, no emulator required."""
import argparse
from pathlib import Path
import subprocess
import os

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser()
p.add_argument('--java-home', default=os.environ.get('JAVA_HOME'))
args = p.parse_args()
if not args.java_home:
    raise SystemExit('Pass --java-home <JDK17> or set JAVA_HOME')
bin_dir = Path(args.java_home) / 'bin'
out = ROOT / 'build' / 'tests'
out.mkdir(parents=True, exist_ok=True)
subprocess.run([str(bin_dir/'javac.exe'), '-encoding', 'UTF-8', '-d', str(out),
    str(ROOT/'app/src/main/java/dev/mobileterminal/ProjectStore.java'),
    str(ROOT/'app/src/main/java/dev/mobileterminal/Checkpoint.java'),
    str(ROOT/'tests/ProjectStoreTest.java'),str(ROOT/'app/src/main/java/dev/mobileterminal/KeyState.java'),str(ROOT/'tests/KeyStateTest.java')], check=True)
subprocess.run([str(bin_dir/'java.exe'), '-cp', str(out), 'dev.mobileterminal.ProjectStoreTest'], check=True)
subprocess.run([str(bin_dir/'java.exe'), '-cp', str(out), 'dev.mobileterminal.KeyStateTest'], check=True)
