"""Check two direct install actions. Never start a download or launch here."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser()
p.add_argument('--serial', required=True)
args = p.parse_args()
if not args.serial.startswith('emulator-'):
    p.error('Only a disposable emulator is allowed')
adb = [str(Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe'), '-s', args.serial]
def call(*values):
    return subprocess.check_output(adb+list(values))
def tree():
    call('shell', 'uiautomator', 'dump', '/sdcard/mobileterminal-runtime-ui.xml')
    return ET.fromstring(call('exec-out', 'cat', '/sdcard/mobileterminal-runtime-ui.xml'))
def tap(*labels):
    nodes = list(tree().iter('node'))
    node = next((n for n in nodes if n.get('text', '').casefold() in [label.casefold() for label in labels] and n.get('enabled') == 'true'), None)
    if node is None:
        raise AssertionError('Missing enabled button: '+str(labels)+'; visible: '+str([n.get('text') for n in nodes]))
    l, t, r, b = map(int, re.findall(r'\d+', node.get('bounds')))
    call('shell', 'input', 'tap', str((l+r)//2), str((t+b)//2))
def visible(*labels):
    return any(any(label in n.get('text', '') for label in labels) for n in tree().iter('node'))

call('shell', 'am', 'start', '-n', 'dev.mobileterminal/.HomeActivity')
tap('Linux')
assert visible('Debian 12')
ready=visible('Open Linux','Открыть Linux')
assert ready or visible('Install Linux','Установить Linux')
assert visible('Install OpenCode','Установить OpenCode','Open OpenCode','Открыть OpenCode')
assert not visible('rootfs','SHA-256','presets','пресеты')
dest = ROOT/'docs/screenshots/runtime.png'
dest.write_bytes(call('exec-out', 'screencap', '-p'))
print('PASS: Linux UI, two direct actions, no downloads')
