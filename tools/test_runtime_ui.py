"""Check Linux preparation/launch consent; never authorizes a download or launch."""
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
assert visible('Debian 12 / bookworm-slim / 20261218')
ready=visible('ROOTFS PREPARED', 'ROOTFS ПОДГОТОВЛЕН')
assert ready or visible('ROOTFS NOT PREPARED', 'ROOTFS НЕ ПОДГОТОВЛЕН')
assert visible('PRoot and loader are packaged', 'PRoot и loader встроены')
if ready:
    assert visible('Linux PTY: IDLE', 'Linux PTY: EXITED')
    # Start may be below the fold on smaller screens.
    for _ in range(4):
        if visible('Start Linux PTY…','Запустить Linux PTY…'):break
        call('shell','input','swipe','500','750','500','550','450')
    tap('Start Linux PTY…','Запустить Linux PTY…')
    assert visible('Start Debian in PTY?', 'Запустить Debian в PTY?')
else:
    tap('Prepare rootfs…', 'Подготовить rootfs…')
    assert visible('Preparation, not Linux launch', 'Подготовка, не запуск Linux')
tap('Cancel', 'Отмена')
if ready:
    for _ in range(2):call('shell','input','swipe','500','350','500','850','150')
    assert visible('Linux PTY: IDLE', 'Linux PTY: EXITED')
else: assert visible('ROOTFS NOT PREPARED', 'ROOTFS НЕ ПОДГОТОВЛЕН')
dest = ROOT/'docs/screenshots/runtime.png'
dest.write_bytes(call('exec-out', 'screencap', '-p'))
print('PASS: actual runtime UI/consent checks (no download or launch authorized; '+('prepared rootfs' if ready else 'unprepared rootfs')+')')
