"""Exercise actual Settings buttons on an explicitly selected disposable emulator."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser()
p.add_argument('--serial',required=True)
args=p.parse_args()
if not args.serial.startswith('emulator-'):
    raise SystemExit('Only disposable emulators are allowed')
adb=[str(Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe'),'-s',args.serial]
def call(*args):return subprocess.check_output(adb+list(args))
def tree():
    call('shell','uiautomator','dump','/sdcard/mobileterminal-settings-ui.xml')
    return ET.fromstring(call('exec-out','cat','/sdcard/mobileterminal-settings-ui.xml'))
def tap(text,prefix=False):
    nodes=list(tree().iter('node'))
    node=next((n for n in nodes if (n.get('text','').startswith(text) if prefix else n.get('text')==text or n.get('content-desc')==text)),None)
    if node is None:raise AssertionError('Missing button: '+text+'; visible: '+str([n.get('text') for n in nodes]))
    l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
    call('shell','input','tap',str((l+r)//2),str((t+b)//2))
def visible(text):return any(text in n.get('text','') for n in tree().iter('node'))
dest=ROOT/'docs/screenshots'
dest.mkdir(exist_ok=True,parents=True)
call('shell','am','start','-n','dev.mobileterminal/.HomeActivity')
tap('MOTE settings')
checks=0
for label,value in [('Phosphor / Green','green'),('Ice / Cyan','cyan'),('Ultraviolet','violet'),('Paper / Light','paper'),('Vivid orange','orange')]:
    tap('Theme:',True);tap(label)
    call('shell','input','keyevent','4');tap('MOTE settings')
    assert visible('Theme: '+label)
    tree();(dest/('settings-'+value+'.png')).write_bytes(call('exec-out','screencap','-p'))
    checks+=1
tap('Home wallpaper');tap('System wallpaper');assert visible('Appearance');checks+=1
tap('Font size:',True);tap('130%');assert visible('Font size: 130%');checks+=1
tap('Font size:',True);tap('100%');assert visible('Font size: 100%');checks+=1
tap('Language:',True);tap('Русский');assert visible('Внешний вид');checks+=1
def capture(name):
    tree();(dest/(name+'-ru.png')).write_bytes(call('exec-out','screencap','-p'))
capture('settings')
call('shell','input','keyevent','4');capture('home')
tap('Все приложения');capture('drawer')
tap('Linux');assert visible('Debian 12');capture('runtime')
call('shell','input','keyevent','4');tap('Настройки MOTE')
tap('Язык:',True);tap('English');assert visible('Appearance');checks+=1
tree();(dest/'settings.png').write_bytes(call('exec-out','screencap','-p'))
call('shell','input','keyevent','4');tree()
(dest/'home.png').write_bytes(call('exec-out','screencap','-p'))
print('PASS:',checks,'actual settings UI/save checks')
