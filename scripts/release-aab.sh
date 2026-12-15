#!/usr/bin/env sh
# Build a Play Store Android App Bundle (.aab) for the `play` flavor (no REQUEST_INSTALL_PACKAGES).
#
# When MOBIX_REQUIRE_RELEASE_SIGNING=1, signs with the persistent GitHub release keystore from
# MOBIX_ANDROID_KEYSTORE_BASE64 and verifies the bundle certificate against MOBIX_ANDROID_CERT_SHA256.
# Locally (MOBIX_REQUIRE_RELEASE_SIGNING=0), signs with the debug keystore for dry-run verification.
#
# Usage: scripts/release-aab.sh
set -eu

REPO="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO"

die() {
    echo "release-aab: $1" >&2
    exit 1
}

KEYTOOL="keytool"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/keytool" ]; then
    KEYTOOL="$JAVA_HOME/bin/keytool"
fi

RELEASE_SIGNING="${MOBIX_REQUIRE_RELEASE_SIGNING:-0}"
SIGNING_FILE=""
if [ "$RELEASE_SIGNING" = "1" ]; then
    for required in MOBIX_ANDROID_KEYSTORE_BASE64 MOBIX_ANDROID_KEY_ALIAS MOBIX_ANDROID_STORE_PASSWORD MOBIX_ANDROID_KEY_PASSWORD MOBIX_ANDROID_CERT_SHA256; do
        eval 'present=${'"$required"':-}'
        [ -n "$present" ] || die "missing $required - Play Store bundle signing must be configured"
    done
    expected=$(printf '%s' "$MOBIX_ANDROID_CERT_SHA256" | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')
    [ "${#expected}" -eq 64 ] || die "MOBIX_ANDROID_CERT_SHA256 must contain 64 hexadecimal digits"
    case "$expected" in *[!0-9a-f]*) die "MOBIX_ANDROID_CERT_SHA256 is not hexadecimal" ;; esac
    SIGNING_FILE=$(mktemp)
    trap 'rm -f "$SIGNING_FILE"' EXIT HUP INT TERM
    printf '%s' "$MOBIX_ANDROID_KEYSTORE_BASE64" | base64 --decode > "$SIGNING_FILE" || die "invalid signing keystore encoding"
    [ -s "$SIGNING_FILE" ] || die "the signing keystore is empty"
    export MOBIX_ANDROID_KEYSTORE_FILE="$SIGNING_FILE"
else
    KEYSTORE="${ANDROID_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"
    if [ ! -f "$KEYSTORE" ]; then
        mkdir -p "$(dirname "$KEYSTORE")"
        "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
            -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" \
            -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1 ||
            die "could not create a debug keystore at $KEYSTORE"
        echo "release-aab: created $KEYSTORE (debug keystore for dry-run AAB)"
    fi
    export MOBIX_ANDROID_KEYSTORE_FILE="$KEYSTORE"
    export MOBIX_ANDROID_KEY_ALIAS="androiddebugkey"
    export MOBIX_ANDROID_STORE_PASSWORD="android"
    export MOBIX_ANDROID_KEY_PASSWORD="android"
fi

VERSION="$(sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' app/build.gradle.kts 2>/dev/null | head -1 | tr -d '\r' || true)"
[ -n "$VERSION" ] || die "app/build.gradle.kts has no versionName, so the AAB has no version in its name"

if [ -x "${ANDROID_TOOLCHAIN:-/data/android}/build.sh" ]; then
    sh scripts/build.sh :app:bundlePlayRelease
else
    sh scripts/host-build.sh :app:bundlePlayRelease
fi

RAW_AAB="app/build/outputs/bundle/playRelease/app-play-release.aab"
OUT_AAB="app/build/outputs/bundle/playRelease/MobiXournal-play-$VERSION.aab"
[ -f "$RAW_AAB" ] || die "no Play release bundle at $RAW_AAB — did :app:bundlePlayRelease run?"
cp -f "$RAW_AAB" "$OUT_AAB"

if [ "$RELEASE_SIGNING" = "1" ]; then
    certs=$("$KEYTOOL" -printcert -jarfile "$OUT_AAB") || { rm -f "$OUT_AAB"; die "keytool could not verify the signed AAB"; }
    actual=$(printf '%s\n' "$certs" | sed -n 's/^.*SHA256:[[:space:]]*//p' | head -1 | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')
    [ -n "$actual" ] || { rm -f "$OUT_AAB"; die "keytool printed no SHA256 certificate digest"; }
    if [ "$actual" != "$expected" ]; then
        rm -f "$OUT_AAB"
        die "the AAB certificate does not match MOBIX_ANDROID_CERT_SHA256 (it is $actual)"
    fi
fi

echo "release-aab: $OUT_AAB ($(wc -c <"$OUT_AAB" | tr -d ' ') bytes)"
