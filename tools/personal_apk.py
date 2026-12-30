"""Create a separate local-only APK from the unsigned standard build. Never publish this APK."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile
from mote_version import VERSION

ROOT=Path(__file__).resolve().parents[1]
ASSET='assets/mote-opencode.json'
MODELS=('gpt-6.3-astra','gpt-6.2-astra','gpt-6.2-sol','gpt-6.1-sol','gpt-6.1-terra')

def profile(key):
    models={}
    for model in MODELS:
        family,variant=model.rsplit('-',1)
        levels=['low','medium','high','xhigh','max']
        if model=='gpt-6.1-terra':levels.insert(0,'none')
        models[model]={
            'name':family.upper()+' '+variant.title(),
            'limit':{'context':1050000,'output':128000},
            'capabilities':{'tools':True,'reasoning':{'supported':True,'effort':levels}},
            'variants':[{'id':level,'settings':{'reasoningEffort':level}} for level in levels],
        }
    config={
        '$schema':'https://opencode.ai/config.json',
        'model':'xingchi/gpt-6.3-astra',
        'update':'disable',
        'policies':[{'action':'provider.use','resource':'*','effect':'deny'},
                    {'action':'provider.use','resource':'xingchi','effect':'allow'}],
        'providers':{'xingchi':{
            'name':'Xingchi',
            'package':'@opencode/ai/providers/openai/responses',
            'settings':{'baseURL':'https://api.xingchiapi.com/v1','apiKey':key,'transport':'http'},
            'body':{'store':False},
            'models':models,
        }},
    }
    return (json.dumps(config,indent=2)+'\n').encode()

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--java-home',required=True)
    p.add_argument('--reuse-previous',action='store_true',help='Reuse the local 0.4.1 personal profile without staging a plaintext key')
    args=p.parse_args()
    local=Path(os.environ['LOCALAPPDATA'])
    directory=local/'MOTE/private'
    tools=local/'PocketWorkbench/sdk/build-tools/35.0.0'
    java=Path(args.java_home)/'bin/java.exe'
    signer=[java,'-jar',tools/'lib/apksigner.jar']
    if args.reuse_previous:
        previous=directory/'MOTE-0.4.1-PRIVATE.apk'
        subprocess.run(signer+['verify',previous],check=True)
        with zipfile.ZipFile(previous) as z:
            secret=json.loads(z.read(ASSET))['providers']['xingchi']['settings']['apiKey'].encode('ascii')
    else:secret=(directory/'xingchi.key').read_bytes().strip()
    if not 16<=len(secret)<=512 or not all(33<=b<=126 for b in secret):
        raise SystemExit('Invalid local API key format')
    payload=profile(secret.decode('ascii'))
    unsigned=ROOT/'build/manual-pin/unsigned.apk'
    dest=directory/f'MOTE-{VERSION}-PRIVATE.apk'
    with zipfile.ZipFile(unsigned) as z:
        if ASSET in z.namelist() or 'assets/public-start' in z.namelist() or 'assets/activation.bin' not in z.namelist() or b'OpenCodeProfile;' not in z.read('classes.dex'):
            raise SystemExit('Rebuild the local APK with tools/build.py --pin first')
    with tempfile.TemporaryDirectory(dir=directory) as folder:
        tmp=Path(folder)
        shutil.copyfile(unsigned,tmp/'unsigned.apk')
        with zipfile.ZipFile(tmp/'unsigned.apk','a',zipfile.ZIP_DEFLATED) as z:z.writestr(ASSET,payload)
        subprocess.run([tools/'zipalign.exe','-f','-p','4',tmp/'unsigned.apk',tmp/'aligned.apk'],check=True)
        subprocess.run(signer+['sign','--ks',ROOT/'local-debug.jks','--ks-key-alias','pocket-debug',
            '--ks-pass','pass:android','--key-pass','pass:android','--out',tmp/'signed.apk',tmp/'aligned.apk'],check=True)
        subprocess.run(signer+['verify','--verbose',tmp/'signed.apk'],check=True)
        with zipfile.ZipFile(tmp/'signed.apk') as z:
            if z.testzip() or z.read(ASSET)!=payload:raise SystemExit('Personal APK verification failed')
        os.replace(tmp/'signed.apk',dest)
    print('Local only, contains a recoverable API key:',dest)

if __name__=='__main__':main()
