"""Print GitHub annotations for failed tests in JUnit XML reports.

The annotations show on the workflow run page and in the check-run API,
so failures can be read without downloading the reports.
"""
from __future__ import annotations

import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path
from typing import List

MAX_CHARS = 3000


def failures(root: Path) -> List[str]:
  """Return one annotation line per failed or errored test case.

  Parameters
  ----------
  root : Path
    Folder searched recursively for ``TEST-*.xml`` files.

  Returns
  -------
  List[str]
    Workflow commands, one per failure, in file order.
  """
  lines: List[str] = []
  for report in sorted(root.rglob('TEST-*.xml')):
    for case in ElementTree.parse(report).getroot().iter('testcase'):
      for kind in ('failure', 'error'):
        problem = case.find(kind)
        if problem is None:
          continue
        title = '%s.%s' % (case.get('classname'), case.get('name'))
        text = (problem.get('message') or '') + '\n' + (problem.text or '')
        lines.append(
          '::error title=%s::%s'
          % (escape_property(title), escape_data(text[:MAX_CHARS]))
        )
  return lines


def escape_data(text: str) -> str:
  """Escape text for a workflow command's message."""
  return text.replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')


def escape_property(text: str) -> str:
  """Escape text for a workflow command's property, such as a title."""
  return escape_data(text).replace(':', '%3A').replace(',', '%2C')


def main() -> None:
  """Print annotations for the reports under the folder in argv."""
  if len(sys.argv) != 2:
    raise SystemExit('usage: annotate_failures.py <test-results folder>')
  for line in failures(Path(sys.argv[1])):
    print(line)


if __name__ == '__main__':
  main()
