"""Offline regression tests for the public APK guard and GitHub release channels."""
import io
import json
from pathlib import Path
import unittest
from unittest.mock import patch
import zipfile

import release


class ReleaseTest(unittest.TestCase):
    def test_public_assets(self):
        for extra in ('', 'activation.bin', 'mote-opencode.json', 'xingchi.key', 'local.jks', 'nested.apk'):
            with self.subTest(extra=extra), io.BytesIO() as data:
                with zipfile.ZipFile(data, 'w') as z:
                    z.writestr('assets/public-start', b'MOTE')
                    if extra:
                        z.writestr('assets/' + extra, b'fixture')
                with zipfile.ZipFile(data) as z:
                    if extra:
                        with self.assertRaises(SystemExit):
                            release.check_public_apk(z)
                    else:
                        release.check_public_apk(z)

    def test_stable_and_beta(self):
        repo = 'vitaliktorr/MOTE'
        meta = dict(id=1, private=False, full_name=repo, default_branch='main', permissions=dict(push=True))
        sha = 'a' * 40
        asset = dict(name=f'MOTE-{release.CODE}.apk', digest='sha256:' + 'b' * 64, size=42)
        for beta in (True, False):
            with self.subTest(beta=beta), patch.object(release, 'BETA', beta):
                draft = dict(id=9, draft=True, prerelease=beta, name=release.TITLE, tag_name=release.TAG,
                             target_commitish=sha, assets=[asset])
                responses = ['', sha] + [json.dumps(item) for item in (
                    meta, dict(sha=sha), [], {}, dict(databaseId=9), draft, meta,
                    dict(draft=False, prerelease=beta), dict(id=9))]
                with patch.object(release.subprocess, 'check_output', side_effect=responses) as cli, patch('builtins.print'):
                    release.publish_with_gh(repo, Path(asset['name']), asset['digest'], asset['size'])
                calls = [call.args[0] for call in cli.call_args_list]
                create = next(args for args in calls if 'create' in args)
                publish = next(args for args in calls if 'PATCH' in args)
                self.assertIn('--draft', create)
                self.assertIn(release.TAG, create)
                self.assertEqual('--prerelease' in create, beta)
                self.assertIn('make_latest=' + str(not beta).lower(), publish)

    def test_nested_source(self):
        with io.BytesIO() as data, io.BytesIO() as source:
            with zipfile.ZipFile(source,'w') as z:
                z.writestr('nested/local.jks',b'fixture')
            with zipfile.ZipFile(data,'w') as z:
                z.writestr('assets/public-start',b'MOTE')
                z.writestr('assets/mote-source.zip',source.getvalue())
            with zipfile.ZipFile(data) as z, self.assertRaises(SystemExit):
                release.check_public_apk(z)


if __name__ == '__main__':
    unittest.main()
