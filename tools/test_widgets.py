"""Exercise native Home editing on the dedicated English AVD with the default arrangement."""
import os, re, subprocess
from pathlib import Path
from xml.etree import ElementTree as ET

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output([*adb,*map(str,args)])
def tree():
    call('shell','uiautomator','dump','/sdcard/mote-widgets.xml')
    return list(ET.fromstring(call('exec-out','cat','/sdcard/mote-widgets.xml')).iter('node'))
def bounds(label):
    nodes=tree()
    for n in nodes:
        if label in [n.get('content-desc'),n.get('text')]:return tuple(map(int,re.findall(r'\d+',n.get('bounds'))))
    raise AssertionError('Missing '+label+': '+str([n.get('text') or n.get('content-desc') for n in nodes]))
def tap(label,hold=False):
    left,top,right,bottom=bounds(label);x=(left+right)//2;y=(top+bottom)//2
    call('shell','input',*(['swipe',x,y,x,y,750] if hold else ['tap',x,y]))
def reset():
    tap('Widgets');tap('Restore defaults');tap('OK')

assert b'ranchu' in call('shell','getprop','ro.hardware')
call('shell','am','start','-W','-n','dev.mobileterminal/.HomeActivity')
ram=bounds('Resource monitor');battery=bounds('Battery')
assert ram[0]<battery[0] and ram[1]==battery[1]
tap('Battery',True);tap('1 × 2')
big=bounds('Battery');assert big[3]-big[1]>1.8*(battery[3]-battery[1])
tap('Battery',True);tap('Replace');tap('Free space');assert bounds('Free space')==big
tap('Widgets');tap('Add widget');tap('Co-op');bounds('Co-op')
tap('Co-op',True);tap('Remove');assert all(n.get('content-desc')!='Co-op' for n in tree())
reset();x=(ram[0]+ram[2])//2;y=(ram[1]+ram[3])//2
call('shell','input','draganddrop',x,y,(battery[0]+battery[2])//2,y,600)
assert bounds('Resource monitor')==battery and bounds('Battery')==ram
tap('MOTE settings');tree();call('shell','input','keyevent',4);assert bounds('Battery')==ram
reset();assert bounds('Resource monitor')==ram and bounds('Battery')==battery
call('shell','rm','-f','/sdcard/mote-widgets.xml')
print('PASS: hold, resize, replace, add, remove, drag/swap, persistence and reset')
