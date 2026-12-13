#version 450

#include "common.glsl"
#include "flow_common.glsl"
layout(binding = 1) uniform sampler2D particleDepth;
layout(binding = 2) uniform sampler2D previous;
layout(push_constant) uniform PC { ivec4 a; } pc;
layout(location = 0) out vec4 outDist;

float distAt(ivec2 q, bool fromDepth) {
    if (fromDepth) {
        float d = texelFetch(particleDepth, q, 0).x;
        return d <= 0.0 ? FLOW_FAR : distance_at(vec2(q) + 0.5, d);
    }
    return texelFetch(previous, q, 0).x;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    ivec2 dir = pc.a.xy;
    bool fromDepth = pc.a.z != 0;
    float here = distAt(px, fromDepth);
    if (here >= FLOW_FAR) {
        outDist = vec4(FLOW_FAR, 0.0, 0.0, 0.0);
        return;
    }
    int radius = int(clamp(flowFilterScale() / max(here, 0.1), 2.0, 64.0));
    int stride = max(1, (radius + 15) / 16);
    float sigmaS = float(radius) * 0.5 + 0.5;
    float sigmaR = 0.05 * 2.0;
    ivec2 size = ivec2(flowSize());
    float sum = 0.0;
    float wsum = 0.0;
    for (int k = -16; k <= 16; k++) {
        int o = k * stride;
        if (abs(o) > radius) {
            continue;
        }
        ivec2 q = px + dir * o;
        if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, size))) {
            continue;
        }
        float z = distAt(q, fromDepth);
        if (z >= FLOW_FAR) {
            continue;
        }
        float dz = (z - here) / sigmaR;
        float w = exp(-float(o * o) / (2.0 * sigmaS * sigmaS)) * exp(-dz * dz);
        sum += z * w;
        wsum += w;
    }
    outDist = vec4(sum / max(wsum, 1e-6), 0.0, 0.0, 0.0);
}
