"""Verify standalone identity, every native library and all packaged DEX invokes."""
from pathlib import Path
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import zipfile
from audit_dex import audit

apk = Path(sys.argv[1]).resolve()
tools = Path(sys.argv[2]).resolve()
suffix = '.exe' if sys.platform == 'win32' else ''
manifest = subprocess.run([str(tools / ('aapt' + suffix)), 'dump', 'badging', str(apk)],
                          capture_output=True, text=True, check=True).stdout
for expected in ("name='org.ncaanext.android'", "versionCode='11'", "versionName='0.4.0-settings'",
                 "application-label:'NCAA NEXT 27'", "launchable-activity: name='com.armsx2.BootSplashActivity'"):
    assert expected in manifest, expected
assert 'application-debuggable' not in manifest
baseline = json.loads((Path(__file__).resolve().parents[1] / 'baseline/rc4.json').read_text())
texture_metadata = json.loads((Path(__file__).resolve().parents[1] / 'frontend/assets/next-textures-v17.1.json').read_text())
reports = {}
with zipfile.ZipFile(apk) as z, tempfile.TemporaryDirectory() as tmp:
    texture_manifest = z.read('assets/next-textures-v17.1.tsv')
    assert hashlib.sha256(texture_manifest).hexdigest() == texture_metadata['manifest_sha256']
    assert len(texture_manifest.splitlines()) == texture_metadata['file_count'] == 55640
    iso_manifest = z.read('assets/next-iso-v17.1.tsv')
    assert hashlib.sha256(iso_manifest).hexdigest() == '969c2b84df9689ecf3d1c88a961c19953dc3d412d5a9557093c45efdf434d458'
    assert len(iso_manifest.splitlines()) == 101
    actual = {n: hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')}
    native_match = actual == baseline['native_sha256']
    if '--rebuilt-native' in sys.argv[3:]:
        assert actual.keys() == baseline['native_sha256'].keys(), 'Unexpected native library set'
    else:
        assert native_match, 'Standalone native binaries differ from verified RC4'
    assert not any(n.lower().endswith('.iso') or (n.startswith('assets/bios/') and n.lower().endswith(('.bin', '.rom'))) for n in z.namelist())
    for name in z.namelist():
        if not re.fullmatch(r'classes\d*\.dex', name):
            continue
        data = z.read(name)
        path = Path(tmp) / name
        path.write_bytes(data)
        dump = subprocess.run([str(tools / ('dexdump' + suffix)), '-d', str(path)],
                              check=True, capture_output=True).stdout.decode('utf-8', errors='replace')
        reports[name] = audit(data, dump)
assert reports
output = {'apk_sha256': hashlib.sha256(apk.read_bytes()).hexdigest(), 'native_match_rc4': native_match,
          'native_sha256': actual, 'dex': reports, 'texture_manifest': texture_metadata,
          'iso_manifest_sha256': hashlib.sha256(iso_manifest).hexdigest()}
(apk.parent / 'next-apk-verification.json').write_text(json.dumps(output, indent=2) + '\n')
print(json.dumps(output, indent=2))
