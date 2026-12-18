package io.liquidglass.core

/**
 * Complete OpenGL ES 3.0 & OpenGL ES 2.0 GLSL optical shaders mirroring
 * `liquid_glass.agsl` and `liquid_glass_group.agsl` feature-for-feature.
 *
 * Coordinate system convention (matches Android [Bitmap] uploaded via `GLUtils.texImage2D`):
 *   - Texture UV `(0, 0)` is the **top-left** pixel of the backdrop bitmap.
 *   - Fullscreen quad `aPos` has `vUv.y = 1` at the **top** of the viewport and `vUv.y = 0` at the **bottom**.
 *   - Therefore top-down local surface pixel is `localPx = vec2(vUv.x * uSize.x, (1.0 - vUv.y) * uSize.y)`.
 *   - Backdrop lookup UV is `(uSurfaceOffset + localPx + refractOffset) / uBackdropSize`.
 *   - Outward boundary normals and `uLightDir` use the exact same top-down Y-axis convention as AGSL.
 */
object LiquidGlassGlslBackend {

    // -------------------------------------------------------------------------
    // OpenGL ES 3.0 Shaders
    // -------------------------------------------------------------------------

    const val VERTEX_SHADER_ES30: String = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val BLUR_FRAGMENT_SHADER_ES30: String = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSource;
uniform vec2 uDirection;   // (1/w, 0) for horizontal, (0, 1/h) for vertical
uniform float uBlurRadius; // blur radius in pixels

void main() {
    if (uBlurRadius <= 0.5) {
        fragColor = texture(uSource, vUv);
        return;
    }
    vec2 stepUv = uDirection * (uBlurRadius * 0.35);
    vec4 acc = texture(uSource, vUv) * 0.227027;
    acc += texture(uSource, clamp(vUv + stepUv * 1.384615, vec2(0.001), vec2(0.999))) * 0.316216;
    acc += texture(uSource, clamp(vUv - stepUv * 1.384615, vec2(0.001), vec2(0.999))) * 0.316216;
    acc += texture(uSource, clamp(vUv + stepUv * 3.230769, vec2(0.001), vec2(0.999))) * 0.070270;
    acc += texture(uSource, clamp(vUv - stepUv * 3.230769, vec2(0.001), vec2(0.999))) * 0.070270;
    fragColor = acc;
}
"""

    const val FRAGMENT_SHADER_ES30: String = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uBackdrop;
uniform sampler2D uSdfTexture;
uniform vec2 uBackdropSize;
uniform vec2 uSurfaceOffset;
uniform vec2 uSize;
uniform vec4 uCornerRadii;
uniform float uUseSdfTexture;
uniform float uSdfRange;
uniform float uBevelWidth;
uniform float uRefractionAmount;
uniform float uChromaticAberration;
uniform float uRimProfile;
uniform float uSpecularIntensity;
uniform float uGlassThickness;
uniform vec2 uLightDir;
uniform vec4 uTintColor;
uniform float uVibrancy;
uniform float uBrightness;
uniform float uContrast;
uniform float uDarkMode;
uniform vec2 uTouchPos;
uniform float uTouchIntensity;
uniform float uOpacity;

const float EPS = 0.001;

float selectRadius(vec2 p, vec4 r) {
    vec2 rx = (p.x > 0.0) ? r.yz : r.xw;
    return (p.y > 0.0) ? rx.y : rx.x;
}

float sdRoundedBox(vec2 p, vec2 halfSize, vec4 radii) {
    float r = min(selectRadius(p, radii), min(halfSize.x, halfSize.y));
    vec2 q = abs(p) - halfSize + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

vec2 safeNormalize(vec2 v) {
    float len = length(v);
    return (len > EPS) ? (v / len) : vec2(0.0, -1.0);
}

vec2 sdfNormalAnalytical(vec2 p, vec2 halfSize, vec4 radii) {
    float e = 1.0;
    float dx = sdRoundedBox(p + vec2(e, 0.0), halfSize, radii)
             - sdRoundedBox(p - vec2(e, 0.0), halfSize, radii);
    float dy = sdRoundedBox(p + vec2(0.0, e), halfSize, radii)
             - sdRoundedBox(p - vec2(0.0, e), halfSize, radii);
    return safeNormalize(vec2(dx, dy));
}

float bevelCurve(float u, float profile) {
    u = clamp(u, 0.0, 1.0);
    if (profile < 0.5) {
        return 1.0 - sqrt(max(0.0, 1.0 - u * u));
    } else if (profile < 1.5) {
        return 0.25 * u + 0.75 * u * u;
    } else {
        return pow(u, 1.6);
    }
}

vec3 applyVibrancy(vec3 rgb, float sat, float bright, float contrast) {
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 satColor = mix(vec3(luma), rgb, sat);
    vec3 conColor = (satColor - 0.5) * contrast + 0.5 + bright;
    return clamp(conColor, 0.0, 1.0);
}

void main() {
    vec2 localCoord = vec2(vUv.x * uSize.x, (1.0 - vUv.y) * uSize.y);
    vec2 halfSize = uSize * 0.5;
    vec2 p = localCoord - halfSize;

    float dist;
    vec2 normal;
    if (uUseSdfTexture > 0.5) {
        vec2 sdfUv = clamp(localCoord / max(uSize, vec2(1.0)), vec2(0.001), vec2(0.999));
        vec4 enc = texture(uSdfTexture, sdfUv);
        dist = (enc.r - 0.5) * (2.0 * uSdfRange);
        normal = safeNormalize(vec2(enc.g * 2.0 - 1.0, enc.b * 2.0 - 1.0));
    } else {
        dist = sdRoundedBox(p, halfSize, uCornerRadii);
        normal = sdfNormalAnalytical(p, halfSize, uCornerRadii);
    }

    float mask = clamp(0.5 - dist, 0.0, 1.0);
    if (mask <= 0.001) {
        fragColor = vec4(0.0);
        return;
    }

    float innerDist = max(0.0, -dist);
    float safeBevel = max(1.0, uBevelWidth);
    float u = 1.0 - clamp(innerDist / safeBevel, 0.0, 1.0);
    float curve = bevelCurve(u, uRimProfile);

    float maxDisp = uRefractionAmount * uGlassThickness;
    vec2 refractOffset = -normal * (curve * maxDisp);
    vec2 safeBackdrop = max(uBackdropSize, vec2(1.0));
    vec2 basePx = uSurfaceOffset + localCoord;

    vec3 refractedColor;
    if (uChromaticAberration > 0.005 && u > 0.02) {
        float disp = uChromaticAberration * 0.22 * curve;
        vec2 uvR = clamp((basePx + refractOffset * (1.0 + disp)) / safeBackdrop, vec2(0.001), vec2(0.999));
        vec2 uvG = clamp((basePx + refractOffset) / safeBackdrop, vec2(0.001), vec2(0.999));
        vec2 uvB = clamp((basePx + refractOffset * (1.0 - disp)) / safeBackdrop, vec2(0.001), vec2(0.999));
        refractedColor = vec3(
            texture(uBackdrop, uvR).r,
            texture(uBackdrop, uvG).g,
            texture(uBackdrop, uvB).b
        );
    } else {
        vec2 uvC = clamp((basePx + refractOffset) / safeBackdrop, vec2(0.001), vec2(0.999));
        refractedColor = texture(uBackdrop, uvC).rgb;
    }

    vec3 graded = applyVibrancy(refractedColor, uVibrancy, uBrightness, uContrast);
    float tintAlpha = uTintColor.a * mix(0.88, 1.0, u);
    vec3 tinted = mix(graded, uTintColor.rgb, tintAlpha);

    vec2 lightDir = safeNormalize(uLightDir);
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

    vec3 lit = clamp(tinted + vec3(sharpHighlight + softSheen + touchHighlight) - vec3(bevelShadow), 0.0, 1.0);
    float finalAlpha = mask * uOpacity;
    fragColor = vec4(lit * finalAlpha, finalAlpha);
}
"""

    const val GROUP_FRAGMENT_SHADER_ES30: String = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uBackdrop;
uniform sampler2D uSdfTexture;
uniform vec2 uBackdropSize;
uniform vec2 uSurfaceOffset;
uniform vec2 uGroupSize;
uniform float uUseSdfTexture;
uniform float uSdfRange;
uniform int uShapeCount;
uniform float uMergeRadius;
uniform float uBevelWidth;
uniform float uRefractionAmount;
uniform float uChromaticAberration;
uniform float uSpecularIntensity;
uniform vec2 uLightDir;
uniform vec4 uTintColor;
uniform float uVibrancy;
uniform float uDarkMode;

uniform vec4 uShapes0;
uniform vec4 uShapes1;
uniform vec4 uShapes2;
uniform vec4 uShapes3;
uniform vec4 uShapes4;
uniform vec4 uShapes5;
uniform vec4 uShapes6;
uniform vec4 uShapes7;

uniform vec4 uRadiiA;
uniform vec4 uRadiiB;

vec2 safeNormalize(vec2 v) {
    float len = length(v);
    return (len > 0.001) ? (v / len) : vec2(0.0, -1.0);
}

float sdBoxRounded(vec2 p, vec2 halfSize, float r) {
    float cr = min(r, min(halfSize.x, halfSize.y));
    vec2 q = abs(p) - halfSize + vec2(cr);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - cr;
}

float smin(float a, float b, float k) {
    if (k <= 0.001) return min(a, b);
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}

float evalGroupSdf(vec2 p) {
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

vec2 evalGroupNormal(vec2 p) {
    float e = 1.0;
    float dx = evalGroupSdf(p + vec2(e, 0.0)) - evalGroupSdf(p - vec2(e, 0.0));
    float dy = evalGroupSdf(p + vec2(0.0, e)) - evalGroupSdf(p - vec2(0.0, e));
    return safeNormalize(vec2(dx, dy));
}

void main() {
    vec2 localCoord = vec2(vUv.x * uGroupSize.x, (1.0 - vUv.y) * uGroupSize.y);
    float d;
    vec2 normal;

    if (uUseSdfTexture > 0.5) {
        vec2 sdfUv = clamp(localCoord / max(uGroupSize, vec2(1.0)), vec2(0.001), vec2(0.999));
        vec4 enc = texture(uSdfTexture, sdfUv);
        d = (enc.r - 0.5) * (2.0 * uSdfRange);
        normal = safeNormalize(vec2(enc.g * 2.0 - 1.0, enc.b * 2.0 - 1.0));
    } else {
        d = evalGroupSdf(localCoord);
        normal = evalGroupNormal(localCoord);
    }

    float mask = clamp(0.5 - d, 0.0, 1.0);
    if (mask <= 0.001) {
        fragColor = vec4(0.0);
        return;
    }

    float innerDist = max(0.0, -d);
    float u = 1.0 - clamp(innerDist / max(1.0, uBevelWidth), 0.0, 1.0);
    float curve = 1.0 - sqrt(max(0.0, 1.0 - u * u));

    vec2 offset = -normal * (curve * uRefractionAmount);
    vec2 safeBackdrop = max(uBackdropSize, vec2(1.0));
    vec2 basePx = uSurfaceOffset + localCoord;

    vec3 col;
    if (uChromaticAberration > 0.005 && u > 0.02) {
        float disp = uChromaticAberration * 0.22 * curve;
        col = vec3(
            texture(uBackdrop, clamp((basePx + offset * (1.0 + disp)) / safeBackdrop, vec2(0.001), vec2(0.999))).r,
            texture(uBackdrop, clamp((basePx + offset) / safeBackdrop, vec2(0.001), vec2(0.999))).g,
            texture(uBackdrop, clamp((basePx + offset * (1.0 - disp)) / safeBackdrop, vec2(0.001), vec2(0.999))).b
        );
    } else {
        col = texture(uBackdrop, clamp((basePx + offset) / safeBackdrop, vec2(0.001), vec2(0.999))).rgb;
    }

    float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
    col = clamp(mix(vec3(luma), col, uVibrancy), 0.0, 1.0);
    col = mix(col, uTintColor.rgb, uTintColor.a);

    vec2 lightDir = safeNormalize(uLightDir);
    float key = pow(max(0.0, dot(normal, lightDir)), 2.4);
    float opp = pow(max(0.0, dot(normal, -lightDir)), 3.2) * 0.50;
    float rim = smoothstep(2.0, 0.25, innerDist);
    float sheen = smoothstep(uBevelWidth * 0.42, 0.0, innerDist) * pow(u, 2.8);
    float spec = (rim * (key + opp + mix(0.22, 0.12, uDarkMode)) * 0.75 + sheen * key * 0.24) * uSpecularIntensity;

    vec3 outCol = clamp(col + vec3(spec), 0.0, 1.0);
    fragColor = vec4(outCol * mask, mask);
}
"""

    // -------------------------------------------------------------------------
    // OpenGL ES 2.0 Fallback Shaders (identical optics, ES 2.0 syntax)
    // -------------------------------------------------------------------------

    const val VERTEX_SHADER_ES20: String = """
attribute vec2 aPos;
varying vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val BLUR_FRAGMENT_SHADER_ES20: String = """
precision mediump float;
varying vec2 vUv;

uniform sampler2D uSource;
uniform vec2 uDirection;
uniform float uBlurRadius;

void main() {
    if (uBlurRadius <= 0.5) {
        gl_FragColor = texture2D(uSource, vUv);
        return;
    }
    vec2 stepUv = uDirection * (uBlurRadius * 0.35);
    vec4 acc = texture2D(uSource, vUv) * 0.227027;
    acc += texture2D(uSource, clamp(vUv + stepUv * 1.384615, vec2(0.001), vec2(0.999))) * 0.316216;
    acc += texture2D(uSource, clamp(vUv - stepUv * 1.384615, vec2(0.001), vec2(0.999))) * 0.316216;
    acc += texture2D(uSource, clamp(vUv + stepUv * 3.230769, vec2(0.001), vec2(0.999))) * 0.070270;
    acc += texture2D(uSource, clamp(vUv - stepUv * 3.230769, vec2(0.001), vec2(0.999))) * 0.070270;
    gl_FragColor = acc;
}
"""

    val FRAGMENT_SHADER_ES20: String by lazy {
        FRAGMENT_SHADER_ES30
            .replace("#version 300 es\n", "")
            .replace("in vec2 vUv;", "varying vec2 vUv;")
            .replace("out vec4 fragColor;\n", "")
            .replace("texture(", "texture2D(")
            .replace("fragColor", "gl_FragColor")
    }

    val GROUP_FRAGMENT_SHADER_ES20: String by lazy {
        GROUP_FRAGMENT_SHADER_ES30
            .replace("#version 300 es\n", "")
            .replace("in vec2 vUv;", "varying vec2 vUv;")
            .replace("out vec4 fragColor;\n", "")
            .replace("texture(", "texture2D(")
            .replace("fragColor", "gl_FragColor")
    }
}
