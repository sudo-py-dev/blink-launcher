#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
./gradlew spotlessCheck :core:model:test :core:prediction:test :core:data:testDebugUnitTest \
  :feature:launcher:testDebugUnitTest lintRelease assembleRelease bundleRelease "$@"
