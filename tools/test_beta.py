"""Smoke tests for the English disposable API 29 AVD. Never output QR secrets."""
import os, re, subprocess, uuid, xml.etree.ElementTree as ET
from pathlib import Path

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output(adb+list(map(str,args)))
def shell(*args):return call('shell',*args)
def home():shell('am','start','-W','-n','dev.mobileterminal/.HomeActivity')
def tree():
    shell('uiautomator','dump','/sdcard/mote-beta.xml')
    return {n.get('text') or n.get('content-desc'):n for n in ET.fromstring(call('exec-out','cat','/sdcard/mote-beta.xml')).iter('node')}
def tap(label,hold=False):
    for _ in range(4):
        node=next((n for k,n in tree().items() if k and re.fullmatch(label,k,re.I)),None)
        if node is not None:
            l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')));x=(l+r)//2;y=(t+b)//2
            shell('input',*(['swipe',x,y,x,y,780] if hold else ['tap',x,y]));return
        shell('input','swipe',350,915,350,420,250)
    raise AssertionError('Missing '+label)
def qr():
    ui=tree()
    if 'Wi-Fi address' in ui:tap(r'\d+\.\d+\.\d+\.\d+');ui=tree()
    assert 'MOTE QR' in ui and any('TLS' in key for key in ui)
    shell('input','keyevent',4)

assert b'ranchu' in shell('getprop','ro.hardware')
home();tap('MOTE settings');assert 'MOTE version · 1.0.1 · beta · #11' in tree()
shell('pm','grant','dev.mobileterminal','android.permission.CAMERA')
try:
    home();tap('All apps');tap('Scanner');assert 'Point the camera at the MOTE QR code' in tree()
    tap('Back to paste link');tap('Transfer MOTE data');tap('MOTE and keyboard settings');tap('Next');tap('Show QR code');qr()
    print('PASS: Settings version, drawer scanner, settings offer and cancel',flush=True)
    home();tap('OpenCode',True);tap('Share');qr()
    home();tap('Resource monitor',True);tap('Share');qr()
    print('PASS: shortcut and monitor offers',flush=True)
    home();tap('Projects');tap('MOTE source · OpenCode');tap('Extract');assert 'Open in OpenCode' in tree()
    name='Tile'+uuid.uuid4().hex[:3]
    home();tap('Projects');tap(r'\+ Mini-app and widget');shell('input','text',name);tap('OK');tap('Apply widget');tap('Apply')
    assert name in tree();tap(name);tap('OK');assert name+' / index.html' in tree()
    home();tap(name,True);tap('Share');tap('Show QR code');qr()
    home();tap(name,True);tap('Remove from Home');assert name not in tree()
    print('PASS: editable source, mini-app, custom widget, open/share/unpin',flush=True)
    home();tap('Projects');tap('▦  '+name,True);tap('Add to Home');tap(name);tap('index.html',True);tap('Add to Home')
    tap('index.html',True);tap('Share');tap('Show QR code');qr()
    home();tap('index.html');assert name+' / index.html' in tree()
    home();tap('index.html',True);tap('Remove from Home');tap(name,True);tap('Remove from Home')
    print('PASS: project folder and file pin, open, share and remove',flush=True)
finally:
    shell('pm','revoke','dev.mobileterminal','android.permission.CAMERA');shell('rm','-f','/sdcard/mote-beta.xml')
