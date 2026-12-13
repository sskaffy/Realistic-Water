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

void main() {
    uint ii = uint(gl_InstanceIndex);
    uint vi = uint(gl_VertexIndex);
    vec4 p = flow[ii * FLOW_STRIDE];
    vec4 s0 = flow[ii * FLOW_STRIDE + 2u];
    if (p.w < 0.5 || s0.w <= 0.0) {
        gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
        vWorld = vec3(0.0);
        vCenter = vec3(0.0);
        vM0 = vM1 = vM2 = vec3(0.0);
        vFoam = 0.0;
        return;
    }
    vec3 a0 = flow[ii * FLOW_STRIDE + 3u].xyz;
    vec3 a1 = flow[ii * FLOW_STRIDE + 4u].xyz;
    vec3 a2 = flow[ii * FLOW_STRIDE + 5u].xyz;
    float cx = (vi == 1u || vi == 2u || vi == 4u) ? 1.0 : -1.0;
    float cy = (vi == 2u || vi == 4u || vi == 5u) ? 1.0 : -1.0;
    vec3 right = normalize(mat3(G.invView) * vec3(1.0, 0.0, 0.0));
    vec3 up = normalize(mat3(G.invView) * vec3(0.0, 1.0, 0.0));
    vec3 center = s0.xyz;
    vec3 world = center + (right * cx + up * cy) * s0.w * 1.05;
    gl_Position = flowViewProj() * vec4(world, 1.0);
    vWorld = world;
    vCenter = center;
    vM0 = a0 / max(dot(a0, a0), 1e-12);
    vM1 = a1 / max(dot(a1, a1), 1e-12);
    vM2 = a2 / max(dot(a2, a2), 1e-12);
    float white = abs(flow[ii * FLOW_STRIDE + 1u].w);
    vFoam = white * max(smoothstep(0.1, 0.5, clamp(p.w - 1.0, 0.0, 1.0)), smoothstep(0.45, 0.8, white));
}
