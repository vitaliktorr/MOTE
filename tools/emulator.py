"""Dedicated disposable Android 10 x86_64 AVD; never uses a personal device or AVD."""
import os
from pathlib import Path
import subprocess

sdk = Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk'
home = Path(os.environ['LOCALAPPDATA'])/'Temp/opencode/mobileterminal-avd'
avd = home/'MobileTerminalApi29.avd'
avd.mkdir(parents=True,exist_ok=True)
(home/'MobileTerminalApi29.ini').write_text('avd.ini.encoding=UTF-8\npath='+str(avd)+'\ntarget=android-29\n',encoding='utf-8')
config = avd/'config.ini'
if not config.exists():
    config.write_text('''avd.ini.encoding=UTF-8
AvdId=MobileTerminalApi29
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=2
hw.ramSize=2048
hw.lcd.width=720
hw.lcd.height=1280
hw.lcd.density=320
hw.keyboard=yes
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
disk.dataPartition.size=2G
showDeviceFrame=no
tag.id=default
image.sysdir.1=system-images/android-29/default/x86_64/
''',encoding='utf-8')
env=dict(os.environ,ANDROID_SDK_ROOT=str(sdk),ANDROID_HOME=str(sdk),ANDROID_AVD_HOME=str(home))
subprocess.run([str(sdk/'emulator/emulator.exe'),'-avd','MobileTerminalApi29','-no-window','-no-audio',
                '-no-boot-anim','-no-snapshot','-gpu','swiftshader_indirect','-no-metrics','-port','5580'],env=env,check=True)
