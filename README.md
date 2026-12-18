# Android Liquid Glass Library

A production-ready, native Android optical rendering library recreating Apple's **Liquid Glass** design system (iOS 26) in **Kotlin**, **Jetpack Compose**, and **Android Views**, powered by **AGSL `RuntimeShader`** and **`RenderEffect`** on the GPU.

No WebView, no HTML/CSS, no pre-rendered glass textures, and no fake static white borders. Every glass surface dynamically refracts, magnifies, disperses, blurs, and lights the live content behind it in real time.

## Modules

| Module | Artifact | Description |
| :--- | :--- | :--- |
| `:liquid-glass-core` | `io.liquidglass:liquid-glass-core:1.0.0` | AGSL shaders, `LiquidGlassStyle` presets, `LiquidGlassEffectController`, SDF/physics math, shadow/caustic painter, API tier detection |
| `:liquid-glass-compose` | `io.liquidglass:liquid-glass-compose:1.0.0` | Compose-first API: `Modifier.liquidGlass()`, `LiquidGlassSurface`, `LiquidGlassGroup` (metaball `smin` merging), `LiquidGlassBackdrop`, ready-to-use components |
| `:liquid-glass-views` | `io.liquidglass:liquid-glass-views:1.0.0` | Traditional Android Views interop: `LiquidGlassBackdropLayout`, `LiquidGlassFrameLayout`, `LiquidGlassView`, XML attributes |
| `:sample-app` | — | Reference Validation scenes, Animated/Scrolling Gallery, and interactive Optical Playground |
| `:benchmark` | — | AndroidX Macrobenchmark `FrameTimingMetric` suite for 60/120 FPS validation |

## Rendering Tiers & Platform Compatibility

| Tier | Android API | Pipeline |
| :--- | :--- | :--- |
| `FULL_AGSL` | API 33+ (Android 13+) | Full AGSL `RuntimeShader` + `RenderEffect` chain: Gaussian blur -> SDF meniscus refraction -> RGB chromatic dispersion -> dual-lobe Fresnel specular rim lighting -> vibrancy & touch glow |
| `HARDWARE_BLUR` | API 31–32 (Android 12/12L) | Hardware `RenderEffect.createBlurEffect` + adaptive translucent tint + crisp procedural rim highlight & shadow |
| `LEGACY_FROST` | API 24–30 (Android 7.0–11) | Translucent frosted surface + procedural rim highlight & ambient drop shadow (graceful fallback, zero crashes) |

## Quick Start (Jetpack Compose)

```kotlin
val backdrop = rememberLiquidGlassBackdrop()

Box(Modifier.fillMaxSize()) {
    // 1. Record live background (images, gradients, scrolling grids, animations, video)
    MyBackgroundContent(
        modifier = Modifier
            .fillMaxSize()
            .liquidGlassBackdrop(backdrop)
    )

    // 2. Apply Liquid Glass to any composable with any shape
    LiquidGlassSurface(
        backdrop = backdrop,
        style = LiquidGlassStyle.Regular, // or .Clear, .Droplet, .RegularDark, .tinted(...)
        shape = RoundedCornerShape(28.dp),
        interactive = true, // elastic spring press + pointer-tracking specular highlight
        modifier = Modifier.align(Alignment.Center)
    ) {
        Text("Hello, Liquid Glass")
    }
}
```

Or use the universal modifier directly on any existing component:

```kotlin
Row(
    modifier = Modifier
        .liquidGlass(backdrop = backdrop, style = LiquidGlassStyle.Clear, shape = CircleShape)
        .padding(horizontal = 20.dp, vertical = 12.dp)
) { ... }
```

### Organic Merging (`LiquidGlassGroup`)

```kotlin
LiquidGlassGroup(
    backdrop = backdrop,
    style = LiquidGlassStyle.Clear,
    mergeRadius = 22.dp,
    shapes = listOf(
        GlassGroupShape(centerX = 86f * density, centerY = 34f * density, halfWidth = 42f * density, halfHeight = 22f * density, cornerRadius = 22f * density),
        GlassGroupShape(centerX = 146f * density, centerY = 34f * density, halfWidth = 42f * density, halfHeight = 26f * density, cornerRadius = 26f * density),
    ),
    modifier = Modifier.fillMaxWidth().height(68.dp),
)
```

## Quick Start (Android Views / XML)

```xml
<io.liquidglass.views.LiquidGlassBackdropLayout
    android:id="@+id/backdrop"
    android:layout_width="match_parent"
    android:layout_height="match_parent">
    <!-- Background content -->
</io.liquidglass.views.LiquidGlassBackdropLayout>

<io.liquidglass.views.LiquidGlassFrameLayout
    android:id="@+id/glassCard"
    android:layout_width="280dp"
    android:layout_height="140dp"
    app:lgPreset="clear"
    app:lgCornerRadius="28dp"
    app:lgRefractionAmount="24dp">
    <!-- Child Views -->
</io.liquidglass.views.LiquidGlassFrameLayout>
```

```kotlin
glassCard.bindBackdrop(backdrop)
```

## Build, Test & Publish

Requires Android Studio / Android SDK (`compileSdk = 35`, JDK 17):

```bash
./gradlew :liquid-glass-core:testDebugUnitTest
./gradlew :liquid-glass-core:assembleRelease :liquid-glass-compose:assembleRelease :liquid-glass-views:assembleRelease
./gradlew :liquid-glass-core:publishToMavenLocal :liquid-glass-compose:publishToMavenLocal :liquid-glass-views:publishToMavenLocal
./gradlew :sample-app:connectedAndroidTest
./gradlew :benchmark:connectedCheck
```

## Accessibility

Override defaults anywhere in Compose via `LocalLiquidGlassAccessibility`:

```kotlin
CompositionLocalProvider(
    LocalLiquidGlassAccessibility provides LiquidGlassAccessibilityState(
        reduceTransparency = true,
        reduceMotion = true,
    )
) {
    MyApp()
}
```

System `ANIMATOR_DURATION_SCALE == 0` is automatically detected and disables elastic press scaling.
