"""Replay CI's RC4 cpu-audio/fastmem overlay on extracted pinned upstream.

Usage: python scripts/prepare_source.py PATH_TO_SOURCE
Requires PyYAML. The workflow remains the source of truth for patch ordering.
Host/compiler verifiers stay in CI. Anchor assertions reject repeat application.
"""
from pathlib import Path
import re
import subprocess
import sys
import yaml

OVERLAY = Path(__file__).resolve().parents[1]


def prepare(source, standalone=False):
    source = source.resolve()
    if not (source / 'platforms/android/gradlew').is_file():
        raise SystemExit('Expected an extracted pinned upstream source tree')
    workflow = yaml.safe_load((OVERLAY / '.github/workflows/build-next-android.yml').read_text())
    for step in workflow['jobs']['build-android']['steps']:
        if step.get('working-directory') != 'src':
            continue
        if step['name'] == 'Apply standalone NCAA NEXT frontend' and not standalone:
            continue
        run = step.get('run', '')
        if 'cat > /tmp/patch_next128.py' in run:
            body = run.split("<<'PY'\n", 1)[1].split('\nPY\n', 1)[0]
            subprocess.run([sys.executable, "-X", "utf8", '-c', body], cwd=source, check=True)
        for script in re.findall(r'^python3 ../scripts/([\w_]+\.py)$', run, re.M):
            if script.startswith(('patch_', 'prepare_')):
                subprocess.run([sys.executable, "-X", "utf8", str(OVERLAY / 'scripts' / script)], cwd=source, check=True)
        if 'patches/arm64-selective.patch' in run:
            for patch in ('arm64-selective.patch', 'oboe-safe-bursts.patch'):
                subprocess.run(['git', 'apply', str(OVERLAY / 'patches' / patch)], cwd=source, check=True)
    print('Prepared ' + ('standalone NEXT' if standalone else 'RC4') + ' source using CI patch order')


if __name__ == '__main__':
    prepare(Path(sys.argv[1]), standalone="--standalone" in sys.argv[2:])
