"""API 29 disposable English emulator, bridge off, Debian and OpenCode installed. No model input."""
import os, re, subprocess, xml.etree.ElementTree as ET
from pathlib import Path

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output(adb+list(map(str,args)))
def shell(*args):return call('shell',*args)
def home():shell('am','start','-W','-n','dev.mobileterminal/.HomeActivity')
def tree():
    shell('uiautomator','dump','/sdcard/mote-workbench.xml')
    data=call('exec-out','cat','/sdcard/mote-workbench.xml')
    return {n.get('text') or n.get('content-desc'):n for n in ET.fromstring(data).iter('node')}
def find(label):
    for _ in range(3):
        n=next((n for k,n in tree().items() if k and re.sub(r' (ON|OFF)$','',k).casefold()==label.casefold()),None)
        if n is not None:return n
    raise AssertionError('Missing '+label)
def tap(label):
    if label=='Save' and not any(k and k.casefold()=='save' for k in tree()):shell('input','swipe',350,960,350,390,280)
    l,t,r,b=map(int,re.findall(r'\d+',find(label).get('bounds')))
    shell('input','tap',(l+r)//2,(t+b)//2)
def bridge():tap('Widgets');tap('Home · OpenCode')
def fixture(stage):
    result=shell('am','instrument','-w','-r','-e','upgrade',stage,'dev.mobileterminal.tests/dev.mobileterminal.WorkbenchInstrumentation')
    assert b'PASS:' in result,result

if __name__=='__main__':
    assert b'ranchu' in shell('getprop','ro.hardware')
    home();bridge();tap('Enable');find('Widgets');fixture('live-fixture')
    home();find('Change Home screen?');tap('Apply');find('42 / 0');tap('Add');find('42 / 1')
    print('PASS: real Debian CLI, approval, JSON and native counter',flush=True)
    tap('WorkbenchFixture11');tap('OK');find('WorkbenchFixture11 / index.html');home();find('42 / 1')
    tap('Code');find('Minimize');find('Esc');tap('Minimize');find('42 / 1')
    tap('Code');tap('Minimize');find('42 / 1')
    print('PASS: project shortcut, local preview, Home OpenCode panel and resume',flush=True)
    tap('Linux');tap('Stop Linux');tap('Stop');home();bridge();tap('Undo');tap('OK');find('Widgets')
    ui=tree();assert 'TestPanel' not in ui and 'WorkbenchFixture11' not in ui
    bridge();tap('Disable');find('Widgets');fixture('live-clean')
    home();tap('MOTE settings');tap('Updates · GitHub');label='Include beta versions'
    assert find(label).get('checked')=='false';tap(label);tap('Save');home();tap('MOTE settings');tap('Updates · GitHub')
    assert find(label).get('checked')=='true';tap(label);tap('Save');home();shell('rm','-f','/sdcard/mote-workbench.xml')
    print('PASS: undo, disable, beta channel persistence and restore')
