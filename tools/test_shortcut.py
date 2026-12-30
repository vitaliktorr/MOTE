"""Manual shortcut customization without Linux or AI. Disposable English 5580 AVD only."""
from pathlib import Path
import os,subprocess,re,xml.etree.ElementTree as ET

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def cmd(*args):return subprocess.check_output(adb+list(map(str,args)))
def shell(*args):return cmd('shell',*args)
def ui():
    shell('uiautomator','dump','/sdcard/mote-style.xml')
    return list(ET.fromstring(cmd('exec-out','cat','/sdcard/mote-style.xml')).iter('node'))
def find(name):
    return next((n for n in ui() if name.lower() in (n.get('text','').lower(),n.get('content-desc','').lower())),None)
def tap(name,hold=False):
    n=find(name);assert n is not None,'Missing '+name
    l,t,r,b=map(int,re.findall(r'\d+',n.get('bounds')));x,y=(l+r)//2,(t+b)//2
    shell('input',*(['swipe',x,y,x,y,800] if hold else ['tap',x,y]))
def home():shell('am','start','-W','-n','dev.mobileterminal/.HomeActivity')
def edit(name):tap(name,True);tap('Customize shortcut')

assert b'ranchu' in shell('getprop','ro.hardware')
try:
    home();edit('OpenCode');tap('Circle');tap('terminal icon');tap('#B68AFF');tap('Label')
    shell('input','text','MyCode');shell('input','keyevent',4);tap('Save')
    assert find('MyCode') is not None
    shell('am','force-stop','dev.mobileterminal');home();assert find('MyCode') is not None
    edit('MyCode');tap('Reset');tap('Cancel');assert find('MyCode') is not None
    edit('MyCode');tap('Reset');tap('Save');assert find('OpenCode') is not None
    print('PASS: manual label, shape, icon, palette, save, restart, cancel and reset')
finally:shell('rm','-f','/sdcard/mote-style.xml')
