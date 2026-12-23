#!/bin/bash
# Checks everything that can be checked on a Mac without Xcode. Exits non-zero if anything fails.
#
#   1. builds RepCore and runs its checks
#   2. type-checks the app and the widget extension as iOS code, using the Mac Catalyst half of the macOS SDK
#   3. lints the project file, plists, entitlements and asset catalogue
#
# This does not build an iPhone app: nothing is linked, signed or run on iOS.
set -euo pipefail
cd "$(dirname "$0")/.."
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
CLT=/Library/Developer/CommandLineTools

echo "== RepCore"
if ! swift package --package-path RepCore describe >"$WORK/describe" 2>&1; then
    # Command Line Tools updated in place can keep old PackageDescription interface files, which stop every
    # Package.swift from linking. Use a copy without them; the installed tools are left alone.
    echo "Package.swift doesn't load with the installed tools; using a cleaned copy of the manifest library."
    mkdir -p "$WORK/pm"
    cp -R "$CLT/usr/lib/swift/pm/ManifestAPI" "$CLT/usr/lib/swift/pm/PluginAPI" "$WORK/pm/"
    find "$WORK/pm" -name '*.private.swiftinterface' -delete
    export SWIFTPM_CUSTOM_LIBS_DIR="$WORK/pm"
fi
BUILD=()
if ! swift build --package-path RepCore >"$WORK/build" 2>&1; then
    BUILD=(--build-system native)
    swift build --package-path RepCore "${BUILD[@]}"
fi
swift run --package-path RepCore ${BUILD[@]+"${BUILD[@]}"} RepCoreChecks

echo "== Type-check"
# SDK 27 turns @State into a macro whose plugin ships only with Xcode, so an older SDK is used when there is one.
SDK="${REP_SDK:-$(ls -d $CLT/SDKs/MacOSX26.*.sdk 2>/dev/null | tail -1 || true)}"
[ -n "$SDK" ] || { echo "No macOS 26 SDK found. Set REP_SDK."; exit 1; }
SUPPORT="$SDK/System/iOSSupport/System/Library/Frameworks"
# Live Activities are marked unavailable, or newer, on Catalyst. These copies of Apple's interfaces drop only those marks.
for F in ActivityKit WidgetKit; do
    mkdir -p "$WORK/stub/$F.swiftmodule"
    sed -E '/@available\(macCatalyst, unavailable\)/d; s/, macCatalyst, unavailable//; s/, macCatalyst 18\.[0-9]+//' \
        "$SUPPORT/$F.framework/Versions/A/Modules/$F.swiftmodule/arm64e-apple-ios-macabi.swiftinterface" \
        >"$WORK/stub/$F.swiftmodule/arm64-apple-ios-macabi.swiftinterface"
done
FLAGS=(-swift-version 5 -sdk "$SDK" -target arm64-apple-ios17.0-macabi -I "$WORK/stub" -I "$WORK" -Fsystem "$SUPPORT" -module-cache-path "$WORK/cache")
swiftc -emit-module -module-name RepCore -enable-upcoming-feature BareSlashRegexLiterals -emit-module-path "$WORK/RepCore.swiftmodule" \
    "${FLAGS[@]}" RepCore/Sources/RepCore/*.swift
find Rep Shared -name '*.swift' -print0 | xargs -0 swiftc -typecheck -module-name Rep "${FLAGS[@]}"
echo "app: ok"
swiftc -typecheck -module-name RepWidgets -D WIDGET_EXTENSION "${FLAGS[@]}" RepWidgets/*.swift Shared/*.swift
echo "widget extension: ok"

echo "== Project files"
plutil -lint Rep.xcodeproj/project.pbxproj Config/* Rep/PrivacyInfo.xcprivacy
xmllint --noout Rep.xcodeproj/xcshareddata/xcschemes/*.xcscheme
python3 scripts/check_project.py
echo "All checks passed."
