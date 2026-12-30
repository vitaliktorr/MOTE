"""Visible home panel -> diagnostics -> back; disposable emulator only."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

p=argparse.ArgumentParser()
p.add_argument('--serial',required=True)
args=p.parse_args()
if not args.serial.startswith('emulator-'):
    p.error('Only a disposable emulator is allowed')
root=Path(__file__).resolve().parents[1]
adb=[str(Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe'),'-s',args.serial]
def call(*args):
    return subprocess.check_output(adb+list(args))
def tree():
    call('shell','uiautomator','dump','/sdcard/mobileterminal-monitor-ui.xml')
    return ET.fromstring(call('exec-out','cat','/sdcard/mobileterminal-monitor-ui.xml'))
call('shell','am','start','-n','dev.mobileterminal/.HomeActivity')
nodes=list(tree().iter('node'))
panel=next(n for n in nodes if n.get('content-desc')=='Resource monitor')
assert any('GB' in n.get('text','') for n in panel.iter('node'))
l,t,r,b=map(int,re.findall(r'\d+',panel.get('bounds')))
call('shell','input','tap',str((l+r)//2),str((t+b)//2))
nodes=list(tree().iter('node'))
assert any('Resource monitor' in n.get('text','') or 'Монитор ресурсов' in n.get('text','') for n in nodes)
assert any('PSS:' in n.get('text','') for n in nodes) and any('MiB' in n.get('text','') for n in nodes)
(root/'docs/screenshots/monitor.png').write_bytes(call('exec-out','screencap','-p'))
call('shell','input','keyevent','4')
panel=next(n for n in tree().iter('node') if n.get('content-desc')=='Resource monitor')
assert any('GB' in n.get('text','') for n in panel.iter('node'))
(root/'docs/screenshots/home-monitor.png').write_bytes(call('exec-out','screencap','-p'))
print('PASS: 4 actual home panel / monitor navigation checks')
