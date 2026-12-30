"""Disposable English AVD only. Requires prepared Linux, default pins and bridge off."""
import subprocess, os, re, xml.etree.ElementTree as ET
from pathlib import Path

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output(adb+list(map(str,args)))
def shell(*args):return call('shell',*args)
def tree():
    shell('uiautomator','dump','/sdcard/mote-edit.xml')
    root=ET.fromstring(call('exec-out','cat','/sdcard/mote-edit.xml'))
    return {n.get('text') or n.get('content-desc'):n for n in root.iter('node')}
def center(name,ui):
    node=next((v for k,v in ui.items() if k and k.lower()==name.lower()),None)
    assert node is not None, 'Missing '+name
    l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
    return (l+r)//2,(t+b)//2
def tap(name):shell('input','tap',*center(name,tree()))
def home():shell('am','start','-W','-n','dev.mobileterminal/.HomeActivity')
def manage():tap('Widgets');tap('Home · OpenCode')
def submit(*commands):
    tap('Linux');tap('Open Linux');center('Enter',tree())
    for cmd in [*commands,'mote apply','exit']:
        shell('input','text',cmd.replace(' ','%s'));shell('input','keyevent',66)
    home()
def undo():manage();tap('Undo');tap('OK')

assert b'ranchu' in shell('getprop','ro.hardware')
home();start=tree();a=center('Linux',start);b=center('OpenCode',start);assert a[0]<b[0]
for source,dest in [(a,b),(b,a)]:
    shell('input','draganddrop',*source,*dest,520)
    assert center('Linux',tree())==dest,'drag'
    shell('am','force-stop','dev.mobileterminal');home();assert center('Linux',tree())==dest,'persistence'
print('PASS: drag, swap and restart',flush=True)
# Drop alongside the clock in the top row and back, crossing the monitor.
shell('input','draganddrop',*a,606,250,650)
top=center('Linux',tree());assert top[0]==606 and top[1]<325
shell('am','force-stop','dev.mobileterminal');home();assert center('Linux',tree())==top
shell('input','draganddrop',*top,*a,650);assert center('Linux',tree())==a
print('PASS: persistent free placement beside the clock',flush=True)
manage();tap('Enable')
draft=['mote home move ai 1','mote home rename ai MoteDraft','mote home shape ai circle']
submit(*draft);tap('Reject');assert center('Linux',tree())==a
submit(*draft,'mote home shape ai invalid');assert 'Changes rejected' in tree();tap('OK')
assert center('OpenCode',tree())==b
submit(*draft,'mote widget remove monitor');tap('Apply');applied=tree()
assert center('MoteDraft',applied)[0]==a[0] and 'Resource monitor' not in applied
undo();restored=tree();assert center('OpenCode',restored)==b and 'Resource monitor' in restored
print('PASS: Linux mote CLI, reject, invalid draft, apply and undo',flush=True)
# Render several pages, then drop in the partly filled row.
assert b'720x1280' in shell('wm','size') and b'320' in shell('wm','density')
more=['store','scanner','settings','monitor','console','sessions','link','com.android.calendar/com.android.calendar.AllInOneActivity',
      'com.android.deskclock/com.android.deskclock.DeskClock','com.android.email/com.android.email.activity.Welcome',
      'com.android.gallery3d/com.android.gallery3d.app.GalleryActivity']
submit(*['mote home pin '+item for item in more]);tap('Apply');x,y=center('Terminal',tree())
shell('input','draganddrop',x,y,718,y,2400)
page=tree();assert 'Terminal' in page and 'Linux' not in page
shell('am','force-stop','dev.mobileterminal');home()
page=tree();assert 'Linux' in page and 'Terminal' not in page
shell('input','swipe',600,y,110,y,245);assert 'Terminal' in tree()
undo();assert center('Terminal',tree())==center('Terminal',start)
manage();tap('Disable');shell('rm','-f','/sdcard/mote-edit.xml')
print('PASS: drop on partial page, restart, undo and disable')
