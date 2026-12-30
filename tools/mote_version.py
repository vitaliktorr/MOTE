"""Shared Android manifest version and local artifact names."""
CODE = 11
VERSION = '1.0.1'
TAG = 'v1.0.1-build.11' if (VERSION, CODE) == ('1.0.1', 11) else 'v' + VERSION
STANDARD_APK = f'MobileTerminal-{VERSION}-debug.apk'
