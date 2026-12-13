#version 450

#include "common.glsl"
#include "flow_common.glsl"
layout(std430, binding = 1) readonly buffer Columns { vec4 columns[]; };
layout(location = 0) in vec2 vGrid;
layout(location = 1) in vec3 vRel;
layout(location = 2) flat in vec4 vSide;
layout(location = 0) out vec4 outN;
layout(location = 1) out vec4 outAux;

ivec3 boxSize() {
    return G.boxMax.xyz - G.boxMin.xyz;
}

uint colIndex(ivec2 c) {
    ivec3 bd = boxSize();
    c = clamp(c, ivec2(0), bd.xz - 1);
    return uint(c.x + c.y * bd.x) * 2u;
}

void main() {
    float h = G.domainOrigin.w;
    float res = G.camGrid.w;
    float dist = length(vRel);
    if (vSide.w > 0.5) {
        ivec2 c = ivec2(floor(vGrid - vec2(vSide.x, vSide.z) * 0.5));
        vec4 a = columns[colIndex(c)];
        vec4 b = columns[colIndex(c) + 1u];
        outN = vec4(flowPackNormal(vSide.xyz), 0.0, 2.0);
        outAux = vec4(max(a.y, 0.05), b.y, 0.0, dist);
        return;
    }

    vec2 g = vGrid - 0.5;
    ivec2 c = ivec2(floor(g + 0.5));
    vec2 t = g - vec2(c);
    vec3 wx = vec3(0.5 * (0.5 - t.x) * (0.5 - t.x), 0.75 - t.x * t.x, 0.5 * (0.5 + t.x) * (0.5 + t.x));
    vec3 wz = vec3(0.5 * (0.5 - t.y) * (0.5 - t.y), 0.75 - t.y * t.y, 0.5 * (0.5 + t.y) * (0.5 + t.y));
    vec3 sx = vec3(t.x - 0.5, -2.0 * t.x, t.x + 0.5);
    vec3 sz = vec3(t.y - 0.5, -2.0 * t.y, t.y + 0.5);
    const vec3 BEND = vec3(1.0, -2.0, 1.0);
    float centre = columns[colIndex(c)].x * h;
    vec2 slope = vec2(0.0);
    float curve = 0.0;
    float depth = 0.0;
    float wet = 0.0;
    vec2 vel = vec2(0.0);
    float foam = 0.0;
    float sky = 0.0;
    for (int dj = 0; dj < 3; dj++) {
        for (int di = 0; di < 3; di++) {
            uint i = colIndex(c + ivec2(di - 1, dj - 1));
            vec4 a = columns[i];
            vec4 b = columns[i + 1u];

            float lim = max(0.5 * h, 0.02);
            float e = a.x >= 0.0 ? clamp(a.x * h, centre - lim, centre + lim) : centre;
            float w = wx[di] * wz[dj];
            slope += vec2(sx[di] * wz[dj], wx[di] * sz[dj]) * e;
            curve += (BEND[di] * wz[dj] + wx[di] * BEND[dj]) * e;
            if (a.x >= 0.0) {
                depth += w * a.y;
                wet += w;
                vel += w * a.zw;
                foam += w * b.z;
                sky += w * b.y;
            }
        }
    }
    sky /= max(wet, 1e-4);
    slope *= res;
    curve *= res * res;
    vec3 world = flowWorld(vRel);
    vec2 place = world.xz;
    float tm = flowSeconds();
    float run = length(vel);

    float lively = max(smoothstep(0.08, 1.4, run), 0.3) * smoothstep(0.004, 0.03, depth);
    float deep = smoothstep(1.0, 6.0, depth);
    if (deep > 0.0) {
        slope += swell(place, tm).yz * deep * G.ultraF.z;
    }
    if (lively > 0.001) {
        slope += riding(place, vel, tm) * 0.1 * lively * G.ultraF.y;
    }
    vec3 n = normalize(vec3(-slope.x, 1.0, -slope.y));
    float white = clamp(foam * G.ultraF.x, 0.0, 1.0);
    float churned = froth(white, place, vel, tm);
    outN = vec4(flowPackNormal(n), mix(white, churned, smoothstep(0.1, 0.4, depth)), clamp(wet, 0.0, 1.0));
    outAux = vec4(depth, sky, clamp(curve, -60.0, 60.0), dist);
}
