"""Corresponding sources without local keys, binaries, caches, credentials or user data."""
from pathlib import Path
import zipfile
from mote_version import VERSION

ROOT = Path(__file__).resolve().parents[1]
dest = ROOT/f'dist/MobileTerminal-{VERSION}-source.zip'
dest.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED) as z:
    for folder in ('app','apps','third_party','tools','tests','docs'):
        for f in (ROOT/folder).rglob('*'):
            if folder=='apps' and f.suffix=='.apk':continue
            if f == ROOT/'docs/NEXT.md':continue  # local development notes
            if f.is_file() and '__pycache__' not in f.parts:
                if f.resolve()!=f.absolute() or f.name.lower().startswith('.env') or f.name.lower().endswith(('activation.bin','mote-opencode.json','.key','.jks','.keystore','.apk','.pem','.p12','.pyc')):
                    raise SystemExit('Unexpected private or generated file: '+str(f.relative_to(ROOT)))
                z.write(f,'mobileterminal/'+f.relative_to(ROOT).as_posix())
    for name in ('README.md','BUILD.md','NOTICE.md','AGENTS.md','.gitignore'):
        z.write(ROOT/name,'mobileterminal/'+name)
print(dest)
