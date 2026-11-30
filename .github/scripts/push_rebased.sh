#!/usr/bin/env bash
# Pushes the release workflow's own commit to the branch named by $1.
# Someone may merge to that branch while a release runs (the tests take
# about 20 minutes), which makes a plain push fail as out of date. So
# the commit is rebased onto the branch as it is now before each push,
# up to three tries. The workflow only commits VERSION, the safety files
# and the version line of build.gradle.kts; a merge touching those is a
# real conflict, and then the rebase fails and the job fails loudly.
set -euo pipefail
branch="$1"
for attempt in 1 2 3; do
  git pull --rebase origin "$branch"
  if git push origin "HEAD:refs/heads/$branch"; then
    exit 0
  fi
  echo "Push attempt $attempt was refused; rebasing again."
  sleep 5
done
echo "::error::Could not push to $branch after 3 attempts."
exit 1
