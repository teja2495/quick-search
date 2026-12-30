# F-Droid publishing guide for Quick Search

This project ships three published **distribution flavors** from one codebase:

| Flavor | Gradle task | Use |
|--------|-------------|-----|
| `googlePlay` (default) | `bundleGooglePlayRelease` | Google Play |
| `github` | `assembleGithubRelease` | GitHub releases |
| `fdroid` | `assembleFdroidRelease` | [F-Droid](https://f-droid.org/) |

Only the `googlePlay` flavor has Google Play in-app review and in-app updates; `github` updates through GitHub releases. The `fdroid` flavor uses the same app with no-op stubs, does not bundle Play Core libraries, and uses the system font. It also leaves out the TinyASR speech to text model (`BuildConfig.TINY_ASR` is false), whose prebuilt native library is in `app/src/standard/jniLibs/` and is packaged only in the other flavors. Web suggestions are on by default in every flavor except `googlePlay`.

## Build locally

```bash
./gradlew assembleFdroidRelease
```

APK output: `app/build/outputs/apk/fdroid/release/`

```bash
./gradlew assembleGithubRelease
```

## Upstream metadata (in this repo)

F-Droid reads listing text and graphics from:

```
fastlane/metadata/android/en-US/
```

Keep the app listing text in this `fastlane` structure. Do not duplicate summary or full description in `fdroiddata` metadata; F-Droid pulls that text from this repo.

When releasing, update `versionCode` / `versionName` in `app/build.gradle.kts`, add `changelogs/<versionCode>.txt`, and tag the release commit. If you keep the current F-Droid-specific tagging scheme, use tags like `3.7-fdroid`.

## F-Droid metadata

Quick Search is already published on F-Droid. Its build metadata lives in fdroiddata at
[`metadata/com.tk.quicksearch.yml`](https://gitlab.com/fdroid/fdroiddata/-/blob/master/metadata/com.tk.quicksearch.yml).
It auto-updates from tags matching `^([0-9.]+)-fdroid$` and declares the `NonFreeNet` anti-feature
for optional proprietary network services (AI providers, web suggestions/search integrations).
Updates only need a new tag from this repo; don't edit the fdroiddata entry unless the build or
anti-features change.

F-Droid's scanner checks the whole source tree, so the prebuilt libraries in `app/src/standard/jniLibs/`
need a `scandelete` (or `rm`) entry in fdroiddata before the first release that contains them.
The `fdroid` flavor doesn't use that folder.

## Release checklist

- [ ] Bump `versionCode` and `versionName` in `app/build.gradle.kts`
- [ ] Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`
- [ ] Tag the F-Droid release commit (current scheme: `<versionName>-fdroid`)
- [ ] `./gradlew assembleFdroidRelease` succeeds
- [ ] `./gradlew assembleGithubRelease` succeeds
- [ ] Push the tag; F-Droid discovers and builds it asynchronously

## Reproducible builds

Optional but recommended. F-Droid can verify that their APK matches yours when you publish signed release binaries and enable reproducible build metadata in fdroiddata. See https://f-droid.org/en/docs/Reproducible_Builds/
