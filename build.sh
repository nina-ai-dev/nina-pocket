#!/usr/bin/env bash
# Nina Pocket's APK: gomobile bind (fsttm-live's bridge + Nina's package) and her files prepared here, then Gradle
# (build.gradle: the Android Gradle plugin, the wrapper in gradle/) builds, signs and aligns the APK.
#
#   ./build.sh [arm32|arm64|arm64-open] [--install] [--legacy] [--prepare]     → out/nina-pocket-<variant>.apk
#
# arm32: 32-bit ARM, Android 7.1+ (the Fire 7, LineageOS 14.1): minSdk 25, targetSdk 25; no Google Play services.
# arm64: 64-bit ARM, Android 7.1+ (minSdk 25, as arm32: Google Play serves a 64-bit phone no 32-bit-only build), targetSdk 34; Google's sign-in and code scanner (Play).
# arm64-open: arm64 without Google Play services (the open catalogues: IzzyOnDroid, F-Droid): the pairing QR read by
#   the phone's own scanner app, no Google sign-in (as arm32).
# --prepare: only what the APK is made of, in out/<variant>/ (Gradle's ninaPrepare<Variant> task runs this: the
#   bridge's classes.jar and libraries, her assets).
# --legacy: the build without Gradle (the SDK's aapt2, javac, d8, zipalign, apksigner), kept until the Gradle build
#   is proven; it has no Google Play services sign-in (src-noplay/).
#
# The checkouts beside this one (REPO_ROOT, default ..): fsttm-live (the bridge, pkg/mobile),
# nina-live (Nina: catalog/, her prompts through its nina-core pin, and her package in the app: mobile/, its own module), nina-narratives (her
# rules: nina-live's catalog/domains is a link to its devices/, her ontology beside them), nina-household-plugin (the
# home's map and world, linked from the narratives' devices/shared: without it the image does not build), nina-google-plugin and
# nina-ha-plugin (their manifests, cards and WASM modules; their domains are linked from devices/ too), nina-kiosk (her face: ha-ui/www/nina); nina/ here is only the bind module (bind.go: what is bound),
# perotheia-packages/metis-lang (libmetis_rt; metisc for the catalog's image when it is not built, and her planner's).
# Env: ANDROID_HOME (~/Android/Sdk), ANDROID_NDK_HOME (its newest ndk), JAVA_HOME (Gradle's JDK 17+; default Android
# Studio's /opt/android-studio/jbr when there), KEYSTORE / KEYSTORE_PASS / KEY_ALIAS (Gradle: else
# ~/.config/nina/nina-pocket-release.{jks,pass} when there, else the SDK's debug key; --legacy: else the debug key),
# VERSION_CODE (default the commits on HEAD), DEBUGGABLE=1 (a developer's own build: run-as, the WebView's inspector;
# never a release), REPORT_ADDRESS (Report an answer's email address), NINA_SIGNIN_JSON (Nina's Desktop sign-in client's JSON, put in the APK), EMULATOR=1 (arm64 for
# Android Studio's x86_64 emulator, whose ARM translation runs it: out/nina-pocket-arm64-emulator.apk; tests only,
# never a release; see below).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
variant=arm32 store=Open install= mode=gradle aab=
for a in "$@"; do
  case "$a" in
    arm32) variant=$a ;;
    arm64) variant=$a store=Play ;;
    arm64-open) variant=arm64 store=Open apk=arm64-open ;;
    arm32-play) variant=arm32 store=Play apk=arm32-play ;;   # Google Play's arm32 (target 36: build.gradle)
    --aab) aab=1 ;;   # Google Play's bundle as well: out/nina-pocket-<apk>.aab
    --install) install=1 ;;
    --legacy) mode=legacy ;;
    --prepare) mode=prepare ;;
    *) echo "usage: ./build.sh [arm32|arm32-play|arm64|arm64-open] [--aab] [--install] [--legacy] [--prepare]" >&2; exit 2 ;;
  esac
done
apk=${apk:-$variant}   # out/nina-pocket-<apk>.apk
case "$variant" in
  arm32) GOTARGET=android/arm   API=25 MIN=25 TARGET=25 ABI=armeabi-v7a CLANG=armv7a-linux-androideabi25 ;;
  arm64) GOTARGET=android/arm64 API=25 MIN=25 TARGET=34 ABI=arm64-v8a   CLANG=aarch64-linux-android25 ;;
esac
REPO_ROOT="${REPO_ROOT:-$(cd "$here/.." && pwd)}"
FSTTM="$REPO_ROOT/fsttm-live" NINA="$REPO_ROOT/nina-live" KIOSK="$REPO_ROOT/nina-kiosk"
# nina-kiosk was acasa (renamed 2026-12-10): an older checkout of it, as F-Droid's recipe may still name it, is read too
[ -d "$KIOSK" ] || [ ! -d "$REPO_ROOT/acasa" ] || KIOSK="$REPO_ROOT/acasa"
METIS_LANG_DIR="${METIS_LANG_DIR:-$REPO_ROOT/perotheia-packages/metis-lang}"
export REPO_ROOT METIS_LANG_DIR
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"

# gradle: the wrapper builds; its ninaPrepare<Variant> task runs this script again with --prepare (below)
if [ "$mode" = gradle ]; then
  if [ ! -x "${JAVA_HOME:-/nonexistent}/bin/java" ] && [ -x /opt/android-studio/jbr/bin/java ]; then export JAVA_HOME=/opt/android-studio/jbr; fi
  V=$(echo "${variant:0:1}" | tr a-z A-Z)${variant:1}
  (cd "$here" && ./gradlew --console=plain -q "assemble${V}${store}Release")   # → out/nina-pocket-<apk>.apk (ninaApk<Variant><Store>)
  if [ -n "$aab" ]; then   # the same build's bundle, the prepared files reused
    lc=$(echo "$store" | tr A-Z a-z)
    (cd "$here" && ./gradlew --console=plain -q -Pnina.prepare=false "bundle${V}${store}Release")
    cp "$here/build/outputs/bundle/${variant}${store}Release/nina-pocket-${variant}-${lc}-release.aab" "$here/out/nina-pocket-$apk.aab"
    ls -la "$here/out/nina-pocket-$apk.aab"
  fi
  # a Play build: the classes Google Play services' code in her process needs, in its dex (scripts/dex-check.sh)
  if [ "$store" = Play ]; then bash "$here/scripts/dex-check.sh" "$here/out/nina-pocket-$apk.apk" || exit 1; fi
  # EMULATOR=1: never under a release's name
  if [ "${EMULATOR:-}" = 1 ]; then mv "$here/out/nina-pocket-$apk.apk" "$here/out/nina-pocket-$apk-emulator.apk"; apk=$apk-emulator; fi
  ls -la "$here/out/nina-pocket-$apk.apk"
  if [ -n "$install" ]; then adb install -r "$here/out/nina-pocket-$apk.apk"; fi
  exit 0
fi

export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | grep -v rc | sort -V | tail -1)
JAR=$(ls -d "$ANDROID_HOME"/platforms/android-* | sort -V | tail -1)/android.jar
out="$here/out/$variant"; rm -rf "$out"; mkdir -p "$out/classes" "$out/apk/lib/$ABI" "$out/assets/nina"
cache="$here/out/cache/$variant"; mkdir -p "$cache"
gomobile=$(command -v gomobile || echo "$HOME/go/bin/gomobile")

# prepare: the bridge (out/<variant>/classes.jar, apk/lib/<ABI>/) and her files (out/<variant>/assets/)
prepare() {
echo "== libmetis_rt ($ABI)"
rt="$METIS_LANG_DIR/runtime"
# reproducible (F-Droid verifies its build against ours): no path of this machine in the libraries; Go's -trimpath and an
# empty build id, the C and C++ sources' paths mapped to fixed names
PREFIX_MAP="-ffile-prefix-map=$REPO_ROOT=/src -ffile-prefix-map=$here=/src/nina-pocket -ffile-prefix-map=$(cd -P "$REPO_ROOT" && pwd)=/src"
"$TC/$CLANG-clang++" -std=c++17 -O2 -fPIC $PREFIX_MAP -I"$rt/include" -I"$rt/c" -c "$rt/c/metis_rt.cpp" -o "$cache/metis_rt.o"
"$TC/llvm-ar" rcs "$cache/libmetis_rt.a" "$cache/metis_rt.o"
# -lm: libc++ and the runtime use libm (Android 7's libc still exported pow; Android 17's does not: the
# Pixel 7 refused the library, "cannot locate symbol pow"); 16 KB pages: Android 15+ devices may use
# them, and warn about (or refuse) a library aligned for 4 KB
export CGO_CFLAGS="-I$rt/c $PREFIX_MAP" CGO_LDFLAGS="-L$cache -lmetis_rt -lc++_static -lc++abi -lm -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"

echo "== gomobile bind ($GOTARGET, API $API)"
# Nina's package is nina-live's mobile/ (its own module: one package, the app's and nina-local's), bound from this repo's
# nina/ (the bind module: it requires nina-live/mobile and fsttm-live, whose checkouts sit beside this one; go.mod
# replaces them by ../../<repo>). Her plugins are not linked (nina-live's plugin-unification, 2026-12-08: WASM modules,
# the same .wasm as on a desktop, below); a nina-live whose mobile/ still links nina-google-plugin and nina-ha-plugin
# gets their checkouts replaced as before when they are beside. gomobile reads go.mod's replaces, not a go.work; a
# REPO_ROOT elsewhere gets its own for the build only (go.mod and go.sum restored on exit)
export GOWORK=off GOTOOLCHAIN="${GOTOOLCHAIN_BIND:-go1.26.11}"
MOD="$here/nina"
for r in fsttm-live nina-live; do
  [ -f "$REPO_ROOT/$r/go.mod" ] || { echo "no $r beside nina-pocket ($REPO_ROOT/$r): git clone git@github.com:nina-ai-dev/$r.git" >&2; exit 1; }
done
plugrep=()
for r in nina-google-plugin nina-ha-plugin; do
  [ -f "$REPO_ROOT/$r/go.mod" ] && plugrep+=(-replace "github.com/nina-ai-dev/$r=/tmp/nina-pocket-root/$r")
done
cp "$MOD/go.mod" "$cache/go.mod.keep"; cp "$MOD/go.sum" "$cache/go.sum.keep"
trap 'cp "$cache/go.mod.keep" "$MOD/go.mod"; cp "$cache/go.sum.keep" "$MOD/go.sum"' EXIT
# the replaces through one fixed link to REPO_ROOT: Go records them in the library's build info (gomobile makes them
# absolute), and a path of this machine would make two builds differ (reproducible: F-Droid compares its build with ours)
R=/tmp/nina-pocket-root
ln -sfn "$(cd -P "$REPO_ROOT" && pwd)" "$R"
(cd "$MOD" && go mod edit -replace "github.com/nina-ai-dev/fsttm-live=$R/fsttm-live" -replace "github.com/nina-ai-dev/nina-live=$R/nina-live" \
   -replace "github.com/nina-ai-dev/nina-live/mobile=$R/nina-live/mobile" -replace "github.com/ggerganov/whisper.cpp/bindings/go=$R/nina-live/mobile/whisper-stub" \
   "${plugrep[@]}" && go mod tidy > /dev/null 2>&1 || true)
# EMULATOR=1 (arm64): under the x86_64 emulator's ARM translation (Berberis) Go's library reads the host's auxiliary
# vector from /proc/self/auxv, and takes the x86 HWCAP bits for ARM's: CPUID (bit 11), DIT (24), atomics (8). It then
# runs instructions the translation stops the app at ("Undefined instruction": mrs MIDR_EL1 in the runtime, mrs DIT
# around cgo calls, mrs ID_AA64ISAR0_EL1 in golang.org/x/sys/cpu, wazero's; claudia, 2026-12-09; GODEBUG=cpu.*=off is
# read only after). For this build only: a copy of the same Go whose internal/cpu takes no HWCAP on Android, and a
# copy of the same x/sys whose cpu reads /proc/cpuinfo (as it does on kernels older than 4.11): a plain ARMv8, no
# optional features. An x86_64 build is no way round: modernc's SQLite (nina-live's wire/kv) makes system calls that
# Android's filter refuses on x86_64 (lstat ...) and none on ARM, where they do not exist.
if [ "${EMULATOR:-}" = 1 ]; then
  [ "$variant" = arm64 ] || { echo "EMULATOR=1: arm64 only" >&2; exit 2; }
  xsys=$(cd "$MOD" && go list -m -f '{{.Dir}}' golang.org/x/sys)
  rm -rf "$cache/xsys"; cp -r "$xsys" "$cache/xsys"; chmod -R u+w "$cache/xsys"
  f="$cache/xsys/cpu/cpu_linux_arm64.go"
  grep -q '	if err := readHWCAP(); err != nil {' "$f" && grep -q '		if linuxKernelCanEmulateCPUID() {' "$f" ||
    { echo "EMULATOR=1: x/sys/cpu has changed ($xsys): look again" >&2; exit 1; }
  sed -i -e 's/	if err := readHWCAP(); err != nil {/	if err := readHWCAP(); true || err != nil { \/\/ nina-pocket EMULATOR=1/' \
         -e 's/		if linuxKernelCanEmulateCPUID() {/		if false \&\& linuxKernelCanEmulateCPUID() { \/\/ nina-pocket EMULATOR=1/' "$f"
  (cd "$MOD" && go mod edit -replace "golang.org/x/sys=$cache/xsys")
  groot=$(go env GOROOT); gv=$(go env GOVERSION); gemu="$here/out/cache/go-emulator"; tag="$gv no-hwcap 2"
  if [ "$(cat "$gemu/.from" 2>/dev/null)" != "$tag" ]; then
    rm -rf "$gemu"; cp -r "$groot" "$gemu"; chmod -R u+w "$gemu"
    f="$gemu/src/internal/cpu/cpu_arm64_android.go"
    grep -q '	hwcapInit("android")' "$f" || { echo "EMULATOR=1: Go's internal/cpu has changed ($gv): look again" >&2; exit 1; }
    sed -i 's/	hwcapInit("android")/	HWCap = 0 \/\/ nina-pocket EMULATOR=1\n	hwcapInit("android")/' "$f"
    echo "$tag" > "$gemu/.from"
  fi
  export GOTOOLCHAIN=local PATH="$gemu/bin:$PATH"
  echo "   (EMULATOR=1: $gv and x/sys $(basename "$xsys"), no HWCAP: a plain ARMv8)"
fi
# -s -w: no symbol table or DWARF in libgojni.so (its stack traces keep their function names)
# gomobile compiles its Java glue with the javac on PATH: JAVA_HOME's first (JDK 21, as F-Droid's build server and CI),
# since javac 17 and 21 write different class files and the APK would not be F-Droid's byte for byte (2026-12-08:
# identical once both used 21)
JBIN="${JAVA_HOME:+$JAVA_HOME/bin:}"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -version 2>&1 | grep -q '^javac 21' || echo "warning: javac is not 21 ($("${JAVA_HOME:+$JAVA_HOME/bin/}javac" -version 2>&1)): the APK will not match F-Droid's build" >&2
(cd "$MOD" && PATH="$JBIN$HOME/go/bin:$PATH" "$gomobile" bind -target=$GOTARGET -androidapi $API -javapkg live.fsttm -trimpath -ldflags "-s -w -buildid=" \
  -o "$out/bridge.aar" github.com/nina-ai-dev/fsttm-live/pkg/mobile github.com/nina-ai-dev/nina-live/mobile)
(cd "$out" && unzip -q -o bridge.aar classes.jar "jni/$ABI/*" && cp jni/$ABI/*.so "apk/lib/$ABI/")
# the wake word (arm64 only; the user, 2026-11-30: no reason for it on older 32-bit devices): openWakeWord's models
# and Microsoft's ONNX runtime for Android (the AAR from Maven Central, checked against its sha1; cached)
rm -rf "$out/assets/models"
# EMULATOR=1: only with ORT_SO, a runtime built without cpuinfo (scripts/onnxruntime.sh with ORT_CPUINFO=OFF): Microsoft's,
# probing the processor with cpuinfo at its start, takes the emulator's ARM translation down with a signal it cannot
# pass on; without cpuinfo it asks Android (getauxval), which the translation answers as ARM. With no ORT_SO the
# emulator's build has no wake word, as arm32 (the user, 2026-12-18: the lab must be able to run her wake word)
if [ "$variant" = arm64 ] && { [ "${EMULATOR:-}" != 1 ] || [ -n "${ORT_SO:-}" ]; }; then
  ORT_V=1.32.0; ORT_SHA1=e66a7eab2d1ce3118eb0cfb75ef190c2f4a83024   # pinned (nina-lead's review): a replaced artifact fails
  ORT_AAR="$HOME/.cache/nina-pocket/onnxruntime-android-$ORT_V.aar"
  ORT_URL="https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ORT_V/onnxruntime-android-$ORT_V.aar"
  if [ -n "${ORT_SO:-}" ]; then
    :   # ORT_SO (below) is the runtime: Microsoft's prebuilt AAR is not fetched (F-Droid: everything from source)
  elif [ ! -s "$ORT_AAR" ]; then
    mkdir -p "$(dirname "$ORT_AAR")"
    curl -fsS -o "$ORT_AAR.part" "$ORT_URL"
    echo "$ORT_SHA1  $ORT_AAR.part" | sha1sum -c --quiet - || { rm -f "$ORT_AAR.part"; echo "onnxruntime-android $ORT_V: not the pinned sha1" >&2; exit 1; }
    mv "$ORT_AAR.part" "$ORT_AAR"   # checked first: a bad download is never cached
  fi
  if [ -z "${ORT_SO:-}" ]; then
    echo "$ORT_SHA1  $ORT_AAR" | sha1sum -c --quiet - || { echo "onnxruntime-android $ORT_V: the cached AAR is not the pinned sha1 (delete $ORT_AAR)" >&2; exit 1; }
    (cd "$out" && unzip -q -o -j "$ORT_AAR" "jni/$ABI/libonnxruntime.so" -d "apk/lib/$ABI/")
  fi
  # ORT_SO: a reduced runtime in its place (scripts/onnxruntime.sh: only the operators her voice models use, 14 MB
  # instead of 36), the same version
  if [ -n "${ORT_SO:-}" ]; then install -m 644 "$ORT_SO" "$out/apk/lib/$ABI/libonnxruntime.so"; echo "   (onnxruntime: $ORT_SO)"; fi
  mkdir -p "$out/assets/models/oww" && cp "$REPO_ROOT/fsttm-live/models/oww/"*.onnx "$out/assets/models/oww/"
  mkdir -p "$out/assets/licenses" && cp "$here/third_party/onnxruntime-LICENSE.txt" "$out/assets/licenses/"   # MIT: its notice ships with it
  # the noise filter (prefs.noise_filter; the user, 2026-11-30): Silero VAD v4 in the same runtime (fsttm-live
  # internal/vad), sherpa-onnx's release, sha256 pinned; MIT, its notice beside the runtime's
  SV_SHA=9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6
  SV="$HOME/.cache/nina-pocket/silero_vad.onnx"
  if [ ! -s "$SV" ]; then
    mkdir -p "$(dirname "$SV")"   # a fresh machine (F-Droid's build server) has no cache folder yet
    curl -fsSL -o "$SV.part" "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"
    echo "$SV_SHA  $SV.part" | sha256sum -c --quiet - || { rm -f "$SV.part"; echo "silero_vad.onnx: not the pinned sha256" >&2; exit 1; }
    mv "$SV.part" "$SV"
  fi
  echo "$SV_SHA  $SV" | sha256sum -c --quiet - || { echo "silero_vad.onnx: the cached file is not the pinned sha256 (delete $SV)" >&2; exit 1; }
  mkdir -p "$out/assets/models/vad" && cp "$SV" "$out/assets/models/vad/"
  cp "$here/third_party/silero-vad-LICENSE.txt" "$out/assets/licenses/"
fi

echo "== her files (assets)"
# the composition's image pinned by image.golden, built as nina-live's build.sh does (an image left in build/
# from an older catalog is not it: 2026-11-28, the tablet shipped one without the temperament package); the
# images it superseded go (Nina refuses to start with two)
gold="v-$(cat "$NINA/catalog/domains/image.golden")"
METISC="${METISC:-$METIS_LANG_DIR/src/metisc}"
if [ ! -d "$NINA/catalog/domains/build/home.image.$gold" ]; then
  make -s -C "$METIS_LANG_DIR/src" metisc   # incremental: a stale compiler refuses newer catalogs
  built=$(cd "$NINA/catalog/domains" && "$METISC" build . | grep -o '^image home v-[0-9a-f]*' | grep -o 'v-[0-9a-f]*' | head -1)
  [ "$built" = "$gold" ] || { echo "image $built is not image.golden's ($gold)" >&2; exit 1; }
fi
for old in "$NINA"/catalog/domains/build/home.image.v-*; do [ "$old" = "$NINA/catalog/domains/build/home.image.$gold" ] || rm -rf "$old"; done
cp -rL "$NINA/catalog" "$out/assets/catalog"                    # -L: catalog/domains may be a link (the narratives' devices)
rm -rf "$out/assets/catalog/tests" "$out/assets/catalog/deploy"
# image.lock names the folders the image was built in (metisc), which would make two builds of the same rules differ;
# nina-live reads her own image's lock for its ontology units (app/binding.go sameOntology: a premises' image, her
# personality's, is checked against them, unit for unit; without it, Pocket 176: "Home controls are disabled"). Kept,
# each path cut to what follows its last /ontology/ (all sameOntology reads), or to its file name
find "$out/assets/catalog" -name image.lock | while read -r l; do
  python3 - "$l" <<'PY'
import json, sys
p = sys.argv[1]; d = json.load(open(p))
def cut(x):
    i = x.rfind('/ontology/')
    return x[i:] if i >= 0 else x.rsplit('/', 1)[-1]
def walk(o):
    if isinstance(o, dict):
        return {k: (cut(v) if k in ('path', 'dir', 'root') and isinstance(v, str) else walk(v)) for k, v in o.items()}
    if isinstance(o, list):
        return [walk(v) for v in o]
    return o
json.dump(walk(d), open(p, 'w'), indent=1, sort_keys=True)
PY
done
# her ontology (the gate of every composition with intent cards: without it she does not start, nina-live b24358a):
# beside the narratives' devices on a desktop, put inside the catalog's domains here (core.ontologyOf looks there first)
ont="$(cd -P "$NINA/catalog/domains" && cd .. && pwd)/ontology"
if [ -f "$ont/ontology.llp" ]; then
  # her planner's sandbox (nina-live core/plan.go: one image in her plan unit's build/), built as nina-live's build.sh
  # does: the plan unit at the ontology's root, or one group down (ontology/behavior/plan since nina-narratives
  # 2c97de3). Without it the app had no plan tool ("plan: no planner here", the emulator, 2026-12-14)
  plan="$ont/plan"
  if [ ! -f "$plan/domain.yaml" ]; then p=$(ls "$ont"/*/plan/domain.yaml 2>/dev/null | head -1 || true); plan=${p:+$(dirname "$p")}; fi
  if [ -n "$plan" ] && [ -f "$plan/domain.yaml" ]; then
    make -s -C "$METIS_LANG_DIR/src" metisc
    rm -rf "$plan/build"
    (cd "$plan" && "$METISC" --link . -o build --serve sandbox.llp) | grep -E '^(image|result)'
    ls "$plan"/build/plan.image.v-* > /dev/null 2>&1 || { echo "her planner's image was not built in $plan/build" >&2; exit 1; }
  else
    echo "   (no plan unit in $ont: no planner in this APK)"
  fi
  mkdir -p "$out/assets/catalog/domains/ontology" && cp -rL "$ont/." "$out/assets/catalog/domains/ontology/"
  find "$out/assets/catalog/domains/ontology" -name image.lock -delete   # as the catalog's (above)
else
  echo "no ontology beside $NINA/catalog/domains (her start refuses a catalog with intent cards without it)" >&2; exit 1
fi
cp "$NINA/mobile/home.map.json" "$out/assets/catalog/world/home.map.json"   # an empty house: no rooms, no devices (app.NoDevice)
cp "$NINA/mobile/android.yaml" "$out/assets/nina/dialogue.yaml"
cp "$NINA/mobile/nina.yaml" "$out/assets/nina/nina.yaml"
# her prompts and persona plugin: nina-core's at the version nina-live pins (nina-split step 6, 2026-12-22: nina-live
# holds no copy since ddc794c); a nina-live from before has its own prompts/ and personas/nina
PROMPTS=$NINA
if [ ! -d "$NINA/prompts" ]; then
  PROMPTS=$(cd "$NINA" && GOWORK=off go mod download github.com/nina-ai-dev/nina-core && GOWORK=off go list -m -f '{{.Dir}}' github.com/nina-ai-dev/nina-core)
  [ -f "$PROMPTS/prompts/voice.md" ] || { echo "nina-core's prompts/ not found ($PROMPTS) for $NINA" >&2; exit 1; }
fi
cp "$PROMPTS/prompts/voice.md" "$PROMPTS/prompts/premises.md" "$out/assets/nina/" # premises.md: her premise-free defaults (the charter's slots)
# her character: her persona plugin's (personas/nina, 2026-12-14), prompts/nina.md in a nina-live from before
if [ -f "$PROMPTS/personas/nina/persona.md" ]; then cp "$PROMPTS/personas/nina/persona.md" "$out/assets/nina/nina.md"
else cp "$PROMPTS/prompts/nina.md" "$out/assets/nina/nina.md"; fi
chmod u+w "$out/assets/nina/voice.md" "$out/assets/nina/premises.md" "$out/assets/nina/nina.md" # the module cache's are read-only
# Nina's own Google sign-in client (PROTOTYPE s-5621d2ba): a Desktop app client's JSON (an installed app's secret: not
# truly secret, but never committed), read by her Google setup from ~/nina/ on the phone. NINA_SIGNIN_JSON: its file.
# TODO(ci): a repository secret NINA_SIGNIN_DESKTOP_JSON (the file's content) written to $RUNNER_TEMP and passed here
# as NINA_SIGNIN_JSON (build.yml); without it the APK has none, and her setup uses the person's own client (the old way)
if [ -n "${NINA_SIGNIN_JSON:-}" ]; then
  install -m 600 "$NINA_SIGNIN_JSON" "$out/assets/nina/nina-signin-desktop.json"
else
  echo "   (no NINA_SIGNIN_JSON: no Nina sign-in client in this APK; her setup asks for the person's own)"
fi
# REPORT_ADDRESS: where Report an answer addresses its email (her Android card; MainActivity.reportAddress); without
# it the person picks the recipient in their own app, or opens a GitHub issue
if [ -n "${REPORT_ADDRESS:-}" ]; then printf '%s' "$REPORT_ADDRESS" > "$out/assets/report-address.txt"; else rm -f "$out/assets/report-address.txt"; fi
cp -rL "$KIOSK/ha-ui/www/nina" "$out/assets/nina-ui"
rm -f "$out/assets/nina-ui"/_test-* "$out/assets/nina-ui/parallax-test.html"
# her faces and scenes as nina-kiosk has them: the same files as on a host (the user, 2026-12-09: smaller phone images
# are not a target any more; one set of assets)
# her plugins (nina-live docs/design/plugin-cards.md, plugin-unification.md): each plugin's plugin.yaml, web/ and its
# WASM module, in plugins/<repo>/ (the phone's nina.yaml lists those it uses); a plugin not checked out beside is left
# out. The module (plugin.yaml's module: wasm:, built from its cmd/*-module) goes to bin/, as her marketplace installs
# it: built here from the checkout with this Go (wasip1; reproducible: -trimpath, no build id, no VCS stamp), so F-Droid
# builds it from source too. -buildvcs=false: Go stamps the module's version from its tags, and a clone with tags (F-Droid's
# srclibs: v0.18.6-0.2026…) and one without (CI's: v0.0.0-2026…) gave two modules (v0.1.107: the open APK's only difference).
# Without it the plugin's module is not started (Pixel, 2026-12-08: "no nina-google.wasm in its bin/").
for p in nina-google-plugin nina-ha-plugin; do
  [ -f "$REPO_ROOT/$p/plugin.yaml" ] || continue
  mkdir -p "$out/assets/plugins/$p" && cp "$REPO_ROOT/$p/plugin.yaml" "$out/assets/plugins/$p/"
  # its adapter: a module without one has every tool hidden from her tasks (the Fire 7, 2026-12-12: Google's 16)
  [ ! -f "$REPO_ROOT/$p/ontology.yaml" ] || cp "$REPO_ROOT/$p/ontology.yaml" "$out/assets/plugins/$p/"
  [ -d "$REPO_ROOT/$p/web" ] && cp -r "$REPO_ROOT/$p/web" "$out/assets/plugins/$p/"
  wasm=$(sed -n '/^module:/,/^[^ #]/s/^  wasm: *\([A-Za-z0-9._-]*\.wasm\).*/\1/p' "$REPO_ROOT/$p/plugin.yaml" | head -1 || true)
  cmd=$(cd "$REPO_ROOT/$p" && ls -d cmd/*-module 2>/dev/null | head -1 || true)
  [ -n "$wasm" ] || continue
  [ -n "$cmd" ] || { echo "$p: plugin.yaml names $wasm but has no cmd/*-module" >&2; exit 1; }
  mkdir -p "$out/assets/plugins/$p/bin"
  (cd "$REPO_ROOT/$p" && GOOS=wasip1 GOARCH=wasm CGO_ENABLED=0 GOFLAGS="-mod=readonly -buildvcs=false" go build -buildmode=c-shared -trimpath \
     -ldflags "-s -w -buildid=" -o "$out/assets/plugins/$p/bin/$wasm" "./$cmd")
  echo "   $p: bin/$wasm ($(stat -c %s "$out/assets/plugins/$p/bin/$wasm") bytes, $(git -C "$REPO_ROOT/$p" log --oneline -1 | cut -c1-7))"
done
# her personality (the user, 2026-12-19: "keep personality into plugin. is default into Nina and can be upgraded"), as
# nina-core ships it (nina-live packaging/tree.sh): the plugin as its commit has it, its image shipped built; listed
# shipped in nina-live mobile/nina.yaml (a later install from her marketplace runs in its place). Its ontology link (for
# its own certify.sh) is left out. Refused when its image's ontology is not her core image's, unit for unit: she would
# disable her plugins at start (sameOntology), so nina-narratives and nina-personality-plugin move together.
PERS="$REPO_ROOT/nina-personality-plugin"
[ -f "$PERS/plugin.yaml" ] || { echo "no nina-personality-plugin beside ($PERS): her rules would be missing" >&2; exit 1; }
mkdir -p "$out/assets/plugins/personality"; git -C "$PERS" archive HEAD | tar -x -C "$out/assets/plugins/personality"
rm -f "$out/assets/plugins/personality/domains/ontology"
python3 - "$out"/assets/catalog/domains/build/*.image.v-*/image.lock "$out"/assets/plugins/personality/domains/build/*.image.v-*/image.lock <<'PY'
import json, sys
def keys(path):
    out = {}
    for m in json.load(open(path))['members'].values():
        for inc in m.get('includes', []):
            i = inc['path'].rfind('/ontology/')
            if i >= 0:
                out[inc['path'][i + len('/ontology/'):]] = inc['key']
    return out
if len(sys.argv) != 3:
    sys.exit("personality: one core image and one personality image wanted, got %s" % sys.argv[1:])
hers, theirs = keys(sys.argv[1]), keys(sys.argv[2])
differ = sorted(u for u in theirs if hers.get(u) != theirs[u])
if not hers or not theirs or differ:
    sys.exit("personality: its image's ontology is not her core image's (%d/%d units; differ: %s)" % (len(hers), len(theirs), ", ".join(differ[:6])))
print("   personality: %s, its ontology hers (%d units)" % (sys.argv[2].split('/')[-2], len(theirs)))
PY
echo "   personality: $(git -C "$PERS" log --oneline -1 | cut -c1-7)"
# the app's own plugin, nina-android: its data part (plugin/: the intent table), the copy used until the marketplace's
# is installed (nina-live mobile/android.go reads the installed one first)
mkdir -p "$out/assets/plugins/nina-android" && cp -r "$here/plugin/plugin.yaml" "$here/plugin/intents.json" "$here/plugin/ontology.yaml" "$here/plugin/web" "$out/assets/plugins/nina-android/"

}

# legacy_apk: the APK without Gradle (aapt2, javac, d8, zipalign, apksigner)
legacy_apk() {
echo "== resources and manifest (aapt2)"
VERSION_CODE="${VERSION_CODE:-$(git -C "$here" rev-list --count HEAD 2>/dev/null || echo 1)}"
"$BT/aapt2" compile --dir "$here/res" -o "$out/res.zip"
# the manifest has no package attribute (Gradle's namespace and applicationId give it): aapt2 needs one
sed 's|<manifest |<manifest package="live.nina.pocket" |' "$here/AndroidManifest.xml" > "$out/AndroidManifest.xml"
"$BT/aapt2" link ${DEBUGGABLE:+--debug-mode} --manifest "$out/AndroidManifest.xml" -I "$JAR" -R "$out/res.zip" -A "$out/assets" --auto-add-overlay \
  --min-sdk-version $MIN --target-sdk-version $TARGET --version-code "$VERSION_CODE" \
  --version-name "0.1.$VERSION_CODE-$variant" --java "$out/gen" -o "$out/base.apk"   # gen: R (her status icon)

echo "== java (javac, d8)"
javac -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$JAR" -cp "$out/classes.jar" -d "$out/classes" \
  $(find "$here/src" "$here/src-noplay" "$here/src-nonear" "$out/gen" -name '*.java')   # src-noplay: no Google Play services here; src-nonear: no Near (its service and manifest are Gradle's arm64 build's)
"$BT/d8" --min-api $MIN --lib "$JAR" --output "$out/apk" $(find "$out/classes" -name '*.class') "$out/classes.jar"

echo "== apk (zip, zipalign, apksigner)"
cp "$out/base.apk" "$out/unsigned.apk"
(cd "$out/apk" && zip -q -r "$out/unsigned.apk" classes.dex lib)
"$BT/zipalign" -f -P 16 4 "$out/unsigned.apk" "$out/aligned.apk"   # -P 16: native libraries on 16 KB pages
export KEYSTORE_PASS="${KEYSTORE_PASS:-android}"   # read by apksigner from the environment, never on its command line
"$BT/apksigner" sign --ks "${KEYSTORE:-$HOME/.android/debug.keystore}" --ks-pass env:KEYSTORE_PASS \
  ${KEY_ALIAS:+--ks-key-alias "$KEY_ALIAS"} --out "$here/out/nina-pocket-$variant.apk" "$out/aligned.apk"
ls -la "$here/out/nina-pocket-$variant.apk"
}

prepare
[ "$mode" = prepare ] && exit 0
legacy_apk
if [ -n "$install" ]; then adb install -r "$here/out/nina-pocket-$variant.apk"; fi
