"""Optional pinned official Google tool downloads, verified before extraction."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import os
from pathlib import Path
import urllib.request
import zipfile

CACHE = Path(os.environ['LOCALAPPDATA']) / 'PocketWorkbench/sdk'
p = argparse.ArgumentParser()
p.add_argument('--ndk', action='store_true', help='~782 MB; native ARM64/x86_64 compiler')
p.add_argument('--emulator', action='store_true', help='~1.15 GB; emulator + Android 10 x86_64')
args = p.parse_args()
jobs = [('platform-tools_r37.0.4-win.zip','1f41bf0a29e264e62226a9800c7e5b7c0f2b39e8',CACHE,'platform-tools/adb.exe')]
if args.ndk:
    jobs.append(('android-ndk-r27c-windows.zip','ac5f7762764b1f15341094e148ad4f847d050c38',CACHE,'android-ndk-r27c/ndk-build.cmd'))
if args.emulator:
    jobs += [('emulator-windows_x64-17302827.zip','8387a3414862a471f512255f4370c9263b76e984',CACHE,'emulator/emulator.exe'),
             ('sys-img/android/x86_64-29_r08-windows.zip','e4b798d6fcddff90d528d74ef22ce3dd4a2ca798',CACHE/'system-images/android-29/default','x86_64/system.img')]

def get(job):
    relative, digest, dest, marker = job
    if (dest/marker).exists():
        print('Already installed:',marker,flush=True)
        return
    CACHE.mkdir(parents=True,exist_ok=True)
    archive = CACHE/relative.rsplit('/',1)[-1]
    if not archive.exists():
        print('Downloading',relative,flush=True)
        part = archive.with_suffix('.zip.part')
        urllib.request.urlretrieve('https://dl.google.com/android/repository/'+relative,part)
        part.replace(archive)
    with archive.open('rb') as source:
        actual = hashlib.file_digest(source,'sha1').hexdigest()
    if actual != digest:
        raise RuntimeError('Google archive checksum mismatch: '+str(archive))
    dest.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(archive) as z:
        z.extractall(dest)
    print('Ready:',dest/marker,flush=True)

with ThreadPoolExecutor(max_workers=3) as pool:
    list(pool.map(get,jobs))
