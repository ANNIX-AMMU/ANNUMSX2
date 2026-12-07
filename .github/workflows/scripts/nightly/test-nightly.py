"""Run with python3 .github/workflows/scripts/nightly/test-nightly.py."""
import base64
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPTS = Path(__file__).resolve().parent
SIGNING = SCRIPTS.parents[3] / "platforms/android/tools/with-nightly-signing.sh"
TARGET = "01f9b9dea8691071ed4bcb2481064715d36d943e"
ASSET = "ANNUMSX2-nightly-20261206-01f9b9dea8-Linux-arm64.AppImage"

FAKE_GH = """#!/usr/bin/env python3
import json, os, pathlib, sys
args = sys.argv[1:]
log = pathlib.Path('events')
with log.open('a') as events:
    events.write(' '.join(args) + '\\n')
case = os.environ['TEST_CASE']
events = log.read_text()
if args[:2] == ['release', 'create']:
    assert '--draft' in args and '--prerelease' in args
elif args[:2] == ['release', 'upload']:
    assert '--clobber' in args
    if case == 'upload-failed':
        sys.exit(1)
elif 'matching-refs' in ' '.join(args):
    print('[]')
elif args[:3] == ['api', '--method', 'PATCH']:
    assert 'draft=false' in args and 'prerelease=true' in args
    assert 'release upload' in events
elif 'assets?' in ' '.join(args):
    asset = json.loads(os.environ['TEST_ASSET'])
    if 'release upload' in events:
        if case == 'bad-digest':
            asset['digest'] = 'sha256:wrong'
        print(json.dumps([asset]))
    elif case == 'stale-draft':
        print('[{"name":"stale.zip"}]')
    else:
        print('[]')
elif 'releases?' in ' '.join(args):
    if case == 'lookup-failed':
        sys.exit(1)
    if 'release create' in events or case in ('published', 'stale-draft', 'retry'):
        print(json.dumps([{'id': 1, 'tag_name': 'nightly-20261206', 'draft': case != 'published',
                           'prerelease': True, 'target_commitish': os.environ['TARGET']}]))
    else:
        print('[]')
else:
    raise AssertionError(args)
"""


class NightlyTests(unittest.TestCase):
    def setUp(self):
        scratch = tempfile.TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.scratch = Path(scratch.name)
        self.env = dict(os.environ, RUNNER_TEMP=scratch.name,
                        PATH=f"{scratch.name}:{os.environ['PATH']}")

    def run_script(self, script, *args):
        return subprocess.run(["bash", str(script), *args], cwd=self.scratch,
                              env=self.env, capture_output=True, text=True)

    def test_publication(self):
        gh = self.scratch / "gh"
        gh.write_text(FAKE_GH)
        gh.chmod(0o755)
        data = b"test asset"
        (self.scratch / ASSET).write_bytes(data)
        self.env.update(GH_REPO="example/repo", TARGET=TARGET, TEST_ASSET=json.dumps(
            dict(name=ASSET, state="uploaded", size=len(data),
                 digest="sha256:" + hashlib.sha256(data).hexdigest())))
        for case in ("new", "retry", "published", "lookup-failed", "upload-failed",
                     "stale-draft", "bad-digest"):
            with self.subTest(case=case):
                self.env["TEST_CASE"] = case
                (self.scratch / "events").write_text("")
                (self.scratch / "notes").write_text("Test notes\n")
                result = self.run_script(SCRIPTS / "publish-release.sh",
                                         "nightly-20261206", TARGET, "Nightly", "notes", ASSET)
                events = (self.scratch / "events").read_text()
                published = case in ("new", "retry")
                self.assertEqual(result.returncode == 0, published, result.stderr)
                self.assertEqual("api --method PATCH" in events, published, events)
                self.assertEqual("release create" in events,
                                 case in ("new", "upload-failed", "bad-digest"), events)
                notes = (self.scratch / "notes").read_text()
                self.assertIn(ASSET, notes)
                self.assertIn("Android APK unavailable", notes)

    def test_recover_six_assets(self):
        fixtures = {
            "macos-arm64-sha[01f9b9dea8]": "app.tar.xz",
            "linux-arm64-appimage-sha[01f9b9dea8]": "app.AppImage",
            "linux-arm64-libretro-sha[01f9b9dea8]": "core.tar.zst",
            "linux-arm64-sdl-sha[01f9b9dea8]": "sdl.tar.zst",
            "windows-arm64-sha[01f9b9dea8]": "bin/app.exe",
            "ios-arm64": "app.ipa",
        }
        for directory, file in fixtures.items():
            path = self.scratch / "dl" / f"armsx2-{directory}" / file
            path.parent.mkdir(parents=True)
            path.write_text("fixture")
        result = self.run_script(SCRIPTS / "collect-assets.sh", "20261206", "01f9b9dea8")
        self.assertEqual(result.returncode, 0, result.stderr)
        names = {p.name.removeprefix("ANNUMSX2-nightly-20261206-01f9b9dea8-")
                 for p in (self.scratch / "out").iterdir()}
        self.assertEqual(names, {"macOS-arm64.tar.xz", "Linux-arm64.AppImage",
                                 "Linux-arm64-libretro-core.tar.zst",
                                 "Linux-arm64-SDL-handheld.tar.zst", "Windows-arm64.zip",
                                 "iOS-arm64.ipa"})

    def test_signing_inputs_and_cleanup(self):
        stores = []
        for alias in ("androiddebugkey", "testrelease"):
            path = self.scratch / f"{alias}.jks"
            subprocess.run(["keytool", "-genkeypair", "-keyalg", "RSA", "-keysize", "2048",
                            "-dname", "CN=Nightly Test", "-alias", alias, "-keystore", str(path),
                            "-storetype", "JKS", "-storepass", "android", "-keypass", "android"],
                           check=True, capture_output=True)
            stores.append(base64.encodebytes(path.read_bytes()).decode().replace("\n", "\r\n"))
        self.env.update(ROTATION_DEBUG_KS_B64=stores[0], ROTATION_RELEASE_KS_B64=stores[1],
                        ROTATION_RELEASE_KS_PASS="android", ROTATION_RELEASE_KEY_ALIAS="testrelease",
                        ROTATION_LINEAGE_B64="eA==")
        result = self.run_script(SIGNING, "bash", "-ec",
                                 'test -s "$ROTATION_DEBUG_KS" && test -s "$ROTATION_RELEASE_KS"'
                                 ' && test -s "$ROTATION_LINEAGE" && test -z "${ROTATION_LINEAGE_B64:-}"'
                                 ' && test "$(stat -c %a "$ROTATION_LINEAGE")" = 600')
        self.assertEqual(result.returncode, 0, result.stderr)
        result = self.run_script(SIGNING, "false")
        self.assertNotEqual(result.returncode, 0)
        self.env["ROTATION_LINEAGE_B64"] = "payload_should_not_log!"
        result = self.run_script(SIGNING, "true")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("NIGHTLY_LINEAGE_B64", result.stderr)
        self.assertNotIn(self.env["ROTATION_LINEAGE_B64"], result.stderr + result.stdout)
        self.env["ROTATION_LINEAGE_B64"] = "eA=="
        self.env["ROTATION_RELEASE_KEY_PASS"] = "bad_test_password"
        result = self.run_script(SIGNING, "true")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("NIGHTLY_RELEASE_KS_B64", result.stderr)
        self.assertNotIn("bad_test_password", result.stderr + result.stdout)
        self.env.pop("ROTATION_DEBUG_KS_B64")
        result = self.run_script(SIGNING, "true")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("NIGHTLY_DEBUG_KS_B64", result.stderr)
        self.assertFalse(list(self.scratch.glob("nightly-signing.*")))


if __name__ == "__main__":
    unittest.main()
