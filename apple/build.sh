#!/bin/bash
# Nina on Apple's systems, a smoke test (the user, 2026-12-16: "a build for Apple devices: first the PC OS, then the
# iPhone"; no publishing: that is for people with an Apple developer account). Run on a Mac with Xcode (GitHub's macOS
# runners: .github/workflows/apple.yml), from the checkouts beside nina-pocket, as build.sh's REPO_ROOT.
#
#   apple/build.sh desktop   Nina for macOS: her rule runtime (libmetis_rt) and nina-live's cmd/nina, arm64 → out/apple/nina
#   apple/build.sh bind      her Go side for iOS, the iOS Simulator and macOS (gomobile bind, as Android's build.sh
#                            does): → out/apple/Nina.xcframework
#
# Unsigned, untested on a device: compile and link tests first (the report: apple/README.md).
set -euo pipefail
here=$(cd "$(dirname "$0")/.." && pwd)
REPO_ROOT="${REPO_ROOT:-$(cd "$here/.." && pwd)}"
METIS_LANG_DIR="${METIS_LANG_DIR:-$REPO_ROOT/perotheia-packages/metis-lang}"
rt="$METIS_LANG_DIR/runtime"
out="$here/out/apple"; mkdir -p "$out"
export GOWORK=off

# runtime SDK ARCH MIN: libmetis_rt.a for one Apple platform (out/apple/rt/SDK-ARCH/)
runtime() {
  local sdk=$1 arch=$2 min=$3 d="$out/rt/$1-$2"
  mkdir -p "$d"
  xcrun --sdk "$sdk" clang++ -std=c++17 -O2 -fPIC -arch "$arch" "$min" -I"$rt/include" -I"$rt/c" -c "$rt/c/metis_rt.cpp" -o "$d/metis_rt.o"
  xcrun --sdk "$sdk" ar rcs "$d/libmetis_rt.a" "$d/metis_rt.o"
  echo "$d/libmetis_rt.a: $(lipo -info "$d/libmetis_rt.a" | sed 's/.*: //')"
}

case "${1:-}" in
desktop)
  runtime macosx arm64 -mmacosx-version-min=13.0
  export CGO_ENABLED=1 CGO_CFLAGS="-I$rt/c" CGO_LDFLAGS="-L$out/rt/macosx-arm64 -lmetis_rt -lc++"
  # fsttm-live from the checkout beside (its Apple fixes before nina-live pins them): a copy of nina-live's go.mod
  cp "$REPO_ROOT/nina-live/go.mod" "$out/nina.mod"; cp "$REPO_ROOT/nina-live/go.sum" "$out/nina.sum"
  (cd "$REPO_ROOT/nina-live" && go mod edit -modfile "$out/nina.mod" -replace "github.com/nina-ai-dev/fsttm-live=$REPO_ROOT/fsttm-live" &&
     go mod tidy -modfile "$out/nina.mod" > /dev/null 2>&1; go build -modfile "$out/nina.mod" -trimpath -o "$out/nina" ./cmd/nina)
  file "$out/nina"; otool -L "$out/nina"
  ;;
bind)
  # one bind per platform (each links its own libmetis_rt), joined into one XCFramework
  gomobile=$(command -v gomobile || echo "$HOME/go/bin/gomobile")
  MOD="$here/nina"
  (cd "$MOD" && go mod tidy > /dev/null 2>&1 || true)
  parts=()
  for t in "ios iphoneos arm64 -miphoneos-version-min=16.0" "iossimulator iphonesimulator arm64 -mios-simulator-version-min=16.0" "macos macosx arm64 -mmacosx-version-min=13.0"; do
    set -- $t
    runtime "$2" "$3" "$4"
    export CGO_CFLAGS="-I$rt/c" CGO_LDFLAGS="-L$out/rt/$2-$3 -lmetis_rt -lc++"
    (cd "$MOD" && "$gomobile" bind -target="$1/arm64" -iosversion 16 -trimpath -ldflags "-s -w" -o "$out/Nina-$1.xcframework" \
       github.com/nina-ai-dev/fsttm-live/pkg/mobile github.com/nina-ai-dev/nina-live/mobile)
    for f in "$out/Nina-$1.xcframework"/*/*.framework; do parts+=(-framework "$f"); done
  done
  rm -rf "$out/Nina.xcframework"
  xcodebuild -create-xcframework "${parts[@]}" -output "$out/Nina.xcframework"
  find "$out/Nina.xcframework" -maxdepth 2 | sort
  ;;
*) echo "usage: apple/build.sh desktop|bind" >&2; exit 2 ;;
esac
