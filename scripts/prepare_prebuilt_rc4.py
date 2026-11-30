"""Reuse only the verified RC4 native binaries for frontend iteration."""
from pathlib import Path
import hashlib
import json
import sys
import zipfile

OVERLAY = Path(__file__).resolve().parents[1]


def prepare(apk, source):
    record = json.loads((OVERLAY / 'baseline/rc4.json').read_text())
    for name, expected in record['overlay_input_sha256'].items():
        if hashlib.sha256((OVERLAY / name).read_bytes().replace(b'\r\n', b'\n')).hexdigest() != expected:
            raise RuntimeError(f'RC4 overlay input changed; use a full native build: {name}')
    if hashlib.sha256(apk.read_bytes()).hexdigest() != record['apk_sha256']:
        raise RuntimeError('RC4 APK checksum differs from the verified baseline')
    root = source / 'platforms/android/app'
    with zipfile.ZipFile(apk) as z:
        for name, expected in record['native_sha256'].items():
            data = z.read(name)
            if hashlib.sha256(data).hexdigest() != expected:
                raise RuntimeError(f'Baseline native hash mismatch: {name}')
            if name.endswith('/libandroidx.graphics.path.so'):
                continue  # Provided by the unchanged AndroidX dependency.
            dest = root / 'src/rc4Prebuilt/jniLibs' / name.removeprefix('lib/')
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)
    p = root / 'build.gradle.kts'
    s = p.read_text()
    if s.count('externalNativeBuild {') != 6:
        raise RuntimeError('Unexpected native Gradle blocks; re-audit prebuilt mode')
    s = s.replace('externalNativeBuild {', 'if (false) externalNativeBuild {')
    anchor = '        getByName("main") {\n'
    if s.count(anchor) != 1:
        raise RuntimeError('Unexpected main source set')
    s = s.replace(anchor, anchor + '            jniLibs.setSrcDirs(listOf("src/rc4Prebuilt/jniLibs"))\n', 1)
    p.write_text(s)
    print('Frontend build reuses verified RC4 native binaries; CMake disabled for this build only')


if __name__ == '__main__':
    prepare(Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve())
