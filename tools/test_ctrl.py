"""Real MOTE IME shortcuts on the dedicated English Android 10 test AVD."""
import os, re, subprocess
from pathlib import Path
from xml.etree import ElementTree as ET

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output([*adb,*map(str,args)])
def tree():
    call('shell','uiautomator','dump','/sdcard/mote-ctrl.xml')
    return list(ET.fromstring(call('exec-out','cat','/sdcard/mote-ctrl.xml')).iter('node'))
def tap(x,y):call('shell','input','tap',x,y)
def ctrl(letter):
    tap(218,804);tree()
    if letter=='A':(Path(__file__).resolve().parents[1]/'build/ctrl.png').write_bytes(call('exec-out','screencap','-p'))
    tap(90+180*'ACVZ'.index(letter),734);tree()
def text():return next(n.get('text') for n in tree() if n.get('class')=='android.widget.EditText')

assert b'ranchu' in call('shell','getprop','ro.hardware') and b'720x1280' in call('shell','wm','size')
original=call('shell','settings','get','secure','default_input_method').decode().strip()
try:
    call('shell','ime','set','dev.mobileterminal/.PocketIme')
    call('shell','am','start','-W','-n','dev.mobileterminal/.HomeActivity')
    find=next(n for n in tree() if n.get('text')=='Search');x,y,r,b=map(int,re.findall(r'\d+',find.get('bounds')));tap((x+r)//2,(y+b)//2);tree()
    call('shell','input','text','mote');assert text()=='mote'
    ctrl('A');ctrl('C');ctrl('A');call('shell','input','text','x');assert text()=='x','Ctrl+A'
    ctrl('Z');assert text()=='mote','Ctrl+Z'
    ctrl('A');call('shell','input','text','y');ctrl('A');ctrl('V');assert text()=='mote','Ctrl+C / Ctrl+V'
    print('PASS: actual IME Ctrl+A, C, V, Z in search')
finally:
    call('shell','ime','set',original);call('shell','am','start','-W','-n','dev.mobileterminal/.HomeActivity');call('shell','rm','-f','/sdcard/mote-ctrl.xml')
