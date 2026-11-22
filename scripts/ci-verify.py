#!/usr/bin/env python3
"""Fail-closed shared gates for all manual validation workflows."""
import collections
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
CONTRACT = json.loads((ROOT / 'scripts/validation-contract.json').read_text())


def verify_unit(results, shots):
    actual = {}
    for file in Path(results).glob('TEST-*.xml'):
        suite = ET.parse(file).getroot()
        name = suite.attrib['name']
        assert name not in actual, f'duplicate suite: {name}'
        cases = suite.findall('testcase')
        assert len(cases) == int(suite.attrib['tests']), f'incomplete XML: {name}'
        assert all(int(suite.get(k, 0)) == 0 for k in ('failures', 'errors', 'skipped')), f'failed or skipped suite: {name}'
        assert all(not any(c.find(k) is not None for k in ('failure', 'error', 'skipped')) for c in cases), f'failed or skipped case: {name}'
        actual[name] = len(cases)
    assert actual == CONTRACT['unit_classes'], f'unit class/count mismatch: {actual}'
    for name in CONTRACT['screenshots']:
        file = Path(shots) / (name + '.png')
        assert file.is_file() and file.stat().st_size > 8, f'missing screenshot: {name}'
        assert file.read_bytes()[:8] == b'\x89PNG\r\n\x1a\n', f'invalid screenshot: {name}'
    print(f'unit gates passed: {sum(actual.values())} cases; {len(CONTRACT["screenshots"])} required PNGs')


def verify_instrument(text):
    assert not re.search(r'Process crashed|shortMsg=', text), 'process crash or shortMsg'
    assert re.search(r'^INSTRUMENTATION_CODE: -1\s*$', text, re.M), 'no instrumentation success marker'
    complete = []
    bundle = {}
    for line in text.splitlines():
        match = re.match(r'INSTRUMENTATION_STATUS: (\w+)=(.*)', line)
        if match:
            bundle[match[1]] = match[2].strip()
        match = re.match(r'INSTRUMENTATION_STATUS_CODE: (-?\d+)', line)
        if match:
            code = int(match[1])
            assert code >= 0, 'failing, skipped or errored instrumented test'
            if code == 0:
                assert 'class' in bundle and 'test' in bundle, 'unnamed test completion'
                complete.append(bundle['class'] + '#' + bundle['test'])
            bundle = {}
    assert collections.Counter(complete) == collections.Counter(CONTRACT['instrumented_tests']), f'instrumented names/count mismatch: {complete}'
    print(f'instrumentation gates passed: {len(complete)} exact test completions')


if __name__ == '__main__':
    try:
        if sys.argv[1] == 'unit':
            verify_unit(sys.argv[2], sys.argv[3])
        elif sys.argv[1] == 'instrument':
            verify_instrument(Path(sys.argv[2]).read_text())
        else:
            raise ValueError('expected unit or instrument')
    except (AssertionError, ValueError, KeyError, OSError, ET.ParseError) as error:
        sys.exit(f'::error::{error}')
