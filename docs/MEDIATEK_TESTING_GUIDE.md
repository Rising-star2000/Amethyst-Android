# MediaTek Testing & Benchmarking Guide (Primary Target: Infinix GT 30 Pro)

## Target Device Hardware Profile (Infinix GT 30 Pro)
| Component | Specification |
|---|---|
| **SoC** | MediaTek Dimensity 8350 Ultimate (4 nm) |
| **CPU** | Octa-core ARM64 (4× Cortex-A715 up to 3.35 GHz + 4× Cortex-A510 up to 2.2 GHz) |
| **GPU** | ARM Mali-G615 MC6 (Valhall Gen 4) |
| **Memory** | 8 GB / 12 GB LPDDR5X |
| **Display** | 6.78″ 1.5K (1224 × 2720) AMOLED, 60/90/120/144 Hz |
| **OS** | Android 15 (XOS 15) / Android 16 updates |
| **Expected Runtime Info** | Verify exact live `GL_VERSION`, driver string (e.g., `v1.rXXp0`), Vulkan version, and extensions in **Graphics → GPU & Hardware Inspector** on the physical device. |

---

## Rendering Backend Evaluation Matrix (Mali-G615 MC6)
| Backend | API Stack | Status on Mali-G615 | Notes |
|---|---|---|---|
| **MobileGlues** (`opengles_mobileglues`) | OpenGL 4.x → OpenGL ES 3.2 | **Recommended** | Primary backend for Minecraft 1.17+ and compatible Iris/OptiFine shader packs on Mali Valhall. Default GLSL cache: 128 MB. |
| **GL4ES / Krypton Wrapper** (`opengles2`) | Desktop GL → GLES 2/3 | **Compatible** (if bundled) | Fast for vanilla & older Minecraft releases; limited modern shader support. |
| **Kopper Zink** (`opengles3_desktopgl_zink_kopper`) | OpenGL 4.6 → Mesa Zink → System Vulkan | **Experimental** | Uses the OEM Mali Vulkan driver (Turnip is Adreno-only and never loaded on Mali). Test carefully for driver crashes or rendering glitches. |
| **ANGLE** (toggle) | GLES → Vulkan/GLES translation | **Optional / Test** | Disabled by default; enable per-profile only when comparing stability or FPS against native Mali GLES. |
| **Zink Legacy (`libOSMesa.so`)** | OpenGL → OSMesa Zink → Vulkan | **Unsupported / Unbundled** | Replaced by Kopper Zink; never auto-enabled. |

---

## On-Device Verification Checklist
Record results directly from the physical Infinix GT 30 Pro after installing the APK built from GitHub Actions (`app-debug.apk`) or local `./gradlew :app_pojavlauncher:assembleDebug`.

### 1. Hardware Detection
- [ ] Open **Graphics → GPU & Hardware Inspector**.
- [ ] Confirm GPU reports `Mali-G615`, vendor `ARM`, SoC indicates MediaTek Dimensity 8350 / MTxxxx, ABI reports `arm64-v8a`.
- [ ] Record exact `Driver`, `OpenGL ES` version, `Vulkan` version, and `Extensions` count.
- [ ] Confirm `MobileGlues` is marked **Recommended** and `Turnip` is NOT active.

### 2. Core Gameplay & Versions
- [ ] **Versions** tab fetches official Mojang manifest and shows current **Latest Release** (no hardcoded version).
- [ ] Launch **Latest Stable Release** (vanilla) — verify login, world load, audio, and 5+ min gameplay.
- [ ] Launch an **older release** (e.g., `1.16.5` with Java 8 or `1.20.4` with Java 17) — verify automatic Java runtime selection.

### 3. Mod Loaders & Mods
- [ ] Install & launch **Fabric** + import a mod JAR (e.g., Fabric API + Lithium/FerriteCore).
- [ ] Verify **Mods** tab toggles `.jar` ↔ `.jar.disabled`, detects missing dependencies, and warns on MC version mismatch.
- [ ] Test **Forge** profile installation and launch.
- [ ] Test **NeoForge** profile installation and launch.
- [ ] Test **Quilt** profile installation (where supported for the MC version).
- [ ] Test **Mods → Configs** inline config editing.

### 4. Shaders & Resource Packs
- [ ] Install **Iris Shaders** (Fabric/NeoForge) or **OptiFine**.
- [ ] Import a lightweight shader pack ZIP — confirm **Compatible** / **Caution on Mali** badge and any detected `.csh`/`.gsh`/GLSL 430+ warnings.
- [ ] Test toggling shaders on/off and switching quality (`Off` / `Low` / `Medium` / `High`).
- [ ] Import and enable a **Resource Pack** ZIP — confirm `options.txt` updates and textures load in-game.

### 5. Controls & Long Session Stability
- [ ] Test touchscreen controls (custom controls editor + virtual mouse).
- [ ] Test external USB/Bluetooth keyboard and mouse input.
- [ ] Run a 30+ minute gameplay session comparing **Performance**, **Balanced**, and **Visual** presets.
- [ ] Verify thermal banner reacts accurately to device temperature (Android thermal protection stays active at all times).
- [ ] Trigger a deliberate crash/bad config and verify **ExitActivity** and **Crash Logs & Diagnostics** report probable cause and recovery steps.

### Benchmark Log Template
| Test Case | MC Version | Backend | Preset | Resolution | Avg FPS | Peak RAM (MB) | Battery Temp (°C) | Notes / Stability |
|---|---|---|---|---|---|---|---|---|
| Vanilla Latest | | MobileGlues | Performance | 70% | | | | |
| Vanilla Latest | | MobileGlues | Balanced | 85% | | | | |
| Vanilla Latest | | MobileGlues | Visual | 100% | | | | |
| Vanilla Latest | | Kopper Zink | Balanced | 85% | | | | |
| Fabric Modded | | MobileGlues | Balanced | 85% | | | | |
| Iris + Lite Shader | | MobileGlues | Balanced | 85% | | | | |
