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
    tap('Linux');top()

runtime()
if not any('ROOTFS PREPARED' in n.get('text','') or 'ROOTFS ПОДГОТОВЛЕН' in n.get('text','') for n in tree().iter('node')):
    tap('Prepare rootfs…','Подготовить rootfs…')
    wait_text('raw.githubusercontent.com')
    tap('Download and verify','Скачать и проверить')
    top();wait_text('ROOTFS PREPARED','ROOTFS ПОДГОТОВЛЕН',seconds=180)
if args.install_opencode:
    labels=('Install OpenCode 2.7.0…','Установить OpenCode 2.7.0…')
    for _ in range(5):
        if find(labels,False) is not None:break
        call('shell','input','swipe','500','800','500','400','200')
    if find(labels) is not None:
        tap(*labels);wait_text('registry.npmjs.org');tap('Cancel','Отмена')
        tap(*labels);wait_text('registry.npmjs.org');tap('Download and verify','Скачать и проверить')
        top()
        until=time.monotonic()+240
        while time.monotonic()<until:
            nodes=list(tree().iter('node'))
            if any('error' in n.get('text','').lower() or 'ошибка' in n.get('text','').lower() for n in nodes):
                raise AssertionError([n.get('text') for n in nodes])
            if any(('Linux PTY:' in n.get('text','') and 'Operation:' not in n.get('text','') and 'Операция:' not in n.get('text','')) for n in nodes):break
        else:raise AssertionError('OpenCode installation did not complete')
        print('PASS: OpenCode consent, cancel and explicit download through UI')
    for _ in range(6):
        if any('opencode --standalone' in n.get('text','') for n in tree().iter('node')):break
        call('shell','input','swipe','500','800','500','450','200')
    else:raise AssertionError('Installed executable not detected')
    assert find(labels) is None
    print('PASS: executable detected, existing path protected, no automatic launch')
    top()
tap('Start Linux PTY…','Запустить Linux PTY…')
wait_text('Start Debian in PTY?','Запустить Debian в PTY?')
tap('Cancel','Отмена')
top();wait_text('Linux PTY: IDLE','Linux PTY: EXITED')
tap('Start Linux PTY…','Запустить Linux PTY…');tap('Start','Запустить')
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
    call('shell','input','keyevent','66')
    runtime();wait_text('Linux PTY: RUNNING')
    tap('Open Linux PTY','Открыть Linux PTY');wait_text('PID '+pid)
    runtime();tap('Stop Linux…','Остановить Linux…')
    tap('Cancel','Отмена');top();wait_text('Linux PTY: RUNNING')
    tap('Stop Linux…','Остановить Linux…');tap('Stop','Остановить')
    top();wait_text('Linux PTY: EXITED',seconds=15)
    (ROOT/'docs/screenshots/linux-session.png').write_bytes(call('exec-out','screencap','-p'))
finally:
    # Non-debuggable APK deliberately has no run-as access. Verify AFTER stop
    # through the separate test APK, since instrumentation restarts the app.
    result=call('shell','am','instrument','-w','-r','-e','filename',filename,
                'dev.mobileterminal.tests/.LinuxUiFixtureInstrumentation').decode('utf-8','replace')
    print(result)
    assert 'PASS:' in result and 'FAIL:' not in result
print('PASS: real Linux UI consent/cancel/start, TerminalView input/project write, reopen same PID, stop/cancel/exit and project preservation')
