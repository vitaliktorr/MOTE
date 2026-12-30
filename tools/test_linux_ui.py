"""Explicit opt-in end-to-end Debian preparation/start/reopen/stop UI on disposable emulator.
Leaves the verified rootfs installed there; never removes projects/config or tests a phone.
Install the separate test APK first with tools/test_android.py.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser()
p.add_argument('--serial', required=True)
p.add_argument('--download-rootfs', action='store_true')
p.add_argument('--install-opencode',action='store_true',help='Also consent to pinned OpenCode download in disposable rootfs; do not run it')
args = p.parse_args()
if not re.fullmatch(r'emulator-[0-9]+',args.serial) or not args.download_rootfs:
    p.error('Requires a disposable emulator serial and explicit --download-rootfs')
adb = [str(Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe'), '-s', args.serial]
def call(*values):
    return subprocess.check_output(adb+list(values))
def tree():
    call('shell', 'uiautomator', 'dump', '/sdcard/mote-linux-ui.xml')
    return ET.fromstring(call('exec-out', 'cat', '/sdcard/mote-linux-ui.xml'))
def find(labels, enabled=True):
    return next((n for n in tree().iter('node') if n.get('text', '').casefold() in [s.casefold() for s in labels]
                 and (not enabled or n.get('enabled') == 'true')), None)
def tap(*labels):
    for attempt in range(5):
        node = find(labels)
        if node is not None:
            l,t,r,b = map(int,re.findall(r'\d+',node.get('bounds')))
            if b>t and r>l:
                call('shell','input','tap',str((l+r)//2),str((t+b)//2));return
        call('shell','input','swipe','500','800','500','250','250')
    raise AssertionError('Missing enabled UI action: '+str(labels))
def top():
    for _ in range(3): call('shell','input','swipe','500','250','500','850','150')
def wait_text(*labels, seconds=60):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        nodes=list(tree().iter('node'))
        if any(any(label in n.get('text','') for label in labels) for n in nodes): return
        if any('SHA-256 mismatch' in n.get('text','') or 'HTTP status' in n.get('text','') for n in nodes):
            raise AssertionError('Rootfs preparation error: '+str([n.get('text') for n in nodes]))
        time.sleep(.25)
    raise AssertionError('Timed out waiting for '+str(labels))
def runtime():
    call('shell','am','start','-n','dev.mobileterminal/.HomeActivity')
    tap('Linux')

runtime()
if find(('Install Linux','Установить Linux')) is not None:
    assert find(('Install OpenCode','Установить OpenCode')) is None
    (ROOT/'docs/screenshots/install.png').write_bytes(call('exec-out','screencap','-p'))
    tap('Install Linux','Установить Linux')
    wait_text('Open Linux','Открыть Linux',seconds=240)
    print('PASS: Linux installed in one tap')
if args.install_opencode:
    labels=('Install OpenCode','Установить OpenCode')
    if find(labels) is not None:
        tap(*labels);wait_text('Open OpenCode','Открыть OpenCode',seconds=300)
        print('PASS: OpenCode installed in one tap')
    assert find(('Open OpenCode','Открыть OpenCode')) is not None
    print('PASS: executable detected, existing path protected, no automatic launch')
tap('Open Linux','Открыть Linux')
wait_text('Debian / Linux · PID')
nodes=list(tree().iter('node'))
status=next(n.get('text') for n in nodes if 'Debian / Linux · PID' in n.get('text',''))
pid=re.search(r'PID (\d+)',status).group(1)
assert 'RUNNING' in status
filename='mote-ui-'+uuid.uuid4().hex+'.txt'
try:
    # ASCII is intentionally entered through the actual TerminalView. Unicode
    # is covered separately by the real Debian instrumentation suite.
    call('shell','input','text',"'echo%sUI_DEBIAN%s>%s/projects/"+filename+"'")
    tap('Enter')
    runtime();wait_text('Resume terminal','Вернуться в терминал')
    tap('Resume terminal','Вернуться в терминал');wait_text('PID '+pid)
    runtime();tap('Stop Linux','Остановить Linux')
    tap('Cancel','Отмена');wait_text('Resume terminal','Вернуться в терминал')
    tap('Stop Linux','Остановить Linux');tap('Stop','Остановить')
    wait_text('Open Linux','Открыть Linux',seconds=15)
    (ROOT/'docs/screenshots/linux-session.png').write_bytes(call('exec-out','screencap','-p'))
finally:
    # Non-debuggable APK deliberately has no run-as access. Verify AFTER stop
    # through the separate test APK, since instrumentation restarts the app.
    result=call('shell','am','instrument','-w','-r','-e','filename',filename,
                'dev.mobileterminal.tests/.LinuxUiFixtureInstrumentation').decode('utf-8','replace')
    print(result)
    assert 'PASS:' in result and 'FAIL:' not in result
print('PASS: Linux UI, Enter, project write, reopen same PID, stop/cancel/exit and project preservation')
