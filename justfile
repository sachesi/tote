# Tote build, verification, and release tasks.
#
# `build` and `apk-release` compile the APK; `install` only pushes an already
# built APK over ADB.
#
#   just check
#   just test
#   just apk-release
#   just install

set shell := ["bash", "-euo", "pipefail", "-c"]

sdk := env("ANDROID_HOME", env("ANDROID_SDK_ROOT", env("HOME") + "/Android/Sdk"))
apk_debug := "app/build/outputs/apk/debug/app-debug.apk"
apk_benchmark := "app/build/outputs/apk/benchmark/app-benchmark.apk"
apk_release_unsigned := "app/build/outputs/apk/release/app-release-unsigned.apk"
apk_release := "app/build/outputs/apk/release/tote-release.apk"

default:
    @just --list

# Build the unsigned release APK.
build:
    ANDROID_HOME="{{sdk}}" ./gradlew assembleRelease
    @echo "APK: {{apk_release_unsigned}}"

# Build the debug APK.
build-debug:
    ANDROID_HOME="{{sdk}}" ./gradlew assembleDebug
    @echo "APK: {{apk_debug}}"

# Build the debug-signed R8 benchmark APK.
build-benchmark:
    ANDROID_HOME="{{sdk}}" ./gradlew assembleBenchmark
    @echo "APK: {{apk_benchmark}}"

# Run Android Lint and assemble debug and benchmark APKs.
check:
    ANDROID_HOME="{{sdk}}" ./gradlew lintDebug assembleDebug assembleBenchmark

# Run unit tests.
test:
    ANDROID_HOME="{{sdk}}" ./gradlew testDebugUnitTest

# Build, zipalign, sign, and verify the release APK.
apk-release:
    #!/usr/bin/env bash
    set -euo pipefail
    : "${ANDROID_KEYSTORE:?Set ANDROID_KEYSTORE to the release keystore path}"
    : "${ANDROID_KEY_ALIAS:?Set ANDROID_KEY_ALIAS to the release key alias}"
    : "${ANDROID_KEYSTORE_PASSWORD:?Set ANDROID_KEYSTORE_PASSWORD}"
    export ANDROID_KEY_PASSWORD="${ANDROID_KEY_PASSWORD:-$ANDROID_KEYSTORE_PASSWORD}"
    test -f "$ANDROID_KEYSTORE" || { echo "Release keystore not found: $ANDROID_KEYSTORE" >&2; exit 1; }
    test -d "{{sdk}}" || { echo "Android SDK not found: {{sdk}}" >&2; exit 1; }

    build_tools_ver="$(ls -1 "{{sdk}}/build-tools" 2>/dev/null | sort -V | tail -n1)"
    build_tools="{{sdk}}/build-tools/$build_tools_ver"
    test -x "$build_tools/zipalign" || { echo "zipalign not found in {{sdk}}/build-tools" >&2; exit 1; }
    test -x "$build_tools/apksigner" || { echo "apksigner not found in {{sdk}}/build-tools" >&2; exit 1; }

    if tag="$(git describe --tags --abbrev=0 2>/dev/null)"; then
        version_name="${tag#v}"
    else
        version_name="$(sed -n 's/.*versionName = .*?: "\(.*\)"/\1/p' app/build.gradle.kts | head -n1)"
        test -n "$version_name" || { echo "Unable to determine default versionName from app/build.gradle.kts" >&2; exit 1; }
    fi
    version_code="$(git rev-list --count HEAD)"

    ANDROID_HOME="{{sdk}}" ./gradlew assembleRelease \
        -Ptote.versionCode="$version_code" \
        -Ptote.versionName="$version_name"

    test -f "{{apk_release_unsigned}}" || { echo "Unsigned release APK not found: {{apk_release_unsigned}}" >&2; exit 1; }
    "$build_tools/zipalign" -f -P 16 4 "{{apk_release_unsigned}}" "{{apk_release}}"
    "$build_tools/apksigner" sign \
        --ks "$ANDROID_KEYSTORE" \
        --ks-key-alias "$ANDROID_KEY_ALIAS" \
        --ks-pass env:ANDROID_KEYSTORE_PASSWORD \
        --key-pass env:ANDROID_KEY_PASSWORD \
        --v4-signing-enabled false \
        "{{apk_release}}"
    "$build_tools/zipalign" -c -P 16 4 "{{apk_release}}"
    "$build_tools/apksigner" verify --verbose --print-certs "{{apk_release}}"

    release_dir="$(dirname "{{apk_release}}")"
    mapping="app/build/outputs/mapping/release/mapping.txt"
    test -f "$mapping" || { echo "R8 mapping file not found: $mapping" >&2; exit 1; }
    mapping_output="$release_dir/tote-release-$version_name-mapping.txt"
    cp "$mapping" "$mapping_output"

    versioned_apk="tote-$version_name.apk"
    checksum_output="$release_dir/$versioned_apk.sha256"
    (cd "$release_dir" && cp -f "$(basename "{{apk_release}}")" "$versioned_apk" && sha256sum "$versioned_apk" > "$(basename "$checksum_output")")

    echo "APK: $release_dir/$versioned_apk"
    echo "Checksum: $checksum_output"
    echo "Mapping: $mapping_output"

# Install an already-built APK over ADB. Does not build.
install apk=apk_release *adb_args:
    @test -f "{{apk}}" || { echo "error: {{apk}} missing; build it first" >&2; exit 1; }
    "{{sdk}}/platform-tools/adb" {{adb_args}} install -r "{{apk}}"
