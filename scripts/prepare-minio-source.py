"""Safely extract the user-supplied MinIO source ZIP for Docker builds."""
import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument('archive', nargs='?', default=str(Path(__file__).resolve().parents[1] / 'offline' / 'minio-RELEASE.2025-09-07T16-13-09Z.zip'))
args = parser.parse_args()
archive = Path(args.archive).resolve()
project = Path(__file__).resolve().parents[1]
target = project / '.tools' / 'minio-source-20250907'
prefix = 'minio-RELEASE.2025-09-07T16-13-09Z/'
with zipfile.ZipFile(archive) as source:
    entries = source.infolist()
    for entry in entries:
        if not entry.filename.startswith(prefix):
            raise ValueError('Unexpected source archive root: ' + entry.filename)
        relative = entry.filename[len(prefix):]
        if not relative:
            continue
        if '\\' in relative or '..' in PurePosixPath(relative).parts:
            raise ValueError('Unsafe source archive path: ' + entry.filename)
        destination = (target / relative).resolve()
        if not destination.is_relative_to(target.resolve()):
            raise ValueError('Source archive escapes build directory')
        if entry.is_dir():
            destination.mkdir(parents=True, exist_ok=True)
        else:
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(source.read(entry))
with archive.open('rb') as stream:
    digest = hashlib.file_digest(stream, 'sha256').hexdigest()
record = {'archive': str(archive), 'sha256': digest, 'release': prefix.rstrip('/'), 'build_context': str(target), 'git_commit': None}
(project / '.tools' / 'startup').mkdir(parents=True, exist_ok=True)
(project / '.tools' / 'startup' / 'minio-source-provenance.json').write_text(json.dumps(record, ensure_ascii=False, indent=2), encoding='utf-8')
print('Prepared source:', target)
print('Source ZIP SHA256:', digest)
