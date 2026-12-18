# Optical Architecture & Backend Compatibility

## Visual Ground Truth Findings (iOS 26 References)

1. **Optical Grid Study (`1000762575.jpg`)**
   - Clear glass thumbs riding over blue & rainbow slider tracks bend light strongly *only* within the rounded perimeter bevel while leaving the optical core crisp and undistorted.
   - Modeled using a **Toric meniscus curve**: `curve(u) = 1 - sqrt(1 - u²)` where `u = 1 - clamp(innerDist / bevelWidth, 0, 1)`.
   - Organic merging of adjacent capsules is achieved with polynomial **smooth-minimum (`smin`)** SDF blending across up to 8 shapes in a single fragment pass.
   - The circular `+` button exhibits a subtle bright **caustic glow** underneath; the green toggle thumb reflects faint green edge bleed.

2. **Alert Dialog & Action Pills (`1000762574.jpg`)**
   - Large Regular glass sheets use a gentler **Smooth quadratic fillet** (`0.25*u + 0.75*u²`), higher blur radius (`14.dp`), soft translucent backing, and wide low-alpha ambient shadow.
   - Tinted primary buttons (`Accept`, `Plant Seed`) preserve specular rim highlights on top of saturated color tinting.

3. **Photos Floating Tab Bar (`1000762576.jpg`)**
   - Pill-shaped Regular Liquid Glass container hosting a gliding active indicator with spring damping `0.76` and stiffness `340`.

4. **Control Center (`1000762573.jpg`)**
   - Dark blurred wallpaper refracted through high-vibrancy (`1.48x`) rounded cards and circular controls with crisp **dual-lobe specular rim lighting**: bright key lobe (`-135°` top-left) plus antipodal rebound lobe (`+45°` bottom-right).

## Multi-Backend Rendering Compatibility Matrix

The library preserves a single public API (`LiquidGlassSurface`, `LiquidGlassGroup`, `Modifier.liquidGlass`, `LiquidGlassBackdrop`) across all supported Android versions:

| Android Version | Primary Backend | Fallback Backend | Optical Features |
| :--- | :--- | :--- | :--- |
| **API 33+ (Android 13+)** | `AGSL RuntimeShader` (`LiquidGlassAgslBackend`, `@RequiresApi(33)`) | `OpenGL ES 3.0/2.0` → `Hardware Blur` | Full meniscus refraction, RGB chromatic dispersion, Fresnel specular rim, vibrancy, arbitrary SDF paths, `smin` merging, touch glow |
| **API 31–32 (Android 12/12L)** | `OpenGL ES 3.0` (`LiquidGlassGlesEngine`, shared `EGL14` context) | `OpenGL ES 2.0` → `Hardware Blur` | Full meniscus refraction, 2-pass separable Gaussian blur FBO, RGB chromatic dispersion, Fresnel specular rim, vibrancy, arbitrary SDF textures, `smin` merging, fluid morphing, touch glow |
| **API 24–30 (Android 7.0–11)** | `OpenGL ES 3.0 / 2.0` (`LiquidGlassGlesEngine`) | `Canvas Frost` | Same GLES optical shader pipeline where EGL/GLES succeeds; translucent frosted Canvas fallback otherwise |

### Note on OpenGL ES Backend Integration
- `LiquidGlassGlesEngine` uses a **single shared `EGL14` context** and dedicated `HandlerThread` (`LiquidGlassGL`) for the entire process.
- Each `LiquidGlassBackdropState` uploads a throttled (~30 Hz max, coalesced) backdrop bitmap into **one shared `GL_TEXTURE_2D`**, reused across all glass surfaces sampling that backdrop.
- `LiquidGlassSurface` and `LiquidGlassGroup` render via lightweight `LiquidGlassGlesTextureView` instances sharing that EGL context (zero `glReadPixels` stall on present).
- All `android.graphics.RuntimeShader` references are strictly isolated inside `@RequiresApi(33)` `LiquidGlassAgslBackend` so ART never verifies or loads API 33 classes on Android 12 or earlier.
- Note: `Modifier.liquidGlass()` used directly outside `LiquidGlassSurface` cannot emit a `TextureView`; on API 31–32 it safely renders `RenderEffect.createBlurEffect` + rim highlight with zero crashes.

## Platform-Specific Constraints & Crash Safety

- **No cyclic `RenderNode` trees:** Always place `Modifier.liquidGlassBackdrop(backdrop)` on a **sibling background layer**, never on an ancestor container wrapping glass surfaces that sample that same `backdrop`. Placing a glass surface inside its own recorded backdrop caused an infinite `SkiaDisplayList::prepareListAndChildren` ↔ `RenderNode::prepareTreeImpl` recursion and native `SIGSEGV` stack overflow in `libhwui.so` (reproduced on Android 12 API 31). Both sample screens have been fixed and a runtime `backdrop.isRecording` cycle guard prevents recursive sampling crashes even for external callers.
- **Cross-window sampling:** Android forbids sampling pixels rendered by other apps/windows without privileged system APIs or `MediaProjection`. Backdrop sampling operates strictly within the host app's `GraphicsLayer` (Compose) or `RenderNode` (Views).
- **Video surfaces (`SurfaceView`):** Hardware-overlay `SurfaceView` buffers bypass View/Compose `Canvas` recording. Use `TextureView` (Media3 `PlayerView` with `surface_type="texture_view"`) when live video frames must refract through Liquid Glass.
