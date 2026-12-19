# Modifications to Upstream PojavLauncher / Amethyst-Android

## Upstream Attribution & License
This project is built on top of **Angel Aura Amethyst-Android** (an active fork of **PojavLauncher**), licensed under the **GNU Lesser General Public License v3.0 (LGPLv3)**. See [LICENSE](../LICENSE) for the full license text.

All core Minecraft Java Edition execution, JVM/JRE launching, LWJGL3 compatibility, native library extraction, authentication, mod loader installers, and renderer bridges (`MainActivity`, `JREUtils`, `Tools`, `NewJREUtil`, `GLInfoUtils`, `app_pojavlauncher/src/main/jni/*`) are preserved intact to maintain upstream compatibility.

---

## Modified Upstream Files
| File | Modification |
|---|---|
| `app_pojavlauncher/build.gradle` | Added `androidx.recyclerview:recyclerview:1.3.2`, `junit:junit:4.13.2`, and `testOptions { unitTests.returnDefaultValues = true }`. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/value/launcherprofiles/MinecraftProfile.java` | Updated `getDefaultProfile()` from hardcoded `"1.7.10"` to `LATEST_RELEASE` so new installs automatically track the latest stable Minecraft Java Edition release from Mojang's official manifest. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/LauncherActivity.java` | Added `Section` enum, 8-section navigation bar wiring, `navigateToSection()`, fragment-to-tab syncing, and live `applyAccentTheme()`. Preserved `mcAccountSpinner`, `ProgressLayout`, `ModloaderInstallTracker`, `AsyncVersionList`, and launch listeners. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/fragments/MainMenuFragment.java` | Updated Home screen with active setup summary (version, loader, RAM, renderer), live GPU/thermal status card, crash diagnostics dialog shortcut, accent theming, and allowed opening the local game directory on offline accounts while keeping `mcVersionSpinner` and Play flow intact. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/fragments/SelectAuthFragment.java` | Allowed selecting Local (offline) account creation directly without requiring an existing Microsoft account. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/fragments/LocalLoginFragment.java` | Removed the existing-online-profile gate, added trimmed username validation (`isValidOfflineUsername`), and returned cleanly to the main menu via `backToMainMenu`. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/prefs/screens/LauncherPreferenceFragment.java` | Added Launcher Accent Color picker dialog and Crash Logs & Diagnostics shortcut. |
| `app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/ExitActivity.java` | Integrated automated `CrashLogManager.analyzeLatestCrash()` diagnostics into abnormal game exit dialogs. |
| `app_pojavlauncher/src/main/res/layout/activity_pojav_launcher.xml` | Added scrollable 8-section dark navigation bar (`Home`, `Versions`, `Mods`, `Shaders`, `Resource Packs`, `GitHub`, `Graphics`, `Settings`). |
| `app_pojavlauncher/src/main/res/layout/fragment_launcher.xml` | Redesigned Home screen with modern dark dashboard cards and quick actions grid. |
| `app_pojavlauncher/src/main/res/values/colors.xml` | Refined dark theme surface, border, text, accent, and status palette. |
| `app_pojavlauncher/src/main/res/values/strings.xml` | Added strings for navigation tabs, Home dashboard cards, accent color picker, and crash diagnostics. |
| `app_pojavlauncher/src/main/res/xml/pref_main.xml` | Added "Appearance & Diagnostics" preference category. |
| `.github/workflows/android.yml` | Added `testDebugUnitTest` step and guarded signed release builds when signing secrets are absent so forks always publish installable debug APK artifacts. |

---

## New Modules Added

### MediaTek GPU Detection, Renderers, Performance & Theming (`net.kdt.pojavlaunch.mediatek`)
- `GpuInfo.java` — Immutable snapshot of OpenGL ES, GLSL, driver, extensions, Vulkan version/level, SoC, ABI/ARM64, Mali architecture classification, RAM, and display specs.
- `GpuDetector.java` — EGL14/GLES3+2 hardware probe, Vulkan feature bitfield decoder, MediaTek SoC & Mali architecture classifier, and read-only Android thermal status / battery temperature reader.
- `RenderingBackendManager.java` — Evaluates MobileGlues, GL4ES/Krypton Wrapper, Kopper Zink, legacy Zink, LTW, and optional ANGLE with device-specific compatibility tiers (`RECOMMENDED`, `COMPATIBLE`, `EXPERIMENTAL`, `UNSUPPORTED`). Refuses to enable unsupported backends.
- `PerformanceManager.java` — Implements `Performance`, `Balanced`, and `Visual` mobile presets, safe ARM64/32-bit RAM allocation, `LauncherPreferences` + `options.txt` synchronization, and read-only thermal-aware recommendations.
- `AccentThemeManager.java` — Manages 6 customizable dark-mode accent palettes persisted in `SharedPreferences`.

### Version, Mod, Shader, Resource Pack, GitHub & Crash Managers
- `net.kdt.pojavlaunch.versions.VersionManager` — Dynamic `latest-release` / `latest-snapshot` lookup, installed version scanning, Java major version requirement inference (8/17/21/25), mod loader detection, and profile switching.
- `net.kdt.pojavlaunch.mods.{ModInfo, ModManager}` — Parses `fabric.mod.json`, `quilt.mod.json`, `META-INF/neoforge.mods.toml`, `META-INF/mods.toml`, and legacy `mcmod.info`; checks missing required dependencies and MC version ranges; supports enable/disable toggle, ZIP-validated JAR import, and `config/` file editing.
- `net.kdt.pojavlaunch.shaders.{ShaderPackInfo, ShaderManager}` — Scans shader packs, detects desktop-only/heavy features (`.csh` compute, `.gsh` geometry, `.tcs`/`.tes` tessellation, SSBO/imageLoadStore, ray tracing, GLSL 430+) with honest Mali warnings, syncs `config/iris.properties` and `optionsshaders.txt`, and validates shader ZIP imports.
- `net.kdt.pojavlaunch.resources.{ResourcePackInfo, ResourcePackManager}` — Parses `pack.mcmeta`, syncs enabled packs with `options.txt` `resourcePacks`, and validates ZIP imports.
- `net.kdt.pojavlaunch.github.{GitHubModels, GitHubApiClient}` — Searches GitHub repositories, fetches releases & changelogs, parses direct GitHub URLs/`owner/repo`, tags compatibility, enforces HTTPS GitHub asset hosts, validates ZIP/JAR magic bytes + SHA-256, and never auto-executes downloaded files.
- `net.kdt.pojavlaunch.crash.CrashLogManager` — Analyzes `latestlog.txt` and `crash-reports/` signatures (OOM, Java version mismatch, mod dependency conflict, GLSL/Mali/OpenGL errors, native signals).

### New UI Fragments & Resources
- `VersionsFragment` / `fragment_versions.xml` / `item_version_row.xml`
- `ModsFragment` / `fragment_mods.xml` / `item_mod_row.xml`
- `ShadersFragment` / `fragment_shaders.xml` / `item_shader_row.xml`
- `ResourcePacksFragment` / `fragment_resource_packs.xml` / `item_resource_pack_row.xml`
- `GitHubBrowserFragment` / `fragment_github_browser.xml` / `item_github_repo.xml`
- `GraphicsFragment` / `fragment_graphics.xml`
- Dark theme drawables: `bg_dark_card.xml`, `bg_dark_chip.xml`, `bg_dark_input.xml`, `bg_badge_ok.xml`, `bg_badge_warn.xml`, `bg_badge_error.xml`.

### Unit Tests (`app_pojavlauncher/src/test/java/net/kdt/pojavlaunch/`)
- `GpuDetectorTest.java`
- `RenderingBackendManagerTest.java`
- `PerformanceManagerTest.java`
- `ModManagerTest.java`
- `ShaderManagerTest.java`
- `GitHubApiClientTest.java`
- `CrashLogManagerTest.java`
