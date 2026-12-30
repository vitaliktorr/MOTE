"""Capture actual UI in the dedicated emulator, including our enabled IME. Never changes a phone."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser()
p.add_argument('--serial',required=True)
p.add_argument('--typing',action='store_true',help='Exercise real IME Caps and RU letter buttons before capture')
args=p.parse_args()
if not args.serial.startswith('emulator-'):
    raise SystemExit('Preview setup only allowed on a disposable emulator')
adb=[str(Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe'),'-s',args.serial]
def call(*command):
    return subprocess.check_output(adb+list(command))
def hierarchy():
    call('shell','uiautomator','dump','/sdcard/mobileterminal-ui.xml')
    return ET.fromstring(call('exec-out','cat','/sdcard/mobileterminal-ui.xml'))
def tap(text):
    node=next(n for n in hierarchy().iter('node') if text in (n.get('text'),n.get('content-desc')))
    left,top,right,bottom=map(int,re.findall(r'\d+',node.get('bounds')))
    call('shell','input','tap',str((left+right)//2),str((top+bottom)//2))
def type_with_ime():
    # Android 10's uiautomator dump omits IME windows. This dedicated AVD uses our
    # default 36dp rows; derive actual touch coordinates from the known layout/density.
    width,height=map(int,re.search(rb'(\d+)x(\d+)',call('shell','wm','size')).groups())
    density=int(re.search(rb'(\d+)',call('shell','wm','density')).group())/160
    top=height-256*density
    russian=False
    for key in ('e','c','h','o','space','Caps','o','k','Caps','ENTER','e','c','h','o','space','EN','п','р','и','в','е','т','Enter'):
        letters=['1234567890','йцукенгшщзхъ' if russian else 'qwertyuiop','фывапролджэ' if russian else 'asdfghjkl','ячсмитьбюё' if russian else 'zxcvbnm']
        rows=[[(x,1) for x in ('Esc','Tab','Ctrl','Alt','Shift','Caps','Del')]+[('ENTER',1.2)],
              [(x,1) for x in ('Home','End','PgUp','PgDn','←','↓','↑','→')]]
        rows += [[(x,1) for x in line] for line in letters[:-1]]
        rows += [[('⇧',1.25)]+[(x,1) for x in letters[-1]]+[('⌫',1.25)],
                 [('?123',1.1),('RU' if russian else 'EN',1.2),(',',.65),('space',2.6),('.',.65),('Enter',1.7)]]
        y=top+3*density
        for index,row in enumerate(rows):
            row_height=(30 if index<2 else 38)*density
            x=2*density;unit=(width-4*density)/sum(weight for _,weight in row)
            found=False
            for label,weight in row:
                if label==key:
                    call('shell','input','tap',str(round(x+unit*weight/2)),str(round(y+row_height/2)))
                    found=True
                    break
                x+=unit*weight
            if found:break
            y+=row_height
        if not found:raise RuntimeError('IME key not found: '+key)
        if key=='EN':russian=True
dest=ROOT/'docs/screenshots'
dest.mkdir(parents=True,exist_ok=True)
call('shell','am','start','-n','dev.mobileterminal/.HomeActivity')
hierarchy()
(dest/'home.png').write_bytes(call('exec-out','screencap','-p'))
tap('Terminal')
call('shell','input','text','uname%s-a')
call('shell','input','keyevent','66')
call('shell','ime','enable','dev.mobileterminal/.PocketIme')
call('shell','ime','set','dev.mobileterminal/.PocketIme')
call('shell','settings','put','secure','show_ime_with_hard_keyboard','1')
tap('Keyboard')
hierarchy()
if args.typing:
    type_with_ime()
    hierarchy()
(dest/'terminal-keyboard.png').write_bytes(call('exec-out','screencap','-p'))
if args.typing:
    # Return the dedicated 720x1280 AVD to the English layout for the next run.
    call('shell','input','tap','155','1235')
print(dest)
