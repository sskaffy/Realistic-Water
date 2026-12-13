#version 450

#include "common.glsl"
#include "flow_common.glsl"
layout(std430, binding = 1) readonly buffer Columns { vec4 columns[]; };
layout(location = 0) out vec2 vGrid;
layout(location = 1) out vec3 vRel;
layout(location = 2) flat out vec4 vSide;

ivec3 boxSize() {
    return G.boxMax.xyz - G.boxMin.xyz;
}

float surfaceOf(ivec2 c) {
    ivec3 bd = boxSize();
    if (any(lessThan(c, ivec2(0))) || any(greaterThanEqual(c, bd.xz))) {
        return -1.0;
    }
    return columns[uint(c.x + c.y * bd.x) * 2u].x;
}

float floorOf(ivec2 c) {
    ivec3 bd = boxSize();
    return columns[uint(c.x + c.y * bd.x) * 2u + 1u].x;
}

float cornerHeight(ivec2 corner, float own) {
    float sum = 0.0;
    float n = 0.0;
    for (int k = 0; k < 4; k++) {
        float s = surfaceOf(corner - ivec2(1 - (k & 1), 1 - (k >> 1)));
        if (s >= 0.0 && abs(s - own) < 3.0) {
            sum += s;
            n += 1.0;
        }
    }
    return n > 0.0 ? sum / n : own;
}

const vec2 QUAD[6] = vec2[](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));
const ivec2 SIDES[4] = ivec2[](ivec2(1, 0), ivec2(-1, 0), ivec2(0, 1), ivec2(0, -1));

void hide() {
    gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
    vGrid = vec2(0.0);
    vRel = vec3(0.0);
    vSide = vec4(0.0);
}

void main() {
    int vi = gl_VertexIndex;
    int t = vi / 30;
    int part = (vi % 30) / 6;
    vec2 q = QUAD[vi % 6];
    ivec3 bd = boxSize();
    ivec2 c = ivec2(t % bd.x, t / bd.x);
    if (c.y >= bd.z) {
        hide();
        return;
    }
    float own = surfaceOf(c);
    if (own < 0.0) {
        hide();
        return;
    }
    vec3 sim;
    vec2 grid;
    if (part == 0) {
        ivec2 corner = c + ivec2(q);
        sim = vec3(float(G.boxMin.x + corner.x), cornerHeight(corner, own), float(G.boxMin.z + corner.y));
        grid = vec2(corner);
        vSide = vec4(0.0, 1.0, 0.0, 0.0);
    } else {
        ivec2 s = SIDES[part - 1];
        float other = surfaceOf(c + s);
        int blocked = int(columns[uint(c.x + c.y * bd.x) * 2u + 1u].w + 0.5);
        if ((blocked & (1 << (part - 1))) != 0 || other >= 0.0 && other >= own - 1.5) {
            hide();
            return;
        }
        float bottom = max(other, floorOf(c));
        ivec2 e0 = c + ivec2(s.x > 0 ? 1 : 0, s.y > 0 ? 1 : 0);
        ivec2 e1 = e0 + (s.x != 0 ? ivec2(0, 1) : ivec2(1, 0));
        ivec2 corner = q.x < 0.5 ? e0 : e1;
        float top = cornerHeight(corner, own);
        sim = vec3(float(G.boxMin.x + corner.x), mix(bottom, top, q.y), float(G.boxMin.z + corner.y));
        grid = vec2(corner);
        vSide = vec4(float(s.x), 0.0, float(s.y), 1.0);
    }
    vec3 rel = G.domainOrigin.xyz + sim * G.domainOrigin.w;
    gl_Position = flowViewProj() * vec4(rel, 1.0);
    vGrid = grid;
    vRel = rel;
}
