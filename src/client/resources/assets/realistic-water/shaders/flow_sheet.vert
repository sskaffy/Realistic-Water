#version 450

#include "common.glsl"
#include "flow_common.glsl"
layout(std430, binding = 1) readonly buffer Flow { vec4 flow[]; };
layout(location = 0) out vec3 vWorld;
layout(location = 1) flat out vec3 vCenter;
layout(location = 2) flat out vec3 vM0;
layout(location = 3) flat out vec3 vM1;
layout(location = 4) flat out vec3 vM2;
layout(location = 5) flat out float vFoam;
layout(location = 6) flat out vec4 vSoft;

void main() {
    uint ii = uint(gl_InstanceIndex);
    uint vi = uint(gl_VertexIndex);
    vec4 p = flow[ii * FLOW_STRIDE];
    float weight = flow[ii * FLOW_STRIDE + 3u].w;
    vec4 vel = flow[ii * FLOW_STRIDE + 1u];
    if (p.w < 1.0 || weight <= 0.004 || vel.w >= 1.5) {
        gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
        vWorld = vCenter = vM0 = vM1 = vM2 = vec3(0.0);
        vFoam = 0.0;
        vSoft = vec4(0.0);
        return;
    }
    float wide = flow[ii * FLOW_STRIDE + 4u].w;
    float lng = flow[ii * FLOW_STRIDE + 5u].w;
    vec3 center = flow[ii * FLOW_STRIDE + 2u].xyz;
    vec3 v = vel.xyz;
    float speed = length(v);
    vec3 along = speed > 0.05 ? v / speed : vec3(0.0, -1.0, 0.0);
    vec3 a1 = cross(vec3(0.0, 1.0, 0.0), along);
    if (dot(a1, a1) < 0.02) {
        a1 = vec3(1.0, 0.0, 0.0);
    }
    a1 = normalize(a1 - along * dot(a1, along));
    vec3 a2 = cross(along, a1);
    float far = length(center);
    float pixel = 0.16 * far / max(flowFilterScale(), 1.0);
    float ridgeWide = min(max(0.03, 3.0 * pixel), wide);
    float ridgeLong = clamp(speed * 0.05, ridgeWide, max(lng, ridgeWide));
    vec3 d = center / max(far, 0.0001);
    vec3 seen = along - d * dot(along, d);
    float sin2 = dot(seen, seen);
    vec3 u = normalize(mat3(G.invView) * vec3(0.0, 1.0, 0.0));
    float halfU = wide;
    if (sin2 > 0.0001) {
        u = seen / sqrt(sin2);
        halfU = sqrt(lng * lng * sin2 + wide * wide * (1.0 - sin2));
    }
    vec3 w = normalize(cross(d, u));
    float cx = (vi == 1u || vi == 2u || vi == 4u) ? 1.0 : -1.0;
    float cy = (vi == 2u || vi == 4u || vi == 5u) ? 1.0 : -1.0;
    vec3 world = center + (u * (cx * halfU) + w * (cy * wide)) * 1.1;
    gl_Position = flowViewProj() * vec4(world, 1.0);
    vWorld = world;
    vCenter = center;
    vM0 = along / lng;
    vM1 = a1 / wide;
    vM2 = a2 / wide;
    float volume = 4.18879 * lng * wide * wide;
    float s = flowSpacing();
    float dropVolume = s * s * s;
    vSoft = vec4(weight, 4.0 * dropVolume * weight / max(volume, 1e-9), lng / ridgeLong, wide / ridgeWide);
    vFoam = weight;
}
