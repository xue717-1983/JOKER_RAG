"""Audit Git publication candidates without printing matched secrets or modifying the working tree."""
from __future__ import annotations
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]

def git(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(['git', *args], cwd=ROOT, capture_output=True, check=True)

def candidates() -> tuple[list[str], str]:
    probe = subprocess.run(['git', 'rev-parse', '--show-toplevel'], cwd=ROOT, capture_output=True)
    if probe.returncode == 0:
        top = Path(os.fsdecode(probe.stdout).strip()).resolve()
        if top != ROOT:
            raise RuntimeError('Run from a repository whose root is this project; an enclosing repository needs a separate audit.')
        tracked = git('ls-files', '-z').stdout
        untracked = git('ls-files', '--others', '--exclude-standard', '-z').stdout
        return sorted({os.fsdecode(p) for p in (tracked + untracked).split(b'\0') if p}), 'working-tree-and-tracked-files'
    # Temporary Git metadata applies .gitignore accurately without initializing the project itself.
    with tempfile.TemporaryDirectory(prefix='joker-publication-audit-') as temporary:
        metadata = str(Path(temporary) / 'audit.git')
        git('init', '--bare', metadata)
        result = git('--git-dir=' + metadata, '--work-tree=' + str(ROOT), '-c', 'core.excludesFile=',
                     'ls-files', '--others', '--exclude-standard', '-z')
        return sorted({os.fsdecode(p) for p in result.stdout.split(b'\0') if p}), 'untracked-candidates-no-project-git-history'

FORBIDDEN = re.compile(r'(?:^|/)(?:\.tools|\.secrets|secrets|backups|offline|node_modules|target)(?:/|$)|'
                       r'^\.github/modernize/|^frontend/dist(?:/|$)|'
                       r'(?:^|/)\.env(?:\..*)?$|^docker-compose\.override\.yml$|'
                       r' - (?:副本|Copy)\.md$|\.(?:dump|backup|bak|key|pem|p12|pfx|jks|keystore|kdbx)$', re.I)
PATTERNS = {
    'provider-token': re.compile(r'(?<![\w-])(?:sk-(?:proj-|ant-)?[A-Za-z0-9_-]{20,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{25,}|AKIA[A-Z0-9]{16}|AIza[A-Za-z0-9_-]{30,})'),
    'private-key': re.compile(r'-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----'),
    'credential-in-url': re.compile(r'[a-zA-Z][a-zA-Z0-9+.-]*://[^/\s:@]+:[^/\s@]+@'),
    'jwt-literal': re.compile(r'eyJ[A-Za-z0-9_-]{12,}\.[A-Za-z0-9_-]{12,}\.[A-Za-z0-9_-]{12,}'),
    'personal-path': re.compile(r'(?<!\w)(?:[A-Z]:\\(?:Users|projects|DowbLoadAPPs|AICode)\\|C:/Users/|/Users/)[A-Za-z0-9_.-]+[\\/][^\s"\'`<>]*', re.I),
}

def local_secrets() -> list[str]:
    path = ROOT / '.env'
    if not path.is_file():
        return []
    values = []
    for line in path.read_text('utf-8-sig').splitlines():
        if '=' not in line or line.lstrip().startswith('#'):
            continue
        key, value = line.split('=', 1)
        value = value.strip().strip("\"'")
        if re.search(r'PASSWORD|SECRET|TOKEN|API_KEY', key) and len(value) >= 12:
            values.append(value)
    return values

def audit() -> dict:
    files, scope = candidates()
    findings = []
    fixture_count = 0
    secrets = local_secrets()
    for name in files:
        path = ROOT / name
        if not path.exists():
            continue
        if path.is_symlink():
            findings.append({'file': name, 'line': 0, 'category': 'symlink-needs-review'})
            continue
        if FORBIDDEN.search(name) and not name.endswith('/.env.example') and name != '.env.example':
            findings.append({'file': name, 'line': 0, 'category': 'private-file-in-public-candidates'})
        try:
            text = path.read_text('utf-8-sig')
        except UnicodeError:
            findings.append({'file': name, 'line': 0, 'category': 'binary-needs-manual-review'})
            continue
        for category, pattern in PATTERNS.items():
            for match in pattern.finditer(text):
                value = match.group()
                # Existing, explicitly synthetic redaction and persistence tests need these formats.
                if name.startswith('src/test/') and category == 'provider-token' and ('DUMMY' in value or value == 'sk-' + 'secret-model-platform-test'):
                    fixture_count += 1
                    continue
                findings.append({'file': name, 'line': text.count('\n', 0, match.start()) + 1, 'category': category})
        for value in secrets:
            if value in text:
                findings.append({'file': name, 'line': text.count('\n', 0, text.index(value)) + 1, 'category': 'matches-private-local-credential'})
    return {'passed': not findings, 'scope': scope, 'candidate_count': len(files), 'findings': findings,
            'synthetic_test_matches': fixture_count, 'candidate_files': files,
            'limitations': ['Heuristic scan; not a guarantee of absence of secrets.',
                            'Working-tree scan does not inspect every historical Git object or remote repository.',
                            'Ignored local files and private database contents are not included in publication candidates.']}

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--report', type=Path, help='Write a value-redacted JSON report to an ignored local directory.')
    args = parser.parse_args()
    try:
        result = audit()
    except (OSError, subprocess.CalledProcessError, RuntimeError) as error:
        print('Audit could not complete:', type(error).__name__, file=sys.stderr)
        return 2
    if args.report:
        destination = args.report.resolve()
        private_root = (ROOT / '.tools').resolve()
        if not destination.is_relative_to(private_root):
            print('Audit reports must be written under the ignored .tools directory.', file=sys.stderr)
            return 2
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(json.dumps(result, ensure_ascii=False, indent=2), 'utf-8')
    print(('PASS' if result['passed'] else 'REVIEW REQUIRED') + ': ' + str(result['candidate_count']) + ' publication candidates')
    for item in result['findings']:
        print(item['category'] + ': ' + item['file'] + ':' + str(item['line']))
    print('Synthetic test token fixtures:', result['synthetic_test_matches'])
    print('Scope:', result['scope'])
    return 0 if result['passed'] else 1

if __name__ == '__main__':
    sys.exit(main())
