"""Prepare a standard APK for GitHub Releases. Upload only on explicit --publish."""
import argparse
import getpass
import hashlib
import io
import http.client
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import zipfile
from mote_version import CODE, VERSION, STANDARD_APK, TAG

ROOT=Path(__file__).resolve().parents[1]
BETA=VERSION not in ('1.0.0','2.0.0')
TITLE='MOTE '+VERSION+(' — бета' if BETA else ' — релиз')
if TAG!='v'+VERSION:TITLE+=f' · дополнение {CODE}'

def check_public_apk(z):
    names=z.namelist()
    blocked=('activation.bin','mote-opencode.json','.key','.jks','.keystore','.p12','.pem','.apk')
    if 'assets/mote-source.zip' in names:
        with zipfile.ZipFile(io.BytesIO(z.read('assets/mote-source.zip'))) as tree:
            if tree.testzip() or any(n.lower().endswith(blocked) or n.startswith('/') or '..' in n.split('/') for n in tree.namelist()):
                raise SystemExit('Invalid embedded source tree')
    if (z.testzip() or len(names)!=len(set(names)) or any(n.lower().endswith(blocked) for n in names)
            or 'assets/public-start' not in names or z.read('assets/public-start')!=b'MOTE'):
        raise SystemExit('Not a public build')

def publish_with_gh(repo,dest,digest,size):
    """Use an existing GitHub CLI login; credentials stay with gh."""
    tag=TAG
    def cli(*args):
        return subprocess.check_output(args,cwd=ROOT,encoding='utf-8').strip()
    def api(path,*args):
        return json.loads(cli('gh','api','--hostname','github.com','repos/'+repo+path,*args))
    def check_remote():
        meta=api('')
        if meta.get('private') is not (repo.lower()!='vitaliktorr/mote') or meta.get('full_name','').lower()!=repo.lower():
            raise SystemExit('Unexpected repository or visibility')
        if not meta.get('permissions',{}).get('push'):raise SystemExit('Write access required')
        return meta
    if cli('git','status','--porcelain'):raise SystemExit('Commit and push the reviewed source before releasing')
    sha=cli('git','rev-parse','HEAD')
    meta=check_remote()
    if api('/commits/'+meta['default_branch'])['sha']!=sha:raise SystemExit('Default branch must match local HEAD')
    if api('/git/matching-refs/tags/'+tag):raise SystemExit('Check existing tags before publishing')
    slug='github.com/'+repo
    notes=ROOT/'docs'/('release-'+tag[1:]+'.md')
    changes=notes.read_text(encoding='utf-8').strip()+'\n\n' if notes.exists() else ''
    cli('gh','release','create',tag,'--repo',slug,'--draft','--target',sha,'--title',TITLE,
        *(['--prerelease'] if BETA else []),'--notes',changes+digest,str(dest))
    release=json.loads(cli('gh','release','view',tag,'--repo',slug,'--json','databaseId,isDraft,tagName,targetCommitish'))
    endpoint='/releases/'+str(int(release['databaseId']))
    draft=api(endpoint)
    assets=draft['assets']
    if (not draft['draft'] or draft['prerelease']!=BETA or draft['name']!=TITLE or draft['tag_name']!=tag or draft['target_commitish']!=sha or len(assets)!=1
        or assets[0]['name']!=dest.name or assets[0]['size']!=size or assets[0].get('digest')!=digest):
        raise SystemExit('Draft metadata mismatch; inspect it on GitHub')
    if check_remote()['id']!=meta['id']:raise SystemExit('Repository changed; left as draft')
    result=api(endpoint,'--method','PATCH','-F','draft=false','-f','make_latest='+('false' if BETA else 'true'))
    if result['draft'] or result['prerelease']!=BETA or (not BETA and api('/releases/latest')['id']!=draft['id']):raise SystemExit('Check release on GitHub')
    print('Published',repo,tag,sha)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--java-home',required=True)
    parser.add_argument('--publish',metavar='OWNER/REPO',help='Publish a verified public build; the official channel requires --gh')
    parser.add_argument('--gh',action='store_true',help='Use GitHub CLI login and require the default branch to match the local commit')
    opts=parser.parse_args()
    apk=ROOT/'dist'/STANDARD_APK
    sdk=Path(os.environ['LOCALAPPDATA'])/'PocketWorkbench/sdk/build-tools/35.0.0'
    java=Path(opts.java_home)/'bin/java.exe'
    subprocess.run([java,'-jar',sdk/'lib/apksigner.jar','verify',apk],check=True)
    with zipfile.ZipFile(apk) as z:
        check_public_apk(z)
    info=subprocess.check_output([sdk/'aapt2.exe','dump','badging',apk]).decode('utf-8',errors='replace')
    match=re.match(r"package: name='dev.mobileterminal' versionCode='([1-9][0-9]*)' versionName='([0-9.]+)'",info)
    if not match:raise SystemExit('Unexpected package')
    code,version=match.groups()
    if int(code)!=CODE or version!=VERSION:raise SystemExit('Build version mismatch')
    dest=ROOT/f'dist/MOTE-{code}.apk'
    shutil.copyfile(apk,dest)
    data=dest.read_bytes();digest='sha256:'+hashlib.sha256(data).hexdigest()
    print(dest,digest)
    if not opts.publish:return
    repo=opts.publish
    if not re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9-]{0,38}/[a-zA-Z0-9_][a-zA-Z0-9._-]{0,99}',repo):raise SystemExit('Use owner/repo')
    if opts.gh:return publish_with_gh(repo,dest,digest,len(data))
    if not sys.stdin.isatty():raise SystemExit('Use an interactive local console')
    token=getpass.getpass('GitHub publisher token (Contents: write on this repo only): ')
    def request(method,path,body=None,upload=False):
        host='uploads.github.com' if upload else 'api.github.com'
        headers={'User-Agent':'MOTE-local-release','Authorization':'Bearer '+token,'Accept':'application/vnd.github+json'}
        if body is not None:
            headers['Content-Type']='application/vnd.android.package-archive' if upload else 'application/json'
            if not upload:body=json.dumps(body).encode()
        conn=http.client.HTTPSConnection(host,timeout=45)
        try:
            conn.request(method,'/repos/'+repo+path,body,headers)
            response=conn.getresponse()
            if response.status not in (200,201):raise SystemExit(f'GitHub HTTP {response.status}. Check permissions, tags and drafts.')
            return json.loads(response.read(1024*1024))
        finally:conn.close()
    meta=request('GET','')
    if meta.get('private') is not True or meta.get('full_name','').lower()!=repo.lower():raise SystemExit('Private repository required')
    draft=request('POST','/releases',{'draft':True,'tag_name':TAG,'name':TITLE,'prerelease':BETA})
    endpoint='/releases/'+str(int(draft['id']))
    uploaded=request('POST',endpoint+'/assets?name='+dest.name,data,True)
    if uploaded.get('digest')!=digest or uploaded.get('size')!=len(data):raise SystemExit('Asset mismatch; left as draft')
    if request('GET','').get('private') is not True:raise SystemExit('Visibility changed; left as draft')
    request('PATCH',endpoint,{'draft':False,'make_latest':'false' if BETA else 'true'})
    print('Published',repo,TAG)

if __name__=='__main__':main()
