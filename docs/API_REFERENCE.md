# API Reference

## `io.liquidglass.core`

### `LiquidGlassStyle`
Immutable optical material descriptor:
- `glassThickness: Float = 1.0f` — scales refraction displacement (`[0.2 .. 2.5]`).
- `bevelWidthDp: Float = 14f` — thickness of the curved edge refraction band.
- `refractionAmountDp: Float = 20f` — maximum backdrop displacement magnitude along boundary normal.
- `blurRadiusDp: Float = 10f` — Gaussian blur radius prior to optical refraction (`0` = crystal clear).
- `opacity: Float = 1.0f` — final premultiplied surface opacity.
- `tintColor: Int` — ARGB glass tint color (`alpha` controls blend weight).
- `vibrancy: Float = 1.42f` — saturation multiplier matching Apple vibrancy pipeline.
- `brightness: Float = 0.02f`, `contrast: Float = 1.04f`.
- `rimProfile: RimProfile = RimProfile.TORIC` (`TORIC`, `SMOOTH`, `DROPLET`).
- `specularIntensity: Float = 1.0f` — dual-lobe rim specular & Fresnel brightness.
- `chromaticAberration: Float = 0.22f` — RGB wavelength splitting near curved rim (`[0 .. 1]`).
- `lightAngleDegrees: Float = -135f` — key light direction (`-135°` = top-left key + bottom-right rebound).
- `shadowElevationDp: Float = 14f`, `shadowAlpha: Float = 0.16f`, `causticGlowAlpha: Float = 0.0f`.
- `isDark: Boolean? = null`.

**Presets:**
- `LiquidGlassStyle.Regular` — balanced frosted legibility for light sheets, dialogs, and navigation bars.
- `LiquidGlassStyle.RegularDark` — dark mode Regular glass (Control Center cards).
- `LiquidGlassStyle.Clear` — minimal blur, strong toric meniscus refraction, RGB dispersion, caustic halo.
- `LiquidGlassStyle.Droplet` — high-curvature lens preset for circular FABs, slider thumbs, toggle knobs.
- `LiquidGlassStyle.tinted(color, tintStrength, isDark)` — vibrant tinted primary action glass pills.

### `LiquidGlassEffectController`
Reusable per-surface GPU controller caching compiled `RuntimeShader` instances:
- `buildSingleSurfaceEffect(...)`
- `buildGroupMergeEffect(...)`

### `LiquidGlassCapabilities`
- `detectTier(sdkInt): LiquidGlassTier`
- `selectBackend(sdkInt, agslAvailable, glesAvailable, glesIsEs30, forceGles): LiquidGlassBackend`
- `supportsFullAgsl(sdkInt): Boolean`
- `isReduceMotionEnabled(context): Boolean`
- `isHighContrastPreferred(context): Boolean`

### `LiquidGlassDiagnostics`
Thread-safe runtime diagnostics singleton tracking device info, GPU renderer/vendor, OpenGL ES version, active backend (`AGSL`, `OPEN_GL_ES_3`, `OPEN_GL_ES_2`, `HARDWARE_BLUR`, `LEGACY_FROST`), shader compilation status, FPS, backdrop uploads, active GLES surfaces, and recent initialization errors:
- `snapshot(): LiquidGlassDiagnosticsSnapshot`
- `forceGlesBackend: Boolean` — test override to run OpenGL ES on API 33+ devices
- `addListener(...)` / `removeListener(...)` / `clearErrors()`

### `io.liquidglass.core.gles`
- `LiquidGlassEglContext` — shared `EGL14` context manager (ES 3.0 with ES 2.0 fallback).
- `LiquidGlassGlesRenderer` — GLSL shader compiler/linker, 2-pass separable Gaussian blur FBO, single & group optical renderer.
- `LiquidGlassGlesEngine` — singleton GL thread + shared backdrop texture manager.
- `LiquidGlassGlesTextureView` — lightweight `TextureView` hosting an attached `EGLSurface`.

## `io.liquidglass.compose`

- `rememberLiquidGlassBackdrop(): LiquidGlassBackdropState`
- `Modifier.liquidGlassBackdrop(backdrop: LiquidGlassBackdropState)`
- `Modifier.liquidGlass(backdrop, style, shape, interactive, isDarkTheme)`
- `LiquidGlassSurface(backdrop, modifier, style, shape, interactive, isDarkTheme, contentAlignment, content)`
- `LiquidGlassGroup(backdrop, shapes, modifier, style, mergeRadius, isDarkTheme, content)`
- `LocalLiquidGlassAccessibility`

**Built-in Components (`io.liquidglass.compose.components`)**:
- `LiquidGlassButton`
- `LiquidGlassTabBar`
- `LiquidGlassSlider`
- `LiquidGlassToggle`
- `LiquidGlassDialog`

## `io.liquidglass.views`

- `LiquidGlassBackdropLayout` — records child hierarchy into a hardware `RenderNode` (API 29+).
- `LiquidGlassFrameLayout` — XML-configurable glass `ViewGroup` bound via `bindBackdrop()`.
- `LiquidGlassView` — lightweight leaf glass `View`.
