# Hiding a feature until a later release

All work lands on `main`. A finished feature that shouldn't ship in the next update of the current
release goes behind a `FeatureFlag`. Flag a feature only when the user asks to hide or hold it
back; bug fixes and everything else ship as usual.

- [FeatureFlag.kt](FeatureFlag.kt) lists the hidden features. The list is the only record of them.
- [HiddenFeatures.kt](HiddenFeatures.kt) stores one on/off switch per device. Seven quick taps on
  the version at the bottom of Settings turn all hidden features on or off, in any build.
- Never comment code out or add a one-off constant to hide something.

## Hide a feature

1. Add an entry to `FeatureFlag` with a one-line KDoc saying what the user would see. If it has a
   GitHub issue, end the KDoc with `Refs #N`, so an update of the current release leaves it open.
2. Check `FeatureFlag.X.isEnabled` at every way in: the Settings row, the app-setting search result
   (`AppSettingsSearchHandler.computeVisible`) and its inline controls, menus, gestures, aliases,
   and home sections.
3. If the feature stores a setting, return its default while the flag is off (see
   `UiPreferencesCore.getOverlayTransparency`), so a value saved while unlocked has no effect.
4. Read the flag where it is used. Don't copy it into a `val`, a `remember` without it as a key, or
   UI state that `SearchViewModel.onSettingsImported` doesn't reload; toggling calls that function.
5. A search engine only needs `featureFlag = FeatureFlag.X` on its `SearchEngine` entry.
   List engines with `SearchEngine.visibleEntries()`, not `entries`.

With the flag off the app must behave exactly as it did before the feature. Strings, resources,
manifest entries, and data migrations ship either way, so they must be harmless on their own.

## Release a feature

The `github-release` skill does this for every flag in a new version. To release one earlier, do
the same for that flag only:

1. Delete its `FeatureFlag` entry. Compiler errors now show every use.
2. At each use, keep the code for the enabled case and delete the check, the disabled branch, and
   unused imports. On a `SearchEngine` entry, delete the `featureFlag` line.
3. Keep the system itself, even when no flags are left: `FeatureFlag` (an empty enum is
   `enum class FeatureFlag { ; ... }`), `HiddenFeatures`, the version taps, and
   `SearchEngine.featureFlag`.
