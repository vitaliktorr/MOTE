"""Co-op UI on the disposable English AVD. Never copy or log live group secrets."""
import os,re,subprocess,xml.etree.ElementTree as ET
from pathlib import Path

adb=[Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/platform-tools/adb.exe','-s','emulator-5580']
def call(*args):return subprocess.check_output(adb+list(map(str,args)))
def shell(*args):return call('shell',*args)
def tree():
    shell('uiautomator','dump','/sdcard/mote-invite.xml')
    root=ET.fromstring(call('exec-out','cat','/sdcard/mote-invite.xml'))
    return {n.get('text') or n.get('content-desc'):n for n in root.iter('node')}
def tap(label):
    for attempt in range(3):
        ui=tree();node=next((n for k,n in ui.items() if k and re.fullmatch(label,k,re.I)),None)
        if node is not None and node.get('enabled')=='true':
            l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
            shell('input','tap',(l+r)//2,(t+b)//2);return
        shell('input','swipe','340','940','340','400','240')
    raise AssertionError('Missing '+label)
def clear():
    shell('pm','revoke',package,permission)
    if int(shell('getprop','ro.build.version.sdk'))>=30:
        shell('pm','clear-permission-flags',package,permission,'user-set','user-fixed')

package='dev.mobileterminal';permission='android.permission.CAMERA'
assert b'ranchu' in shell('getprop','ro.hardware')
link='mote://coop/join#coop2:192.168.1.7/'+'A'*43+'/'+'B'*24
clear()
try:
    shell('am','start','-W','-a','android.intent.action.VIEW','-d',"'"+link+"'",package)
    ui=tree();assert 'Join this group?' in ui and not any('B'*24 in k for k in ui)
    assert any('Host: 192.168.1.7' in k for k in ui)
    tap('Cancel');tap('Scan QR code');tap('Don.t allow|Deny');assert 'Review invitation' in tree()
    print('PASS: link preview, no auto-connect, camera refusal and paste fallback',flush=True)
    tap('Scan QR code');tap('Allow|While using the app|Only this time');ui=tree()
    if 'Back to paste link' in ui:
        tap('Back to paste link');print('PASS: camera preview opened and closed',flush=True)
    else:
        assert 'Review invitation' in ui;print('Camera unavailable, returned to paste',flush=True)
    shell('input','swipe',350,350,350,970,200);tap('Create group');tap(r'\d+\.\d+\.\d+\.\d+')
    tap('Show QR code');assert any(k.startswith('Co-op · TLS') for k in tree())
    tap('OK');tap('Close group');assert 'Create group' in tree()
    print('PASS: host QR, close group')
finally:
    clear();shell('rm','-f','/sdcard/mote-invite.xml')
