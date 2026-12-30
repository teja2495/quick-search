#!/usr/bin/env bash
# Rebuilds app/src/standard/jniLibs/<abi>/libquicksearch_tinyasr.so from TinyASR's source.
#
#   native/tinyasr/build.sh
#
# Needs git, cargo with the three Android targets below (`rustup target add ...`), and an Android NDK
# in ANDROID_NDK_HOME (default: the newest one in ~/Library/Android/sdk/ndk).
set -euo pipefail
cd "$(dirname "$0")"

# Update together with the model revision and checksums in TinyAsrModels.kt.
REVISION=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
MIN_SDK=24

here=$PWD
output=$here/../../app/src/standard/jniLibs
ndk=${ANDROID_NDK_HOME:-$(ls -d "$HOME"/Library/Android/sdk/ndk/* | sort -V | tail -1)}
tools=$(echo "$ndk"/toolchains/llvm/prebuilt/*/bin)
work=${TINYASR_BUILD_DIR:-$(mktemp -d)}

if [[ ! -d $work/source/.git ]]; then
    git init -q "$work/source"
    git -C "$work/source" remote add origin https://github.com/dkaraush/tinyasr.git
fi
git -C "$work/source" config core.sparseCheckout true
printf '/src/\n/include/\n/Cargo.toml\n/LICENSE\n/README.md\n' > "$work/source/.git/info/sparse-checkout"
git -C "$work/source" fetch -q --depth 1 --filter=blob:none origin "$REVISION"
git -C "$work/source" checkout -q --detach "$REVISION"

build() {
    local abi=$1 target=$2 clang=$3 features=${4:-}
    # Local paths would otherwise end up in the panic messages of a public binary.
    (cd "$work/source" &&
        RUSTFLAGS="--remap-path-prefix=$work=tinyasr --remap-path-prefix=$HOME=home $features" \
            cargo rustc -q --release --lib --crate-type staticlib --features c-api \
            --target "$target" --target-dir "$work/$abi")
    mkdir -p "$output/$abi"
    # 16 KB pages are required on newer devices. Only the JNI functions stay exported.
    "$tools/$clang$MIN_SDK-clang" -shared -fPIC -O2 -fvisibility=hidden -I"$work/source/include" \
        "$here/tinyasr_jni.c" "$work/$abi/$target/release/libtinyasr.a" \
        -Wl,--exclude-libs,ALL -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,--no-undefined \
        -Wl,-soname,libquicksearch_tinyasr.so -s -lm -ldl -o "$output/$abi/libquicksearch_tinyasr.so"
}

build arm64-v8a aarch64-linux-android aarch64-linux-android &
arm64=$!
build armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi "-C target-feature=+neon" &
arm=$!
build x86_64 x86_64-linux-android x86_64-linux-android &
x86=$!
wait $arm64
wait $arm
wait $x86
ls -l "$output"/*/libquicksearch_tinyasr.so
