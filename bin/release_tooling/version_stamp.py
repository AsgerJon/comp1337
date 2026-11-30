"""
This script stamps a resolved version string into the one file that
shows the version of comp1337 to the outside world: the line
'version = "..."' of 'build.gradle.kts', which Gradle builds the plugin
and its Marketplace listing from.

The version string is read from the environment variable named by the
first argument, defaulting to 'VERSION_INFO'. The release workflow calls
'version_get.py' to export the resolved version under that name, then
calls this script to write it before building.
"""
#  Apache-2.0 license
#  Copyright (c) 2026 Asger Jon Vistisen
from __future__ import annotations

import sys
import os

from typing import TYPE_CHECKING

if TYPE_CHECKING:  # pragma: no cover
  from typing import List

PREFIX = 'version = "'


def _here() -> str:
  """
  This function resolves the path to the present directory containing this
  script.

  Returns
  -------
  str
    The absolute path to the present directory containing this script.
  """
  filePath: str = os.path.abspath(__file__)
  return os.path.dirname(filePath)


def _root() -> str:
  """
  This function resolves the repository root by walking up from this
  script's directory until it finds the directory holding
  'settings.gradle.kts', so the script works regardless of how deeply it
  is nested under the root.

  Returns
  -------
  str
    The absolute path to the repository root.

  Raises
  ------
  RuntimeError
    If no ancestor directory holds 'settings.gradle.kts'.
  """
  current = _here()
  while current != os.path.dirname(current):
    if os.path.isfile(os.path.join(current, 'settings.gradle.kts')):
      return current
    current = os.path.dirname(current)
  raise RuntimeError("Could not locate the repository root!")


def _badLocation() -> int:
  """
  This function validates that the repository root can be resolved and
  carries the expected project layout.

  Returns
  -------
  int
    0 if the script is correctly located, 1 otherwise.
  """
  requiredItems = ['src', 'build.gradle.kts']
  presentItems = os.listdir(_root())
  for item in requiredItems:
    if item not in presentItems:
      break
  else:
    return 0
  return 1


def _readLines(path: str) -> List[str]:
  """
  This function reads the file at 'path' and returns its lines without
  trailing newline characters.

  Parameters
  ----------
  path : str
    The absolute path to the file to read.

  Returns
  -------
  List[str]
    The lines of the file.
  """
  handle = None
  try:
    handle = open(path, 'r', encoding='utf-8')
  except OSError as osError:
    raise osError
  else:
    return str.split(handle.read(), '\n')
  finally:
    if handle is not None:
      handle.close()


def _writeLines(path: str, lines: List[str]) -> None:
  """
  This function writes 'lines' to the file at 'path', joined by newline
  characters.

  Parameters
  ----------
  path : str
    The absolute path to the file to write.
  lines : List[str]
    The lines to write.
  """
  handle = None
  try:
    handle = open(path, 'w', encoding='utf-8', newline='')
  except OSError as osError:
    raise osError
  else:
    handle.write(str.join('\n', lines))
  finally:
    if handle is not None:
      handle.close()


def stamp(path: str, versionStr: str) -> None:
  """
  This function replaces the first line of the file at 'path' that starts
  with 'version = "' by the same line naming 'versionStr'. A file without
  such a line is an error: the build file is expected to already carry
  the line being replaced.

  Parameters
  ----------
  path : str
    The absolute path to the file to stamp.
  versionStr : str
    The version string, in the format 'X.Y.Z', 'X.Y.Z-rcN' or
    'X.Y.Z-devN', where X, Y, Z and N are integers.

  Raises
  ------
  RuntimeError
    The file has no line starting with 'version = "'.
  """
  lines = _readLines(path)
  for i, line in enumerate(lines):
    if str.startswith(line, PREFIX):
      lines[i] = '%s%s"' % (PREFIX, versionStr)
      break
  else:
    infoSpec = """Found no line starting with '%s' in file: '%s'!"""
    raise RuntimeError(infoSpec % (PREFIX, path))
  _writeLines(path, lines)


def main(*args: str, ) -> int:
  """
  This is the main function of the script. The optional first argument
  names the environment variable holding the version string to stamp,
  defaulting to 'VERSION_INFO'. It returns 0 on success, and a non-zero
  integer on failure.

  Parameters
  ----------
  *args : str
    The command-line arguments passed to the script, excluding the script
    name. The optional first argument names the environment variable to
    read the version string from.

  Returns
  -------
  int
    0 on success, and a non-zero integer on failure. Possible failure
    codes:
    - 1: More than one argument provided.
    - 2: The named environment variable is not set or is empty.
    - 3: Could not resolve the repository root.
    - 4: Exception raised while stamping the build file.
  """
  if len(args) > 1:
    infoSpec = """Usage: python bin/release_tooling/version_stamp.py
    [ENV_VAR_NAME]"""
    print(str.join(' ', str.split(infoSpec)))
    return 1
  envKey = args[0] if args else 'VERSION_INFO'
  versionStr = str.strip(os.environ.get(envKey, ''))
  if not versionStr:
    infoSpec = """Expected the environment variable '%s' to hold the
    version string to stamp, but found it unset or empty!"""
    print(str.join(' ', str.split(infoSpec % envKey)))
    return 2
  if _badLocation():
    infoSpec = """Could not validate location of this script!"""
    print(infoSpec)
    return 3
  try:
    stamp(os.path.join(_root(), 'build.gradle.kts'), versionStr)
  except Exception as exception:
    print(exception)
    return 4
  else:
    print('Stamped version: %s' % versionStr)
    return 0


if __name__ == '__main__':
  sys.exit(main(*sys.argv[1:]))
