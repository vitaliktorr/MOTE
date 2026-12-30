"""Set up a local first-launch PIN verifier for a new build environment."""
import getpass
import hashlib
import os
import re
import secrets
import sys
from pathlib import Path

if not sys.stdin.isatty():
    raise SystemExit('Run in an interactive terminal')
dest=Path(os.environ['LOCALAPPDATA'])/'MOTE/private/activation.bin'
dest.parent.mkdir(parents=True,exist_ok=True)
if dest.exists():raise SystemExit('Activation verifier already exists')
pin=getpass.getpass('Six digit first-launch PIN: ')
if not re.fullmatch('[0-9]{6}',pin) or pin!=getpass.getpass('Confirm PIN: '):raise SystemExit('Invalid PIN or mismatch')
salt=secrets.token_bytes(16)
with dest.open('xb') as out:
    out.write(salt+hashlib.pbkdf2_hmac('sha256',pin.encode('ascii'),salt,210000,32))
print('Activation verifier saved outside source tree')
