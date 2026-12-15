#!/usr/bin/env bash
set -euo pipefail

apk="$1"
sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
bt="$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)"

badging="$("$bt/aapt2" dump badging "$apk")"
grep -q "native-code: 'arm64-v8a'" <<<"$badging" || { echo "ERROR: ABI must be arm64-v8a only"; exit 1; }
grep -Eq "(^|[[:space:]])(minSdkVersion|sdkVersion)[:=][[:space:]]*'26'" <<<"$badging" || {
    echo "ERROR: minSdk must be 26"
    echo "$badging"
    exit 1
}
! grep -q "application-debuggable" <<<"$badging" || { echo "ERROR: release APK is debuggable"; exit 1; }
! unzip -l "$apk" | grep -Eq 'lib/(armeabi-v7a|x86|x86_64)/' || { echo "ERROR: extra ABIs packaged"; exit 1; }
unzip -l "$apk" | grep -q 'lib/arm64-v8a/' || { echo "ERROR: missing arm64-v8a native libs"; exit 1; }

"$bt/zipalign" -c -v 4 "$apk" >/dev/null
"$bt/apksigner" verify --verbose --print-certs "$apk"
echo "APK verification passed: $apk"
