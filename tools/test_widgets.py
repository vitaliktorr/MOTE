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
        if (label.casefold() in [n.get('content-desc','').casefold(),n.get('text','').casefold()]
            or label=='Clock' and re.fullmatch(r'\d\d:\d\d',n.get('text',''))):return tuple(map(int,re.findall(r'\d+',n.get('bounds'))))
    raise AssertionError('Missing '+label+': '+str([n.get('text') or n.get('content-desc') for n in nodes]))
def tap(label,hold=False):
    left,top,right,bottom=bounds(label);x=(left+right)//2;y=(top+bottom)//2
    call('shell','input',*(['swipe',x,y,x,y,750] if hold else ['tap',x,y]))
def reset():
    tap('Widgets');tap('Restore defaults');tap('OK')

assert b'ranchu' in call('shell','getprop','ro.hardware')
call('shell','am','start','-W','-n','dev.mobileterminal/.HomeActivity')
monitor=bounds('Resource monitor');clock=bounds('Clock')
assert monitor[2]-monitor[0]>1.9*(clock[2]-clock[0])
assert monitor[3]-monitor[1]<165 and monitor[1]-clock[1]>3*(clock[3]-clock[1])
tap('Resource monitor',True);tap('2 × 2')
big=bounds('Resource monitor');assert big[3]-big[1]>1.8*(monitor[3]-monitor[1])
tap('Resource monitor',True);tap('Replace');tap('Free space');assert bounds('Free space')==big
tap('Free space',True);tap('1 × 1');single=bounds('Free space')
assert (single[2]-single[0])*4<monitor[2]-monitor[0]
tap('Widgets');tap('Add widget');tap('Battery');battery=bounds('Battery')
assert battery[1]==single[1] and abs((battery[0]+battery[2]-single[0]-single[2])/2-164)<2
for widget,app in [('Free space','Linux'),('Battery','OpenCode')]:
    a,b=bounds(widget),bounds(app);assert abs(a[0]+a[2]-b[0]-b[2])<=4
tap('Widgets');tap('Add widget');tap('Co-op');bounds('Co-op')
tap('Co-op',True);tap('1 × 2');tap('Co-op',True);tap('Remove');assert all(n.get('content-desc')!='Co-op' for n in tree())
x=(single[0]+single[2])//2;y=(single[1]+single[3])//2
call('shell','input','draganddrop',x,y,(battery[0]+battery[2])//2,y,600)
assert bounds('Free space')==battery and bounds('Battery')==single
tap('MOTE settings');tree();call('shell','input','keyevent',4);assert bounds('Battery')==single
reset();assert bounds('Resource monitor')==monitor and bounds('Clock')==clock
call('shell','rm','-f','/sdcard/mote-widgets.xml')
print('PASS: combined monitor, four columns aligned to pinned apps, resize, replace, add, remove, drag/swap, persistence and reset')
