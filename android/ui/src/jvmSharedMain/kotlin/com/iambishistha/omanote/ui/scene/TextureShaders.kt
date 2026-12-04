package com.iambishistha.omanote.ui.scene

import androidx.compose.ui.unit.dp

// The backdrop textures' shaders (AGSL on the phone; Skia's SkSL on desktop reads them as they are).

/** Halftone's grid: a fine-print dot every 3dp. */
internal val HALFTONE_CELL = 3.dp

/** Paper's relief: one unit of its noise is this wide, so the fibre and tooth stay fine. */
internal val PAPER_UNIT = 1.2.dp

internal fun textureSource(texture: String) = when (texture) {
    "paper" -> PAPER
    "halftone" -> HALFTONE
    else -> GRAIN
}

/** Dave Hoskins' hash12: a well-spread 0..1 value per point. Shared by every texture. */
internal const val HASH = """
float hash(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
"""

/**
 * Grain: each device pixel samples the backdrop a few dp away (a soft bell, mostly up and down),
 * then lightens or darkens its own colour by up to `amount`. A pale sky's specks are a deeper or
 * paler version of that sky, never grey; near-black gets a faint lift so its specks show too.
 */
internal const val GRAIN = """
uniform shader content;
uniform float scatter;
uniform float amount;
uniform float2 size;
uniform float dark;
""" + HASH + """
half4 main(float2 xy) {
    float2 cell = floor(xy);
    float dy = hash(cell) + hash(cell + float2(37.0, 17.0)) - 1.0;
    float dx = hash(cell + float2(11.0, 71.0)) + hash(cell + float2(53.0, 29.0)) - 1.0;
    float n = hash(cell + float2(91.0, 7.0)) + hash(cell + float2(23.0, 61.0)) - 1.0;
    float2 at = clamp(xy + float2(dx * 0.5, dy) * scatter, float2(0.5), size - float2(0.5));
    half4 c = content.eval(at);
    half lift = half(dark > 0.5 ? 0.12 : 0.08);
    half3 rgb = c.rgb + half(n * amount) * (c.rgb + half3(lift * c.a));
    return half4(clamp(rgb, half3(0.0), half3(c.a)), c.a);
}
"""

/**
 * Paper: a fine relief (a few octaves of random tooth, with faint long fibres crossing two ways
 * underneath, kept low so it reads as paper, not woven linen), lit from
 * the top left. Where the relief faces away from the light the colour darkens toward a warm shadow
 * of itself; where it faces the light it lifts a little.
 */
internal const val PAPER = """
uniform shader content;
uniform float amount;
uniform float unit;
uniform float2 size;
uniform float dark;
""" + HASH + """
float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float relief(float2 p) {
    float tooth = 0.0;
    float amp = 0.5;
    float2 q = p;
    for (int i = 0; i < 4; i++) {
        tooth += amp * vnoise(q);
        q = q * 2.03 + float2(17.0, 9.0);
        amp *= 0.5;
    }
    float2 a = float2(p.x * 0.12 + p.y * 0.05, p.y * 1.4 - p.x * 0.3);
    float2 b = float2(p.y * 0.12 - p.x * 0.05, p.x * 1.4 + p.y * 0.3);
    float fibre = vnoise(a) * vnoise(b + 31.0);
    return tooth * 0.85 + fibre * 0.2;
}

half4 main(float2 xy) {
    half4 c = content.eval(clamp(xy, float2(0.5), size - float2(0.5)));
    float2 p = xy / unit;
    float s = clamp((relief(p) - relief(p - float2(0.7, 0.7))) * 2.2, -1.0, 1.0);
    float away = max(s, 0.0) * amount;
    float lit = max(-s, 0.0) * amount;
    half3 rgb = c.rgb * (half3(1.0) - half(away) * half3(0.85, 0.95, 1.1));
    half3 lift = dark > 0.5 ? (c.rgb + half3(0.08 * c.a)) : (half3(c.a) - c.rgb);
    rgb += half(lit * 0.6) * lift;
    return half4(clamp(rgb, half3(0.0), half3(c.a)), c.a);
}
"""

/**
 * Halftone, fine print: a hex grid of dots `cell` apart, each sized by how dark the backdrop is
 * under its centre (how light, in dark), anti-aliased. Dots are a slightly darker shade of the
 * colour beneath (lighter in dark), so at arm's length it reads as a printed tint.
 */
internal const val HALFTONE = """
uniform shader content;
uniform float amount;
uniform float cell;
uniform float2 size;
uniform float dark;

half4 main(float2 xy) {
    half4 c = content.eval(xy);
    float rowH = cell * 0.8660254;
    float row = floor(xy.y / rowH);
    float best = 1e9;
    float2 centre = xy;
    for (int k = -1; k <= 1; k++) {
        float r = row + float(k);
        float off = mod(r, 2.0) * 0.5 * cell;
        float2 base = float2((floor((xy.x - off) / cell) + 0.5) * cell + off, (r + 0.5) * rowH);
        for (int m = -1; m <= 1; m++) {
            float2 cc = base + float2(float(m) * cell, 0.0);
            float d = distance(xy, cc);
            if (d < best) { best = d; centre = cc; }
        }
    }
    half4 under = content.eval(clamp(centre, float2(0.5), size - float2(0.5)));
    float lum = dot(float3(under.rgb), float3(0.2126, 0.7152, 0.0722));
    float tone = dark > 0.5 ? lum : 1.0 - lum;
    float radius = cell * (0.20 + 0.22 * tone);
    float cover = 1.0 - smoothstep(radius - 0.75, radius + 0.75, best);
    half3 ink = dark > 0.5 ? c.rgb + half(amount * 0.8) * (half3(c.a) - c.rgb) : c.rgb * half(1.0 - amount);
    return half4(mix(c.rgb, ink, half(cover)), c.a);
}
"""
