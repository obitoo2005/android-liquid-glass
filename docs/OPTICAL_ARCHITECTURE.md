# Optical Architecture & Reference Analysis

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

## Platform-Specific Limitations

- **AGSL `RuntimeShader` requires Android 13 (API 33+):** On API 31–32 the library uses hardware `RenderEffect.createBlurEffect` with procedural rim strokes; on API 24–30 it falls back gracefully to translucent frosted tinting.
- **Cross-window sampling:** Android forbids sampling pixels rendered by other apps/windows without privileged system APIs or `MediaProjection`. Backdrop sampling operates strictly within the host app's `GraphicsLayer` (Compose) or `RenderNode` (Views).
- **Video surfaces (`SurfaceView`):** Hardware-overlay `SurfaceView` buffers bypass View/Compose `Canvas` recording. Use `TextureView` (Media3 `PlayerView` with `surface_type="texture_view"`) when live video frames must refract through Liquid Glass.
- **Nested glass:** Avoid feeding a glass surface's own output layer back into its backdrop to prevent recursive feedback loops.
