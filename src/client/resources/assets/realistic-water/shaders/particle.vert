#version 450
#include "common.glsl"
layout(std430, binding = 1) readonly buffer Parts { Particle parts[]; };
layout(std430, binding = 5) readonly buffer PartsHi { Particle partsHi[]; };
#define PARTS_AT(i) (uint(i) < SPLIT_PART ? parts[uint(i)] : partsHi[uint(i) - SPLIT_PART])
#ifdef DROPLETS
layout(std430, binding = 2) readonly buffer Ids { uint ids[]; };
#endif
layout(std430, binding = VIEW_BINDING) readonly buffer ViewState { vec4 viewState; };
layout(push_constant) uniform PC { vec4 a; vec4 b; } pc;

layout(location = 0) out vec2 vUV;
layout(location = 1) out vec3 vCenter;
layout(location = 2) out float vRadius;
layout(location = 3) out vec4 vData;

const vec2 CORNERS[6] = vec2[](vec2(-1, -1), vec2(1, -1), vec2(1, 1), vec2(-1, -1), vec2(1, 1), vec2(-1, 1));

void main() {
#ifdef DROPLETS
    uint packedId = ids[gl_InstanceIndex];
    Particle p = PARTS_AT(packedId & 0x1FFFFFFFu);
    float dropScale = 1.0 - 0.7 * float(packedId >> 29) / 7.0;
#else
    Particle p = PARTS_AT(uint(gl_InstanceIndex));
#endif
    vec3 rel = G.domainOrigin.xyz + p.pos.xyz * G.domainOrigin.w;
    vec3 center = (G.view * vec4(rel, 1.0)).xyz;
    float r = pc.a.x;
#ifndef DROPLETS
    bool foam = p.vel.w > 0.5 && p.vel.w < 1.5;
    if (foam && !ultraRegion()) {
        r *= pc.b.x;
    }
    bool ultraWhite = ultraRegion() && p.vel.w < 2.5;
    if (p.vel.w > 2.5) {
        r = fract(p.vel.w) * G.heatD.x * 0.5;
        foam = true;
    }
#else
    bool foam = false;
    r *= dropScale;
#endif
    float alpha = 1.0;
    float dist = -center.z;
    if (dist < pc.a.z) {
        gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
        return;
    }
    float pixelR = r * G.proj[1][1] * 0.5 * G.screen.y / dist;
    if (pixelR < pc.a.y) {
        float s = pc.a.y / max(pixelR, 1e-4);
        alpha = 1.0 / (s * s);
        r *= s;
    } else if (pc.a.w > 0.0 && pixelR > pc.a.w && !foam) {
        r *= pc.a.w / pixelR;
    }
    if (pc.a.w > 0.0) {
        alpha *= smoothstep(pc.a.z, pc.a.z + 1.2, dist);
    }
    vec2 c = CORNERS[gl_VertexIndex];
    vec3 offset = vec3(c * r, 0.0);
    float streakAngle = 0.0;
#ifdef DROPLETS

    if (ultraRegion()) {
        vec3 vv = mat3(G.view) * (p.vel.xyz * G.domainOrigin.w);
        float sp = length(vv.xy);
        if (sp > 0.5) {
            float stretch = min(sp * 0.035, 0.45);
            vec2 along = vv.xy / sp;
            vec2 across = vec2(along.y, -along.x);
            offset = vec3(across * (c.x * r) + along * (c.y * (r + 0.5 * stretch)), 0.0);
            streakAngle = atan(along.x, along.y);
        }
    }
#else

    if (ultraWhite && p.vel.w < 0.5) {
        vec3 vv = mat3(G.view) * (p.vel.xyz * G.domainOrigin.w);
        float sp = length(vv.xy);
        float smear = sp / 240.0;
        if (smear > 0.2 * r) {
            vec2 along = vv.xy / sp;
            vec2 across = vec2(along.y, -along.x);
            offset = vec3(across * (c.x * r) + along * (c.y * (r + 0.5 * smear)), 0.0);
            alpha *= r / (r + 0.5 * smear);
        }
    }
#endif
    gl_Position = G.proj * vec4(center + offset, 1.0);
    vUV = c;
    vCenter = center;
    vRadius = r;
    vData = vec4(p.pos.w, p.vel.w, alpha, streakAngle);
}
