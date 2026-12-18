"""Exercises the actual staging/verification entry points with local fixtures."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPTS = Path(__file__).resolve().parent
VERSION = "2.8.5"
SHA = "0" * 39 + "1"
APKS = [
    f"ANNUMSX2-{VERSION}-{tier}.apk"
    for tier in ("legacy-armv8.0-sdk26", "a11-armv8.2-sdk30",
                 "a13-armv8.2-sdk33", "a15-armv8.2-sdk35")
]
LINUX = f"ANNUMSX2-{VERSION}-Linux-arm64.AppImage"
FAKE_GH = r"""#!/usr/bin/env python3
import hashlib, json, os, pathlib, sys

args = sys.argv[1:]
with open("events", "a") as events:
    events.write(json.dumps(args) + "\n")
state = pathlib.Path("state.json")
assets = json.loads(state.read_text())
scenario = os.environ["SCENARIO"]
if args[0] == "api":
    url = next(arg for arg in args if arg.startswith("repos/"))
    if "/git/ref/tags/" in url:
        print(os.environ["TARGET"] if scenario != "wrong-commit" else "1" * 40)
    elif "/releases/1/assets?" in url:
        if scenario == "wrong-order" and sum(x["name"].endswith(".apk") for x in assets) == 4:
            assets.reverse()
        if scenario == "wrong-digest":
            for x in assets:
                if x["name"].endswith(".AppImage"):
                    x["digest"] = "sha256:wrong"
        print(json.dumps(assets))
    elif "/releases?" in url:
        assert scenario != "lookup-failed"
        print("[]")  # first page
        print(json.dumps([{"id": 1, "tag_name": os.environ["VERSION"],
                           "draft": scenario != "published", "prerelease": False}]))
    else:
        raise AssertionError(args)
elif args[:2] == ["release", "delete-asset"]:
    assets = [x for x in assets if x["name"] != args[3]]
    state.write_text(json.dumps(assets))
elif args[:2] == ["release", "upload"]:
    file = pathlib.Path(args[3])
    if "--clobber" in args:
        assets = [x for x in assets if x["name"] != file.name]
    assert not any(x["name"] == file.name for x in assets), args
    data = file.read_bytes()
    assets.append({"name": file.name, "size": len(data), "state": "uploaded",
                   "digest": "sha256:" + hashlib.sha256(data).hexdigest()})
    state.write_text(json.dumps(assets))
else:
    raise AssertionError(args)  # Publishing would be invalid.
"""


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        t = tempfile.TemporaryDirectory()
        self.addCleanup(t.cleanup)
        self.root = Path(t.name)
        self.env = dict(os.environ, GH_REPO="sample/repo", TARGET=SHA,
                        VERSION=VERSION, PATH=f"{self.root}:{os.environ['PATH']}")
        self.write_executable(self.root / "gh", FAKE_GH)
        self.out = self.root / "out"
        self.out.mkdir()
        for name in (*APKS, LINUX):
            (self.out / name).write_bytes(name.encode())

    @staticmethod
    def write_executable(path, source):
        path.write_text(source)
        path.chmod(0o755)

    def stage(self, scenario="ok", android="true", existing=()):
        self.env["SCENARIO"] = scenario
        (self.root / "state.json").write_text(json.dumps([{"name": name} for name in existing]))
        (self.root / "events").write_text("")
        result = subprocess.run(
            ["bash", SCRIPTS / "stage-assets.sh", VERSION, SHA, android, self.out],
            cwd=self.root, env=self.env, capture_output=True, text=True)
        events = [json.loads(line) for line in (self.root / "events").read_text().splitlines()]
        writes = [args for args in events if args[0] == "release"]
        return result, writes

    def test_restage_expected_apks_preserves_unrelated_assets_and_legacy_first(self):
        r, writes = self.stage(existing=("extra.zip", *reversed(APKS)))
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("was not published", r.stdout)
        self.assertEqual([Path(args[3]).name for args in writes if args[1] == "upload"], APKS + [LINUX])
        assets = json.loads((self.root / "state.json").read_text())
        self.assertEqual([asset["name"] for asset in assets], ["extra.zip", *APKS, LINUX])

    def test_linux_only_keeps_all_manual_assets(self):
        r, writes = self.stage(android="false", existing=("manual.apk", "notes.txt", LINUX))
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual([x[1] for x in writes], ["upload"])
        assets = json.loads((self.root / "state.json").read_text())
        self.assertEqual([asset["name"] for asset in assets], ["manual.apk", "notes.txt", LINUX])

    def test_refuses_to_write_if_inputs_unsafe(self):
        for scenario, names in (("published", ()), ("wrong-commit", ()),
                                ("lookup-failed", ()), ("ok", ("unknown.apk",))):
            with self.subTest(scenario=scenario, names=names):
                r, writes = self.stage(scenario, existing=names)
                self.assertNotEqual(r.returncode, 0)
                self.assertEqual(writes, [])
        (self.out / APKS[0]).write_bytes(b"")
        r, writes = self.stage()
        self.assertNotEqual(r.returncode, 0)
        self.assertEqual(writes, [])

    def test_rejects_remote_digest_or_order_disagreement(self):
        for scenario in ("wrong-digest", "wrong-order"):
            with self.subTest(scenario=scenario):
                r, _ = self.stage(scenario)
                self.assertNotEqual(r.returncode, 0)
                self.assertIn("Do not publish", r.stderr)

    def test_verify_apk_metadata_alignment_and_signature(self):
        bt = self.root / "android" / "build-tools" / "37.0.0"
        bt.mkdir(parents=True)
        self.write_executable(bt / "aapt2", "#!/bin/sh\nprintf '%s\\n' \"$TEST_PACKAGE\" \"$TEST_MIN\"\n")
        self.write_executable(bt / "zipalign", '#!/bin/sh\n[ "$1 $2 $3 $4" = "-c -P 16 4" ]\n')
        self.write_executable(bt / "apksigner", '#!/bin/sh\n[ "$1" = verify ] && [ -z "${FAIL_SIGNATURE:-}" ]\n')
        env = dict(self.env, ANDROID_HOME=str(self.root / "android"),
                   TEST_PACKAGE="package: name='com.armsx2' versionCode='500' versionName='2.8.5'",
                   TEST_MIN="sdkVersion:'26'")
        command = ["bash", SCRIPTS / "verify-update-apk.sh", self.out / APKS[0],
                   "com.armsx2", "500", VERSION, "26"]
        good = subprocess.run(command, env=env, capture_output=True)
        self.assertEqual(good.returncode, 0, good.stderr)
        for altered in (
            {"TEST_PACKAGE": env["TEST_PACKAGE"].replace("com.armsx2", "com.armsx2.nightly")},
            {"TEST_PACKAGE": env["TEST_PACKAGE"].replace("500", "499")},
            {"TEST_MIN": "sdkVersion:'30'"}, {"FAIL_SIGNATURE": "1"},
        ):
            bad = subprocess.run(command, env=env | altered, capture_output=True)
            self.assertNotEqual(bad.returncode, 0)


if __name__ == "__main__":
    unittest.main()
