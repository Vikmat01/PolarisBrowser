#!/usr/bin/env bash
set -euo pipefail
apk=app/build/outputs/apk/release/app-release-unsigned.apk
tools="${ANDROID_HOME:?}/build-tools/35.0.0"
manifest=$("$tools/aapt" dump badging "$apk")
grep -q "^package: name='com.polaris.browser' " <<<"$manifest"
grep -q "^sdkVersion:'29'" <<<"$manifest"
if grep -Eq 'REQUEST_INSTALL_PACKAGES|application-debuggable' <<<"$manifest"; then
    echo "Unexpected permission or debuggable build" >&2
    exit 1
fi
python3 - "$apk" <<'PY'
from zipfile import ZipFile
import sys
with ZipFile(sys.argv[1]) as apk:
    dex = [name for name in apk.namelist() if name.endswith('.dex')]
    if not dex:
        sys.exit('No DEX files')
    for name in dex:
        data = apk.read(name)
        for marker in (b'android/content/pm/PackageInstaller', b'api.github.com/repos/Vikmat01/PolarisBrowser/releases', b'com.polaris.browser.INSTALL_DONE'):
            if marker in data:
                sys.exit(f'Updater found in {name}: {marker!r}')
PY
