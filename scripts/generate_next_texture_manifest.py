"""Build the pinned Source ZIP inventory without truncating GitHub's tree API.

Requires authenticated gh for development only. No token or Git API is needed
by the Android app. The manifest contains paths, sizes and Git blob IDs, not images.
"""
from pathlib import Path
import hashlib
import json
import subprocess
import time
import unicodedata

ROOT = Path(__file__).resolve().parents[1]
REVISION = 'e6e7704e288f1703c647028cdf13976d697efee3'
REPO = 'ncaanext/ncaa-next-27'
CACHE = ROOT / 'artifacts/phase2-reference/trees'


def tree(sha, recursive=False):
    CACHE.mkdir(parents=True, exist_ok=True)
    path = CACHE / (sha + ('-recursive' if recursive else '') + '.json')
    if path.exists():
        return json.loads(path.read_bytes())
    endpoint = f'repos/{REPO}/git/trees/{sha}' + ('?recursive=1' if recursive else '')
    for attempt in range(3):
        try:
            data = subprocess.check_output(['gh', 'api', endpoint], timeout=90)
            result = json.loads(data)
            path.write_bytes(data)
            return result
        except (subprocess.SubprocessError, ValueError):
            if attempt == 2:
                raise
            time.sleep(1)


def collect(sha, prefix=''):
    try:
        result = tree(sha, True)
    except (subprocess.SubprocessError, ValueError):
        result = {'truncated': True}
    if not result.get('truncated'):
        return [{**x, 'path': prefix + x['path']} for x in result['tree'] if x['type'] == 'blob']
    rows = []
    for entry in tree(sha)['tree']:
        if entry['type'] == 'tree':
            rows.extend(collect(entry['sha'], prefix + entry['path'] + '/'))
        elif entry['type'] == 'blob':
            rows.append({**entry, 'path': prefix + entry['path']})
        else:
            raise ValueError('Unexpected submodule: ' + prefix + entry['path'])
    return rows


def main():
    sha = REVISION
    for part in ('textures', 'SLUS-21214', 'replacements'):
        sha = next(x['sha'] for x in tree(sha)['tree'] if x['path'] == part and x['type'] == 'tree')
    rows = collect(sha)
    all_bytes = sum(x['size'] for x in rows)
    selected = []
    seen = set()
    for row in sorted(rows, key=lambda x: x['path']):
        path = row['path']
        parts = path.split('/')
        if any(p.lower() == 'user-customs' or p.startswith('.') for p in parts):
            continue
        if Path(path).suffix.lower() not in ('.png', '.dds', '.astc', '.ktx'):
            continue
        assert row['mode'] in ('100644', '100755'), (path, row['mode'])
        assert all(p not in ('', '.', '..') and not any(c in p for c in '\\:\t\r\n\x00') for p in parts)
        key = unicodedata.normalize('NFC', path).lower()
        assert key not in seen, path
        seen.add(key)
        selected.append(row)
    target = ROOT / 'frontend/assets'
    target.mkdir(parents=True, exist_ok=True)
    payload = ''.join(f"{r['sha']}\t{r['size']}\t{r['path']}\n" for r in selected).encode('utf-8')
    (target / 'next-textures-v17.1.tsv').write_bytes(payload)
    metadata = {
        'repository': REPO, 'game_release': 'v17.1', 'commit': REVISION,
        'archive_url': f'https://codeload.github.com/{REPO}/zip/{REVISION}',
        'file_count': len(selected), 'texture_bytes': sum(r['size'] for r in selected),
        'repository_replacement_bytes': all_bytes,
        'manifest_sha256': hashlib.sha256(payload).hexdigest(),
        'protected_paths': ['user-customs', 'hidden directories'],
    }
    (target / 'next-textures-v17.1.json').write_text(json.dumps(metadata, indent=2) + '\n')
    print(json.dumps(metadata, indent=2))


if __name__ == '__main__':
    main()

