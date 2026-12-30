"""Gesture and icon smoke tests. Only the activated, disposable English UI AVD."""
from pathlib import Path
import os
import re
import subprocess
import xml.etree.ElementTree as ET

screens=Path(__file__).resolve().parents[1]/'docs/screenshots'
adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output(adb+list(args))
def tree():
    call('shell','uiautomator','dump','/sdcard/mote-layout.xml')
    root=ET.fromstring(call('exec-out','cat','/sdcard/mote-layout.xml'))
    return {n.get('text') or n.get('content-desc'):n for n in root.iter('node')}
def tap(name,hold=False):
    n=tree()[name];l,t,r,b=map(int,re.findall('[0-9]+',n.get('bounds')));xy=[str((l+r)//2),str((t+b)//2)]
    call('shell','input',*(['swipe']+xy+xy+['700'] if hold else ['tap']+xy))
def swipe(up):
    a,b=('950','390') if up else ('390','950')
    call('shell','input','swipe','355',a,'355',b,'245')
def shot(name):
    (screens/(name+'.png')).write_bytes(call('exec-out','screencap','-p'))

assert b'ranchu' in call('shell','getprop','ro.hardware')
call('shell','am','start','-W','-n','dev.mobileterminal/.HomeActivity')
home=tree();assert {'Linux','OpenCode','Terminal','Projects','All apps','MOTE settings','Phone','Camera'}<=home.keys()
assert 'Search apps' not in home and 'Calendar' not in home and 'MOTE Link' not in home
shot('home')
swipe(True);drawer=tree();assert {'Search apps','Calendar','MOTE Link','Phone','Camera','Sessions'}<=drawer.keys() and 'Modules' not in drawer
shot('drawer');swipe(False);assert 'All apps' in tree()
swipe(False);assert {'Wi-Fi','Bluetooth','Notifications','Android','Notification access'}<=tree().keys()
swipe(True);assert 'All apps' in tree()
tap('All apps');tap('Search apps');call('shell','input','text','calendar');results=tree();assert 'Calendar' in results and 'Linux' not in results
call('shell','input','keyevent','4')
if 'All apps' not in tree():call('shell','input','keyevent','4')
tap('Search');assert 'Search apps' in tree();call('shell','input','keyevent','4')
if 'All apps' not in tree():call('shell','input','keyevent','4')
swipe(True);tap('Calendar',True);tap('Add to Home');swipe(False)
if 'Calendar' not in tree():call('shell','input','swipe','600','680','110','680','245')
assert 'Calendar' in tree()
tap('Calendar',True);tap('Remove from Home');assert 'Calendar' not in tree()
call('shell','rm','-f','/sdcard/mote-layout.xml')
print('PASS: desktop, app drawer, shade, inverse swipes, search and pin/unpin')
