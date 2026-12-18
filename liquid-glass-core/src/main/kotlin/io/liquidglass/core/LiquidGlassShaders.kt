package io.liquidglass.core

/**
 * Embedded AGSL shader source strings synced byte-for-byte with
 * `src/main/assets/shaders/liquid_glass.agsl` and `liquid_glass_group.agsl`.
 *
 * Verified by the `verifyAgslShaderSync` Gradle task so asset files and Kotlin
 * sources can never diverge.
 */
object LiquidGlassShaders {

    const val SINGLE_SURFACE_AGSL: String = """
// Apple iOS 26 Liquid Glass — Single-Surface Optical Refraction Shader (AGSL, Android 13+ / API 33+)
// Single canonical coordinate system: PADDED LOCAL SURFACE SPACE
//   - The backdrop GraphicsLayer/RenderNode is recorded ONCE with margin uPadding around the surface:
//       translate(-offsetX + uPadding, -offsetY + uPadding)
//   - Therefore the pixel directly behind local glass coordinate (x, y) is located at (x + uPadding, y + uPadding)
//     in `backdrop.eval(...)`. No double backdrop offset is ever applied.
//
// Supports BOTH:
//   - Fast analytical rounded-rectangle SDF (uUseSdfTexture == 0.0)
//   - Arbitrary Compose Shape / Path SDF + boundary-normal texture (uUseSdfTexture == 1.0)

uniform shader backdrop;
uniform shader sdfTexture;         // Optional EDT distance+normal texture when uUseSdfTexture > 0.5

uniform float2 uSize;              // Logical glass surface dimensions (px)
uniform float uPadding;            // Extra backdrop recording margin around glass bounds (px)
uniform float4 uCornerRadii;       // (topLeft, topRight, bottomRight, bottomLeft) px
uniform float uUseSdfTexture;      // 0.0 = analytical rounded rect, 1.0 = arbitrary path SDF texture
uniform float uSdfRange;           // Distance encoding range of sdfTexture (px)
uniform float uBevelWidth;         // Edge refraction band thickness (px)
uniform float uRefractionAmount;   // Max displacement magnitude along boundary normal (px)
uniform float uChromaticAberration;// RGB wavelength dispersion [0.0 .. 1.0]
uniform float uRimProfile;         // 0 = TORIC, 1 = SMOOTH, 2 = DROPLET
uniform float uSpecularIntensity;  // Specular rim & lobe brightness [0.0 .. 2.0]
uniform float uGlassThickness;     // Optical thickness multiplier [0.2 .. 2.5]
uniform float2 uLightDir;          // Normalized 2D key light direction
uniform float4 uTintColor;         // Straight RGBA tint color (alpha = blend strength)
uniform float uVibrancy;           // Saturation multiplier (1.0 = neutral, 1.38-1.48 = iOS 26)
uniform float uBrightness;         // Brightness offset [-0.5 .. 0.5]
uniform float uContrast;           // Contrast multiplier [0.5 .. 1.5]
uniform float uDarkMode;           // 0.0 = Light, 1.0 = Dark
uniform float2 uTouchPos;          // Local glass pointer position (px)
uniform float uTouchIntensity;     // [0.0 .. 1.0] active pointer highlight weight
uniform float uOpacity;            // Final surface opacity [0.0 .. 1.0]

const float EPS = 0.001;

float selectRadius(float2 p, float4 r) {
    float2 rx = (p.x > 0.0) ? r.yz : r.xw;
    return (p.y > 0.0) ? rx.y : rx.x;
}

float sdRoundedBox(float2 p, float2 halfSize, float4 radii) {
    float r = min(selectRadius(p, radii), min(halfSize.x, halfSize.y));
    float2 q = abs(p) - halfSize + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float2 safeNormalize(float2 v) {
    float len = length(v);
    return (len > EPS) ? (v / len) : float2(0.0, -1.0);
}

float2 sdfNormalAnalytical(float2 p, float2 halfSize, float4 radii) {
    float e = 1.0;
    float dx = sdRoundedBox(p + float2(e, 0.0), halfSize, radii)
             - sdRoundedBox(p - float2(e, 0.0), halfSize, radii);
    float dy = sdRoundedBox(p + float2(0.0, e), halfSize, radii)
             - sdRoundedBox(p - float2(0.0, e), halfSize, radii);
    return safeNormalize(float2(dx, dy));
}

float bevelCurve(float u, float profile) {
    u = clamp(u, 0.0, 1.0);
    if (profile < 0.5) {
        // TORIC meniscus arc (zero core slope, crisp steep perimeter refraction)
        return 1.0 - sqrt(max(0.0, 1.0 - u * u));
    } else if (profile < 1.5) {
        // SMOOTH quadratic fillet (progressive bending for large dialogs & sheets)
        return 0.25 * u + 0.75 * u * u;
    } else {
        // DROPLET bipolar dome (continuous curvature for circular FABs, thumbs, toggles)
        return pow(u, 1.6);
    }
}

half3 applyVibrancy(half3 rgb, float sat, float bright, float contrast) {
    float luma = dot(float3(rgb), float3(0.2126, 0.7152, 0.0722));
    float3 satColor = mix(float3(luma), float3(rgb), sat);
    float3 conColor = (satColor - 0.5) * contrast + 0.5 + bright;
    return half3(clamp(conColor, 0.0, 1.0));
}

half4 main(float2 fragCoord) {
    // fragCoord is in padded local space [0 .. uSize + 2*uPadding]
    float2 localCoord = fragCoord - float2(uPadding);
    float2 halfSize = uSize * 0.5;
    float2 p = localCoord - halfSize;

    float dist;
    float2 normal;
    if (uUseSdfTexture > 0.5) {
        // Arbitrary Shape/Path SDF texture:
        //   R = signed distance encoded as 0.5 + dist / (2.0 * uSdfRange)
        //   G = outward normal.x encoded as 0.5 + nx * 0.5
        //   B = outward normal.y encoded as 0.5 + ny * 0.5
        float2 texCoord = clamp(localCoord, float2(0.5), uSize - float2(0.5));
        float4 enc = float4(sdfTexture.eval(texCoord));
        dist = (enc.r - 0.5) * (2.0 * uSdfRange);
        normal = safeNormalize(float2(enc.g * 2.0 - 1.0, enc.b * 2.0 - 1.0));
    } else {
        dist = sdRoundedBox(p, halfSize, uCornerRadii);
        normal = sdfNormalAnalytical(p, halfSize, uCornerRadii);
    }

    float mask = clamp(0.5 - dist, 0.0, 1.0);
    if (mask <= 0.001) {
        return half4(0.0);
    }

    float innerDist = max(0.0, -dist);
    float safeBevel = max(1.0, uBevelWidth);
    float u = 1.0 - clamp(innerDist / safeBevel, 0.0, 1.0);
    float curve = bevelCurve(u, uRimProfile);

    float maxDisp = uRefractionAmount * uGlassThickness;
    float2 refractOffset = -normal * (curve * maxDisp);

    // Canonical single-coordinate backdrop lookup clamped within padded recording bounds
    float2 maxCoord = uSize + float2(uPadding * 2.0) - float2(0.5);
    float2 baseSample = fragCoord;

    half3 refractedColor;
    if (uChromaticAberration > 0.005 && u > 0.02) {
        // Physically subtle RGB wavelength dispersion near curved rim only
        float disp = uChromaticAberration * 0.22 * curve;
        float2 cR = clamp(baseSample + refractOffset * (1.0 + disp), float2(0.5), maxCoord);
        float2 cG = clamp(baseSample + refractOffset, float2(0.5), maxCoord);
        float2 cB = clamp(baseSample + refractOffset * (1.0 - disp), float2(0.5), maxCoord);
        // Un-premultiply safely when sampling backdrop edges
        half4 sR = backdrop.eval(cR);
        half4 sG = backdrop.eval(cG);
        half4 sB = backdrop.eval(cB);
        refractedColor = half3(sR.r, sG.g, sB.b);
    } else {
        float2 c = clamp(baseSample + refractOffset, float2(0.5), maxCoord);
        refractedColor = backdrop.eval(c).rgb;
    }

    half3 graded = applyVibrancy(refractedColor, uVibrancy, uBrightness, uContrast);
    half tintAlpha = half(uTintColor.a * mix(0.88, 1.0, u));
    half3 tinted = mix(graded, half3(uTintColor.rgb), tintAlpha);

    // Dual-lobe Fresnel specular rim highlight (refined hairline matching iOS 26 references)
    float2 lightDir = safeNormalize(uLightDir);
    float ndl = dot(normal, lightDir);
    float oppNdl = dot(normal, -lightDir);
    float fresnel = pow(u, 3.0);

    float rimHairline = smoothstep(2.0, 0.25, innerDist);
    float innerGlow = smoothstep(safeBevel * 0.42, 0.0, innerDist);

    float keySpec = pow(max(0.0, ndl), 2.4);
    float reboundSpec = pow(max(0.0, oppNdl), 3.2) * 0.50;
    float omniRim = mix(0.22, 0.12, uDarkMode);
    float specFactor = (keySpec + reboundSpec + omniRim) * uSpecularIntensity;

    float sharpHighlight = rimHairline * specFactor * mix(0.72, 0.58, uDarkMode);
    float softSheen = innerGlow * fresnel * (keySpec * 0.26 + reboundSpec * 0.16) * uSpecularIntensity;
    float bevelShadow = rimHairline * pow(max(0.0, -ndl), 2.2) * (uDarkMode > 0.5 ? 0.10 : 0.05);

    float touchHighlight = 0.0;
    if (uTouchIntensity > 0.001) {
        float touchDist = length(localCoord - uTouchPos);
        float touchRadius = max(uSize.x, uSize.y) * 0.52;
        float glow = exp(-(touchDist * touchDist) / max(1.0, touchRadius * touchRadius * 0.32));
        touchHighlight = glow * uTouchIntensity * (0.24 + rimHairline * 0.28);
    }

    half3 lit = tinted
        + half3(sharpHighlight + softSheen + touchHighlight)
        - half3(bevelShadow);
    lit = clamp(lit, 0.0, 1.0);

    float finalAlpha = mask * uOpacity;
    return half4(lit * half(finalAlpha), half(finalAlpha));
}
"""

    const val GROUP_MERGE_AGSL: String = """
// Apple iOS 26 Liquid Glass — Organic Merged Group Shader (AGSL, Android 13+ / API 33+)
// Single canonical coordinate system: PADDED LOCAL GROUP SPACE
//   - Group backdrop is recorded with margin uPadding around the group bounds.
//   - Supports fast analytical smooth-minimum (smin) for up to 8 primitives OR
//     arbitrary merged shape count via pre-rasterized EDT sdfTexture (uUseSdfTexture == 1.0).

uniform shader backdrop;
uniform shader sdfTexture;

uniform float2 uGroupSize;
uniform float uPadding;
uniform float uUseSdfTexture;
uniform float uSdfRange;
uniform int uShapeCount;
uniform float uMergeRadius;
uniform float uBevelWidth;
uniform float uRefractionAmount;
uniform float uChromaticAberration;
uniform float uSpecularIntensity;
uniform float2 uLightDir;
uniform float4 uTintColor;
uniform float uVibrancy;
uniform float uDarkMode;

uniform float4 uShapes0;
uniform float4 uShapes1;
uniform float4 uShapes2;
uniform float4 uShapes3;
uniform float4 uShapes4;
uniform float4 uShapes5;
uniform float4 uShapes6;
uniform float4 uShapes7;

uniform float4 uRadiiA;
uniform float4 uRadiiB;

float2 safeNormalize(float2 v) {
    float len = length(v);
    return (len > 0.001) ? (v / len) : float2(0.0, -1.0);
}

float sdBoxRounded(float2 p, float2 halfSize, float r) {
    float cr = min(r, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - halfSize + float2(cr);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - cr;
}

float smin(float a, float b, float k) {
    if (k <= 0.001) return min(a, b);
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}

float evalGroupSdf(float2 p) {
    float d = 1e6;
    if (uShapeCount > 0) d = sdBoxRounded(p - uShapes0.xy, uShapes0.zw, uRadiiA.x);
    if (uShapeCount > 1) d = smin(d, sdBoxRounded(p - uShapes1.xy, uShapes1.zw, uRadiiA.y), uMergeRadius);
    if (uShapeCount > 2) d = smin(d, sdBoxRounded(p - uShapes2.xy, uShapes2.zw, uRadiiA.z), uMergeRadius);
    if (uShapeCount > 3) d = smin(d, sdBoxRounded(p - uShapes3.xy, uShapes3.zw, uRadiiA.w), uMergeRadius);
    if (uShapeCount > 4) d = smin(d, sdBoxRounded(p - uShapes4.xy, uShapes4.zw, uRadiiB.x), uMergeRadius);
    if (uShapeCount > 5) d = smin(d, sdBoxRounded(p - uShapes5.xy, uShapes5.zw, uRadiiB.y), uMergeRadius);
    if (uShapeCount > 6) d = smin(d, sdBoxRounded(p - uShapes6.xy, uShapes6.zw, uRadiiB.z), uMergeRadius);
    if (uShapeCount > 7) d = smin(d, sdBoxRounded(p - uShapes7.xy, uShapes7.zw, uRadiiB.w), uMergeRadius);
    return d;
}

float2 evalGroupNormal(float2 p) {
    float e = 1.0;
    float dx = evalGroupSdf(p + float2(e, 0.0)) - evalGroupSdf(p - float2(e, 0.0));
    float dy = evalGroupSdf(p + float2(0.0, e)) - evalGroupSdf(p - float2(0.0, e));
    return safeNormalize(float2(dx, dy));
}

half4 main(float2 fragCoord) {
    float2 localCoord = fragCoord - float2(uPadding);
    float d;
    float2 normal;

    if (uUseSdfTexture > 0.5) {
        float2 texCoord = clamp(localCoord, float2(0.5), uGroupSize - float2(0.5));
        float4 enc = float4(sdfTexture.eval(texCoord));
        d = (enc.r - 0.5) * (2.0 * uSdfRange);
        normal = safeNormalize(float2(enc.g * 2.0 - 1.0, enc.b * 2.0 - 1.0));
    } else {
        d = evalGroupSdf(localCoord);
        normal = evalGroupNormal(localCoord);
    }

    float mask = clamp(0.5 - d, 0.0, 1.0);
    if (mask <= 0.001) {
        return half4(0.0);
    }

    float innerDist = max(0.0, -d);
    float u = 1.0 - clamp(innerDist / max(1.0, uBevelWidth), 0.0, 1.0);
    float curve = 1.0 - sqrt(max(0.0, 1.0 - u * u));

    float2 offset = -normal * (curve * uRefractionAmount);
    float2 maxCoord = uGroupSize + float2(uPadding * 2.0) - float2(0.5);

    half3 col;
    if (uChromaticAberration > 0.005 && u > 0.02) {
        float disp = uChromaticAberration * 0.22 * curve;
        col = half3(
            backdrop.eval(clamp(fragCoord + offset * (1.0 + disp), float2(0.5), maxCoord)).r,
            backdrop.eval(clamp(fragCoord + offset, float2(0.5), maxCoord)).g,
            backdrop.eval(clamp(fragCoord + offset * (1.0 - disp), float2(0.5), maxCoord)).b
        );
    } else {
        col = backdrop.eval(clamp(fragCoord + offset, float2(0.5), maxCoord)).rgb;
    }

    float luma = dot(float3(col), float3(0.2126, 0.7152, 0.0722));
    col = half3(clamp(mix(float3(luma), float3(col), uVibrancy), 0.0, 1.0));
    col = mix(col, half3(uTintColor.rgb), half(uTintColor.a));

    float2 lightDir = safeNormalize(uLightDir);
    float key = pow(max(0.0, dot(normal, lightDir)), 2.4);
    float opp = pow(max(0.0, dot(normal, -lightDir)), 3.2) * 0.50;
    float rim = smoothstep(2.0, 0.25, innerDist);
    float sheen = smoothstep(uBevelWidth * 0.42, 0.0, innerDist) * pow(u, 2.8);
    float spec = (rim * (key + opp + mix(0.22, 0.12, uDarkMode)) * 0.75 + sheen * key * 0.24) * uSpecularIntensity;

    half3 outCol = clamp(col + half3(spec), 0.0, 1.0);
    return half4(outCol * half(mask), half(mask));
}
"""
}
