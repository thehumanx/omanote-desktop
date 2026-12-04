package com.iambishistha.omanote.ui.scene

/**
 * The aurora as moving curtains of light, the way a real one hangs: a wavy hem with a sharp lower
 * edge that fades upward, soft rays of uneven width drifting along it, brightness rippling through,
 * green at the hem to teal and a violet top. Our own shader, after the ideas in Anu's playground
 * aurora (his code is part of a paid product, so none of it is copied). Every edge is soft: hard
 * rays read as stripes, not light.
 */
internal const val AURORA_SRC = """
uniform float2 size;
uniform float top;
uniform float base;
uniform float t;
uniform float strength;

float hash(float n) { return fract(sin(n) * 43758.5453); }
float noise(float x) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash(i), hash(i + 1.0), f);
}
float fbm(float x) { return 0.5 * noise(x) + 0.3 * noise(x * 2.03 + 7.1) + 0.2 * noise(x * 4.01 + 3.7); }

half4 main(float2 p) {
    float x = p.x / size.x;
    // The hem: a slow swell, a finer ripple, and some unevenness, all drifting.
    float hem = base + size.y * (0.016 * sin(x * 4.5 + t * 0.30) + 0.008 * sin(x * 11.0 - t * 0.55) + 0.014 * (fbm(x * 3.0 + t * 0.07) - 0.5));
    float d = hem - p.y;
    float reach = max(hem - top, 1.0);
    float u = clamp(d / reach, 0.0, 1.0);
    // Sharp below, a long fade above.
    float edge = smoothstep(-size.y * 0.010, size.y * 0.006, d);
    float body = edge * exp(-u * 3.0) * (1.0 - smoothstep(0.85, 1.0, u));
    // Rays: soft, uneven, sliding slowly sideways and bending with the hem.
    float r = fbm(x * 26.0 + t * 0.22 + sin(x * 5.0 + t * 0.18) * 1.4);
    float rays = 0.35 + 0.9 * smoothstep(0.3, 0.9, r);
    // Brightness travelling along the curtain.
    float pulse = 0.55 + 0.45 * fbm(x * 1.6 - t * 0.12);
    float a = clamp(body * rays * pulse * strength, 0.0, 1.0);
    half3 green = half3(0.33, 0.92, 0.66);
    half3 teal = half3(0.17, 0.72, 0.69);
    half3 violet = half3(0.56, 0.44, 0.86);
    half3 col = mix(green, teal, smoothstep(0.08, 0.4, u));
    col = mix(col, violet, smoothstep(0.4, 0.95, u));
    return half4(col * a, a);
}
"""

/**
 * True when the frame times over the first stretch ([frameMs], ms each) show the phone can't keep
 * the curtains smooth: more than a third of them slower than 30fps. Judged once 60 frames are in.
 */
internal fun curtainsTooSlow(frameMs: List<Float>): Boolean =
    frameMs.size >= 60 && frameMs.count { it > 34f } > frameMs.size / 3
