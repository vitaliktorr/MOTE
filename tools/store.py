"""Stage a reviewed, MOTE-signed app and refresh apps/index.json. No uploads."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile
from build import ROOT, get_sdk

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--java-home',required=True,type=Path)
parser.add_argument('--apk',required=True,type=Path)
parser.add_argument('--id',required=True)
args=parser.parse_args()
if not re.fullmatch('[a-z][a-z0-9-]{1,39}',args.id):parser.error('Expected lower case app ID')
apps=ROOT/'apps'
src=apps/args.id
if src.resolve()!=src.absolute():raise SystemExit('Expected a regular directory')
entry=json.loads((src/'app.json').read_text('utf-8'))
if not re.fullmatch(r'[\w .-]{1,50}',entry['name']) or any(not isinstance(entry[k],str) or len(entry[k])>400 for k in ('ru','en')):
    raise SystemExit('Check the name and descriptions')
_,tools=get_sdk();java=args.java_home/'bin';apk=args.apk.resolve()
if not 0<apk.stat().st_size<=32*1024*1024:raise SystemExit('APK size')
cert=subprocess.check_output([java/'keytool.exe','-exportcert','-keystore',ROOT/'local-debug.jks','-alias','pocket-debug','-storepass','android'])
info=subprocess.check_output([java/'java.exe','-jar',tools/'lib/apksigner.jar','verify','--print-certs',apk]).decode('utf-8')
if re.findall(r'certificate SHA-256 digest: ([0-9a-f]+)',info)!=[hashlib.sha256(cert).hexdigest()]:raise SystemExit('Expected MOTE signer')
with zipfile.ZipFile(apk) as z:
    if z.testzip() or any(n.lower().endswith(('activation.bin','mote-opencode.json','.jks','.key','.pem','.keystore')) for n in z.namelist()):raise SystemExit('Unexpected APK contents')
info=subprocess.check_output([tools/'aapt2.exe','dump','badging',apk]).decode('utf-8',errors='replace')
match=re.match(r"package: name='(dev\.mote\.[a-z][a-z0-9_]{0,59})' versionCode='([1-9][0-9]{0,8})' versionName='([0-9]{1,9}(?:\.[0-9]{1,9}){1,3})'",info)
if not match or 'launchable-activity:' not in info:raise SystemExit('Expected launchable dev.mote.<name> APK')
package,code,version=match.groups()
data=apk.read_bytes();digest=hashlib.sha256(data).hexdigest()
index=apps/'index.json';items=json.loads(index.read_text('utf-8'))['apps']
for old in items:
    if old['id']==args.id:
        if old['package']!=package or int(code)<old['code'] or (int(code)==old['code'] and old['sha256']!=digest):raise SystemExit('Keep package and increase versionCode before replacing a build')
    elif old['package']==package:raise SystemExit('Duplicate package')
record=dict(id=args.id,package=package,code=int(code),version=version,bytes=len(data),sha256=digest,**{k:entry[k] for k in ['name','ru','en']})
dest=src/f'{args.id}-{code}.apk'
if dest.is_symlink() or (dest.exists() and dest.read_bytes()!=data):raise SystemExit('Use a new versionCode')
items=[item for item in items if item['id']!=args.id]+[record]
text=json.dumps({'schema':1,'apps':sorted(items,key=lambda x:x['id'])},ensure_ascii=False,indent=2)+'\n'
if len(items)>100 or len(text.encode('utf8'))>128*1024:raise SystemExit('Catalog too large')
dest.write_bytes(data);index.write_bytes(text.encode('utf8'))
print(dest,digest)
