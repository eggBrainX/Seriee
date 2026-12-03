package com.seriee.app.ui.lens

/**
 * AGSL lens shader, ported from QWEA0/Liquid-Glass-Android (MIT)
 * `GlassLensRenderer.LENS_AGSL`, trimmed for Seriee:
 *  - dropped: secondary shape / liquid merge, touch bump, flatEdges, rimSoft, outward refraction
 *  - kept:    rounded-rect SDF (per-corner radii), bevel profile, SDF-gradient normals,
 *             refraction, per-channel dispersion, specular rim, adaptive tint, saturation
 *
 * Coordinate convention: `coord` is in the recorded layer (glass size + 2*margin on each side);
 * `p = coord - margin` is glass-local. API 33+ only.
 */
internal const val LIQUID_LENS_AGSL = """
uniform shader content;
uniform float  margin;
uniform float2 viewSize;
uniform float4 radii;        // corner radii px: TL, TR, BR, BL
uniform float  bevel;        // glass "thickness" px
uniform float  refractPx;    // max displacement px
uniform float  falloff;      // >0 inverse-power profile (0 = squared bevel)
uniform float2 sampleLo;     // safe sampling rect in layer coords
uniform float2 sampleHi;
uniform float  dispersion;
uniform float2 lightDir;
uniform float  specStrength;
uniform float  rimBandMax;
uniform float4 tintColor;    // used when adaptiveTint == 0 (Clear material)
uniform float  adaptiveTint;
uniform float4 glassTint;    // body colour, a = strength
uniform float  dimAmount;
uniform float  satFactor;

float sdRoundedBox4(float2 p, float2 b, float4 r) {
    float rx = (p.x > 0.0) ? ((p.y > 0.0) ? r.z : r.y) : ((p.y > 0.0) ? r.w : r.x);
    float2 q = abs(p) - b + rx;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rx;
}

float lensSDF(float2 p) {
    float2 hv = viewSize * 0.5;
    return sdRoundedBox4(p - hv, hv, radii);
}

half4 main(float2 coord) {
    float2 p = coord - float2(margin, margin);
    if (p.x < 0.0 || p.y < 0.0 || p.x > viewSize.x || p.y > viewSize.y) {
        return half4(0.0);
    }
    float d = lensSDF(p);
    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);
    if (cov <= 0.004) {
        return half4(0.0);
    }

    // screen-space outward normal from the SDF gradient
    float2 n = float2(
        lensSDF(p + float2(1.0, 0.0)) - lensSDF(p - float2(1.0, 0.0)),
        lensSDF(p + float2(0.0, 1.0)) - lensSDF(p - float2(0.0, 1.0))
    );
    float nLen = length(n);
    n = (nLen > 0.0001) ? n / nLen : float2(0.0, -1.0);

    // thickness profile: t = 1 flat interior, t = 0 at the rim
    float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);
    float slope;
    if (falloff > 0.001) {
        float gB = pow(5.0, -falloff);
        slope = (pow(1.0 + 4.0 * t, -falloff) - gB) / (1.0 - gB);
    } else {
        float e = 1.0 - t;
        slope = e * e;
    }

    // refraction: sample inward (-n), like iOS: the rim shows a compressed mirror of the inside
    float2 offset = n * (-slope * refractPx);

    // dispersion: blue bends most, red least
    float2 cR = clamp(coord + offset * (1.0 - dispersion * slope), sampleLo, sampleHi);
    float2 cG = clamp(coord + offset,                               sampleLo, sampleHi);
    float2 cB = clamp(coord + offset * (1.0 + dispersion * slope), sampleLo, sampleHi);
    float3 col = float3(content.eval(cR).r, content.eval(cG).g, content.eval(cB).b);

    // vibrancy-style saturation
    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
    if (satFactor <= 1.0) {
        col = mix(float3(lum), col, satFactor);
    } else {
        float satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));
        float room = 1.0 - smoothstep(0.2, 0.85, satNow);
        float hl = 1.0 - smoothstep(0.75, 0.98, lum);
        float amount = 1.0 + (satFactor - 1.0) * mix(0.3, 1.0, room * hl);
        col = clamp(mix(float3(lum), col, amount), float3(0.0), float3(1.0));
    }

    // adaptive tint (Regular) / fixed tint (Clear)
    if (adaptiveTint > 0.5) {
        float lumT = dot(col, float3(0.2126, 0.7152, 0.0722));
        float e = smoothstep(0.35, 0.75, lumT);
        col = mix(col, float3(1.0 - e), 0.14 + 0.08 * e);
    } else {
        col = mix(col, tintColor.rgb, tintColor.a);
    }
    col = col * (1.0 - dimAmount);

    // optional body colour: absorption + a little scattering
    if (glassTint.a > 0.002) {
        float lumTint = dot(col, float3(0.2126, 0.7152, 0.0722));
        float3 absorbed = col * mix(float3(1.0), glassTint.rgb, 0.85);
        float3 scattered = glassTint.rgb * (0.38 * (1.0 - lumTint));
        col = mix(col, clamp(absorbed + scattered, float3(0.0), float3(1.0)), glassTint.a);
    }

    // specular rim: two symmetric lobes (lit side + back-side inner reflection)
    float facing = dot(n, -lightDir);
    float lobeF = pow(max(facing, 0.0), 4.5);
    float lobeB = pow(max(-facing, 0.0), 4.5);
    float bandW = clamp(bevel * 0.3, 2.0, rimBandMax);
    float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);
    float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;
    float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;
    float spec = (hair * 0.70 * (lobeF + lobeB) + glow * 0.10 * lobeF) * specStrength;
    col += float3(spec);

    col = clamp(col, float3(0.0), float3(1.0));
    return half4(half3(col * cov), half(cov));
}
"""
