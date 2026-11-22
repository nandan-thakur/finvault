#!/usr/bin/env python3
"""Bind a runtime-only validation to its original successful build artifacts."""
import json
import os
from pathlib import Path
import re
import subprocess
import urllib.request

repo = os.environ['GITHUB_REPOSITORY']
run_id = os.environ['ARTIFACT_RUN_ID']
source_sha = os.environ['ARTIFACT_SOURCE_SHA']
assert repo == 'nandan-thakur/finvault', 'unexpected repository'
assert re.fullmatch(r'[1-9][0-9]*', run_id), 'runtime-only requires a numeric artifact run ID'
assert re.fullmatch(r'[0-9a-f]{40}', source_sha), 'runtime-only requires the full original source SHA'


def api(path):
    request = urllib.request.Request('https://api.github.com/repos/' + repo + path,
        headers={'Authorization': 'Bearer ' + os.environ['GITHUB_TOKEN'], 'Accept': 'application/vnd.github+json'})
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


run = api('/actions/runs/' + run_id)
assert run['head_sha'] == source_sha, 'run/source SHA mismatch'
assert run['repository']['full_name'] == repo, 'artifact repository mismatch'
assert run['status'] == 'completed', 'source run must have finished'
jobs = api('/actions/runs/' + run_id + '/jobs?per_page=100')['jobs']
assert any(job['name'] == 'build' and job['conclusion'] == 'success' for job in jobs), 'source build did not pass'
root = Path(__file__).resolve().parent.parent
if subprocess.run(['git', 'cat-file', '-e', source_sha], cwd=root, capture_output=True).returncode:
    subprocess.run(['git', 'fetch', '--depth=1', 'origin', source_sha], cwd=root, check=True)
for revision in (source_sha, 'HEAD'):
    command = ['git', 'diff', '--quiet', revision]
    if revision == source_sha:
        command += ['HEAD']
    command += ['--', 'app-src', 'scripts/validation-contract.json']
    subprocess.run(command, cwd=root, check=True)
print('Validated original build artifacts:', run['html_url'], source_sha)
print('App, tests and validation contract are unchanged; only runtime setup may differ.')
