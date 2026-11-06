#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
python3 scripts/audit.py --min warning --strict
./gradlew spotlessCheck :core:model:test :core:prediction:test :core:data:testDebugUnitTest \
  :feature:launcher:testDebugUnitTest lintRelease assembleRelease bundleRelease "$@"
