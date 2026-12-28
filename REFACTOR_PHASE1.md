# J8 Glass Launcher — Android 10 refactor, phase 1

This package is based on the supplied J8GlassLauncher 3.1 project. It deliberately keeps the existing home-screen, clock, folder, icon editor, widget and music implementations in place.

## Added modules

- `core/LauncherRepository.java`: central LauncherApps catalogue, current accessible user profiles, package lifecycle callbacks, app launch and app-info actions.
- `core/IconCacheManager.java`: 8 MiB LRU bitmap cache, asynchronous two-thread icon rendering, disk cache with a 48 MiB soft ceiling, view-tag validation to prevent recycled-row icon races.
- `core/GlassSurfaceRenderer.java`: small wallpaper blur generated off the UI thread on startup and wallpaper-change broadcasts; reusable translucent drawable with a 1 dp specular border.
- `core/LauncherStateStore.java`: schema-versioned JSON document and non-destructive migration from existing `clock`, `folders`, `icons`, and `home` preferences.
- `drawer/AppDrawerActivity.java`: Android 10-compatible searchable app list, 120 ms debounce, A–Z jump rail, long-press actions for app info, pin-state persistence, hide and uninstall.
- `BackupActivity.java`: schema-aware JSON export/import, support for string sets and numeric values, and non-destructive restore (unknown existing preference keys are retained).

## Integration

The existing home drawer now has an **Advanced drawer** entry which opens `AppDrawerActivity`. The existing home grid, folder layout and icon editor are not replaced.

The new `LauncherRepository`, `IconCacheManager`, `GlassSurfaceRenderer` and `LauncherStateStore` are standalone modules. The next integration pass should inject shared instances into `MainActivity` and remove its duplicate package scan / icon work only after regression testing.

## Deliberate limitations in this phase

- Pin-to-home records a component in `home/pinned_apps`; MainActivity's home placement model is not yet migrated to consume this key.
- Hidden apps are stored in `home/hidden_apps` and excluded from the advanced drawer. A biometric-protected hidden-app vault and unhide UI are not implemented yet.
- The A–Z rail jumps to the first matching visible label; it is not a pixel-accurate fast-scroll scrubber.
- Work-profile catalogue entries are queried through `LauncherApps.getProfiles()`, but cross-profile launch behavior depends on device/profile policy.
- Dynamic shortcut presentation, notification badges, widget resize UI, configurable grid/dock pages, adaptive wallpaper colour extraction, and double-tap lock are not part of this phase.
- The original MusicCard polling implementation is retained for now; changing media-session lifecycle needs separate device testing.

## Build

Project settings remain `compileSdk 34`, `targetSdk 29`, `minSdk 29`, Java 8. No new third-party dependencies were added.

A build was attempted in the packaging environment but Gradle could not download its configured Gradle 8.7 distribution because network DNS access was unavailable. No APK is claimed as build-verified. Open the project in Android Studio on the Windows PC, sync Gradle, and run `:app:assembleDebug` before installing on the Galaxy J8.

## Device verification

1. Install over the current launcher build and verify existing home positions, folders and icon customizations.
2. Open Advanced drawer; verify app launch, app-info, hide, uninstall and search.
3. Install/update/remove a test app and reopen the drawer to confirm package catalogue refresh.
4. Test icon rows while quickly scrolling; recycled rows must not show another app's icon.
5. Change wallpaper and reopen the home screen; blur should regenerate once, not while scrolling.
6. Export a backup, change a setting, restore the backup and verify the restored values.
7. Observe RAM after repeated drawer open/close cycles and check that no background worker remains after the drawer is destroyed.
