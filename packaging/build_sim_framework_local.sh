#!/usr/bin/env bash
# Link the iOS SIMULATOR debug framework on this Mac and upload it where the five-platform iOS leg looks first.
#
#   bash packaging/build_sim_framework_local.sh            # link, zip, upload
#   bash packaging/build_sim_framework_local.sh --no-upload
#
# The leg (.github/actions/ios-sim-app) links exactly this slice; its key is packaging/xcframework_key.py, the
# same key publish.yml's release framework uses, under its own asset name. A key names the sources, so an asset
# stays good until client/shared (or VERSION) changes.
set -euo pipefail
cd "$(dirname "$0")/.."
key=$(python3 packaging/xcframework_key.py)
asset="shared-simdebug-${key}.framework.zip"
( cd client && ./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 --console=plain \
    -Dorg.gradle.jvmargs=-Xmx4g -Pkotlin.native.disableCompilerDaemon=true -Pkotlin.native.jvmArgs=-Xmx8g )
src=client/shared/build/bin/iosSimulatorArm64/debugFramework
test -f "$src/shared.framework/shared" || { echo "no framework at $src" >&2; exit 1; }
out="${TMPDIR:-/tmp}/$asset"; rm -f "$out"
( cd "$src" && zip -qry "$out" shared.framework )
echo "built $out ($(du -h "$out" | cut -f1))"
[ "${1:-}" = "--no-upload" ] && exit 0
gh release upload xcframework-prebuilt "$out" --clobber
echo "uploaded $asset"
