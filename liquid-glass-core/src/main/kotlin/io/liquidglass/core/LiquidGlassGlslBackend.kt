package io.liquidglass.core

/**
 * **EXPERIMENTAL / UNINTEGRATED** OpenGL ES 3.0 GLSL shader reference.
 *
 * This object holds draft GLSL ES 3.0 shader strings only — it is **NOT** currently wired into
 * an active EGL/FBO rendering backend in `:liquid-glass-compose` or `:liquid-glass-views`.
 *
 * Actual integrated runtime backends:
 *   - **API 33+ (Android 13+)**: Full GPU-accelerated AGSL `RuntimeShader` + `RenderEffect` optics.
 *   - **API 31–32 (Android 12/12L)**: Hardware `RenderEffect.createBlurEffect` + procedural rim fallback (not full optical refraction).
 *   - **API 24–30 (Android 7.0–11)**: Translucent frosted `Canvas` surface + procedural rim fallback (not full optical refraction).
 */
@Deprecated(
    message = "Experimental unintegrated shader reference only. Not active in the runtime pipeline.",
    level = DeprecationLevel.WARNING,
)
object LiquidGlassGlslBackend {

    const val VERTEX_SHADER_ES30: String = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val FRAGMENT_SHADER_ES30: String = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uBackdrop;
uniform vec2 uSize;
uniform float uBevelWidth;
uniform float uRefractionAmount;
uniform float uChromaticAberration;
uniform float uSpecularIntensity;
uniform vec2 uLightDir;
uniform vec4 uTintColor;
uniform vec4 uCornerRadii;

float selectRadius(vec2 p, vec4 r) {
    vec2 rx = (p.x > 0.0) ? r.yz : r.xw;
    return (p.y > 0.0) ? rx.y : rx.x;
}

float sdRoundedBox(vec2 p, vec2 halfSize, vec4 radii) {
    float r = min(selectRadius(p, radii), min(halfSize.x, halfSize.y));
    vec2 q = abs(p) - halfSize + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

void main() {
    vec2 localPx = vUv * uSize;
    vec2 halfSize = uSize * 0.5;
    vec2 p = localPx - halfSize;

    float d = sdRoundedBox(p, halfSize, uCornerRadii);
    float mask = clamp(0.5 - d, 0.0, 1.0);
    if (mask <= 0.001) {
        fragColor = vec4(0.0);
        return;
    }

    float e = 1.0;
    vec2 g = vec2(
        sdRoundedBox(p + vec2(e, 0.0), halfSize, uCornerRadii) - sdRoundedBox(p - vec2(e, 0.0), halfSize, uCornerRadii),
        sdRoundedBox(p + vec2(0.0, e), halfSize, uCornerRadii) - sdRoundedBox(p - vec2(0.0, e), halfSize, uCornerRadii)
    );
    vec2 n = length(g) > 0.001 ? normalize(g) : vec2(0.0, -1.0);

    float innerDist = max(0.0, -d);
    float u = 1.0 - clamp(innerDist / max(1.0, uBevelWidth), 0.0, 1.0);
    float curve = 1.0 - sqrt(max(0.0, 1.0 - u * u));
    vec2 offUv = (-n * curve * uRefractionAmount) / uSize;

    float disp = uChromaticAberration * 0.22 * curve;
    vec3 refr = vec3(
        texture(uBackdrop, clamp(vUv + offUv * (1.0 + disp), 0.001, 0.999)).r,
        texture(uBackdrop, clamp(vUv + offUv, 0.001, 0.999)).g,
        texture(uBackdrop, clamp(vUv + offUv * (1.0 - disp), 0.001, 0.999)).b
    );

    vec3 col = mix(refr, uTintColor.rgb, uTintColor.a);
    vec2 ldir = normalize(uLightDir);
    float key = pow(max(0.0, dot(n, ldir)), 2.4);
    float opp = pow(max(0.0, dot(n, -ldir)), 3.2) * 0.50;
    float rim = smoothstep(2.0, 0.25, innerDist);
    col = clamp(col + vec3(rim * (key + opp + 0.20) * 0.72 * uSpecularIntensity), 0.0, 1.0);

    fragColor = vec4(col * mask, mask);
}
"""
}
