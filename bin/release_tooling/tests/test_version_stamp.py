"""
TestVersionStamp tests 'version_stamp.py'.
"""
#  Apache-2.0 license
#  Copyright (c) 2026 Asger Jon Vistisen
from __future__ import annotations

import os

from . import ReleaseToolingTest


class TestVersionStamp(ReleaseToolingTest):
  """
  The publish job stamps the version it is about to publish into the
  'version = "..."' line of 'build.gradle.kts', so the plugin zip and
  its Marketplace listing carry that version. Only that line may change,
  and a build file without it must fail the job instead of publishing
  the old version.
  """

  @property
  def buildPath(self) -> str:
    return os.path.join(self.root, 'build.gradle.kts')

  def test_stamps_only_the_version_line(self) -> None:
    self.writeText(self.buildPath, str.join('\n', [
      'plugins {',
      '  kotlin("jvm") version "2.3.21"',
      '}',
      'version = "0.2.0"',
      'group = "x"',
      '',
    ]))
    code, output = self.runScriptWith('1.0.0-rc2')
    self.assertEqual((code, output), (0, 'Stamped version: 1.0.0-rc2\n'))
    self.assertEqual(self.readText(self.buildPath), str.join('\n', [
      'plugins {',
      '  kotlin("jvm") version "2.3.21"',
      '}',
      'version = "1.0.0-rc2"',
      'group = "x"',
      '',
    ]))

  def test_named_variable(self) -> None:
    code, output = self.runScript('version_stamp.py', 'OTHER',
                                  env=dict(OTHER='2.0.0'))
    self.assertEqual(code, 0, output)
    self.assertEqual(self.readText(self.buildPath), 'version = "2.0.0"\n')

  def test_missing_line(self) -> None:
    self.writeText(self.buildPath, 'group = "x"\n')
    code, output = self.runScriptWith('1.0.0')
    self.assertEqual(code, 4)
    self.assertIn("""Found no line starting with 'version = "'""", output)
    self.assertEqual(self.readText(self.buildPath), 'group = "x"\n')

  def test_missing_version(self) -> None:
    code, output = self.runScriptWith('  ')
    self.assertEqual(code, 2)
    self.assertIn("'VERSION_INFO' to hold the version", output)

  def test_bad_location(self) -> None:
    os.remove(self.buildPath)
    code, output = self.runScriptWith('1.0.0')
    self.assertEqual(code, 3)
    self.assertIn('Could not validate location', output)

  def test_usage(self) -> None:
    code, output = self.runScript('version_stamp.py', 'A', 'B')
    self.assertEqual(code, 1)
    self.assertIn('Usage: python bin/release_tooling/version_stamp.py',
                  output)

  def runScriptWith(self, versionStr: str) -> tuple:
    return self.runScript('version_stamp.py',
                          env=dict(VERSION_INFO=versionStr))
