// The page answers what happens on it, as Liquid Glass UI's pages do: the island arriving (glass-gather.ts, MIT, after
// GlimmScope by Noman Ijaz, MIT) and a watering note saved (glass-sweep.ts, `from: 'center'`) as a SwiftUI layer effect.
// Lengths are points, as the kit's CSS px; the Android shader (PageRipple.kt) runs the same lines.
#include <metal_stdlib>
#include <SwiftUI/SwiftUI_Metal.h>
using namespace metal;

static half4 soft(SwiftUI::Layer layer, float2 p, float r) {
    half4 acc = layer.sample(p);
    for (int i = 1; i < 16; i++) {
        float fi = float(i);
        float a = fi * 2.39996;
        acc += layer.sample(p + float2(cos(a), sin(a)) * sqrt(fi / 16.0) * r);
    }
    return acc / 16.0h;
}

// wave: crest, trough and wake (pt). tint: the sweep's colour and its band strength (0 for the arrival).
// after: the edge glow and the specks still left behind the sweep's crest.
[[ stitchable ]] half4 pageRipple(float2 px, SwiftUI::Layer layer, float2 o, float2 size, float span, float reach,
                                  float scale, float gather, float front, float width, float ring, float3 wave,
                                  float4 tint, float2 after) {
    half4 base = layer.sample(px);
    float2 d = px - o;
    float dist = length(d);
    float2 dir = dist > 0.001 ? d / dist : float2(0.0);
    float within = 1.0 - smoothstep(0.6 * reach, reach, dist);
    half4 col = base;
    if (within > 0.0) {
        // Gather: read further out near the point, so the page there is drawn in towards it, softening in a ring around it.
        float near = exp(-dist / (0.45 * span));
        float2 move = d * gather * 0.16 * near;
        float blur = gather * 16.0 * scale * near * near * smoothstep(48.0, 48.0 + 0.22 * span, dist);
        // The crest pushes the page on as it passes and a weaker trough behind it pulls back.
        float u = (dist - front) / width;
        float crest = exp(-u * u);
        float v = (u + 2.6) / 1.4;
        move -= dir * (crest * wave.x - exp(-v * v) * wave.y) * ring * scale;
        float w = (u * 0.5 + 0.2) / 0.9;
        blur += wave.z * scale * ring * exp(-w * w);
        move *= within;
        blur *= within;
        float shown = smoothstep(0.2, 1.2, length(move) + blur);
        if (shown > 0.0) {
            float2 sp = px + move;
            half4 moved = blur < 0.4 ? layer.sample(sp) : soft(layer, sp, blur);
            float split = crest * ring * 2.0 * scale * within;
            if (split > 0.3) {
                moved.r = layer.sample(sp + dir * split).r;
                moved.b = layer.sample(sp - dir * split).b;
            }
            col = mix(base, moved, half(shown));
        }
    }
    if (tint.a > 0.0) {
        // Layer colours are premultiplied, so the sweep's colours are scaled by the page's own alpha.
        half3 ink = half3(tint.rgb) * col.a;
        half3 light = mix(half3(tint.rgb), half3(1.0h), 0.65h) * col.a;
        float e = dist - front;
        // A band of colour from 180 pt behind the crest to 78 ahead of it, and a 1.5 pt bright line on the crest.
        float band = smoothstep(-180.0, 0.0, e) * (1.0 - smoothstep(0.0, 78.0, e));
        col.rgb = mix(col.rgb, ink, half(band * tint.a * ring));
        col.rgb = mix(col.rgb, light, half(exp(-(e * e) / 0.56) * ring * 0.5));
        // Behind the crest: a glow on the screen's edges (14 pt) and specks of light, both fading.
        float behind = smoothstep(front + 30.0, front - 60.0, dist);
        float edge = min(min(px.x, px.y), min(size.x - px.x, size.y - px.y));
        col.rgb = mix(col.rgb, ink, half(exp(-max(edge, 0.0) / 14.0) * 0.6 * after.x * behind));
        float2 id = floor(px / 26.0);
        float h = fract(sin(dot(id, float2(12.9898, 78.233))) * 43758.5453);
        if (h > 0.86 && dist > 24.0) {
            float2 c = (id + 0.5 + (float2(fract(h * 13.7), fract(h * 71.3)) - 0.5) * 0.7) * 26.0;
            float speck = 1.0 - smoothstep(0.5, 1.6, length(px - c));
            col.rgb = mix(col.rgb, light, half(speck * 0.8 * after.y * behind));
        }
    }
    return col;
}
