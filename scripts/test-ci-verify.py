#!/usr/bin/env python3
"""Host-only negative fixtures for shared validation gates."""
import importlib.util
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

spec = importlib.util.spec_from_file_location('gate', Path(__file__).with_name('ci-verify.py'))
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)


class GateTest(unittest.TestCase):
    def stream(self):
        return ''.join('INSTRUMENTATION_STATUS: class=' + name.split('#')[0] + '\nINSTRUMENTATION_STATUS: test=' + name.split('#')[1] + '\nINSTRUMENTATION_STATUS_CODE: 0\n' for name in gate.CONTRACT['instrumented_tests']) + 'INSTRUMENTATION_CODE: -1\n'

    def test_exact_instrumented_pass(self):
        gate.verify_instrument(self.stream())

    def test_missing_completion_fails(self):
        with self.assertRaises(AssertionError):
            gate.verify_instrument(self.stream().replace('INSTRUMENTATION_STATUS_CODE: 0', 'INSTRUMENTATION_STATUS_CODE: 1', 1))

    def test_skip_fails(self):
        with self.assertRaises(AssertionError):
            gate.verify_instrument(self.stream().replace('INSTRUMENTATION_STATUS_CODE: 0', 'INSTRUMENTATION_STATUS_CODE: -3', 1))

    def test_crash_after_success_fails(self):
        with self.assertRaises(AssertionError):
            gate.verify_instrument(self.stream() + 'shortMsg=Process crashed')

    def test_duplicate_completion_fails(self):
        with self.assertRaises(AssertionError):
            gate.verify_instrument(self.stream() + self.stream())

    def unit_fixture(self, directory):
        root = Path(directory)
        for name, count in gate.CONTRACT['unit_classes'].items():
            suite = ET.Element('testsuite', name=name, tests=str(count), failures='0', errors='0', skipped='0')
            for i in range(count):
                ET.SubElement(suite, 'testcase', name=str(i))
            ET.ElementTree(suite).write(root / ('TEST-' + name + '.xml'))
        for name in gate.CONTRACT['screenshots']:
            (root / (name + '.png')).write_bytes(b'\x89PNG\r\n\x1a\nfixture')
        return root

    def test_unit_exact_pass(self):
        with tempfile.TemporaryDirectory() as d:
            root = self.unit_fixture(d)
            gate.verify_unit(root, root)

    def test_unit_skip_fails(self):
        with tempfile.TemporaryDirectory() as d:
            root = self.unit_fixture(d)
            file = next(root.glob('TEST-*.xml'))
            tree = ET.parse(file)
            ET.SubElement(tree.getroot().find('testcase'), 'skipped')
            tree.write(file)
            with self.assertRaises(AssertionError):
                gate.verify_unit(root, root)

    def test_missing_png_fails(self):
        with tempfile.TemporaryDirectory() as d:
            root = self.unit_fixture(d)
            next(root.glob('*.png')).unlink()
            with self.assertRaises(AssertionError):
                gate.verify_unit(root, root)

    def test_missing_class_fails(self):
        with tempfile.TemporaryDirectory() as d:
            root = self.unit_fixture(d)
            next(root.glob('TEST-*.xml')).unlink()
            with self.assertRaises(AssertionError):
                gate.verify_unit(root, root)


if __name__ == '__main__':
    unittest.main()
