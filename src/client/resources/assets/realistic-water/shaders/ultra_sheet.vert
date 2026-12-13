#version 450

#include "common.glsl"
layout(std430, binding = 1) readonly buffer Lips { uint drawVertices; uint drawInstances; uint drawFirstVertex; uint drawFirstInstance; vec4 lips[]; };
layout(location = 0) out vec3 vView;
layout(location = 1) out vec3 vNormal;
layout(location = 2) out vec3 vRel;
layout(location = 3) out vec4 vSheet;

#define PIECES 16u

const vec2 PAT[6] = vec2[](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));

void main() {
    uint lip = uint(gl_InstanceIndex);
    uint piece = (uint(gl_VertexIndex) / 6u) % PIECES;
    vec2 c = PAT[gl_VertexIndex % 6];
    vec4 a = lips[lip * 3u];
    vec4 b = lips[lip * 3u + 1u];
    vec3 d = vec3(b.x, 0.0, b.y);
    float run = b.z;
    float tEnd = b.w;
    float depth = a.w;
    float gy = G.gravityDt.y;

    float s = (float(piece) + c.y) / float(PIECES);
    float t = tEnd * s * s;
    vec3 across = vec3(-d.z, 0.0, d.x);
    vec3 p = a.xyz + d * (run * t - 0.05) + vec3(0.0, 0.5 * gy * t * t, 0.0) + across * ((c.x - 0.5) * 1.15);
    vec3 v = d * run + vec3(0.0, gy * t, 0.0);
    float speed = length(v);
    vec3 tangent = v / max(speed, 1e-4);
    vec3 nW = normalize(cross(across, tangent));
    if (dot(nW, d) < 0.0) {
        nW = -nW;
    }
    vec3 rel = G.domainOrigin.xyz + p * G.domainOrigin.w;
    vec4 view = G.view * vec4(rel, 1.0);
    vView = view.xyz;
    vRel = rel;
    vNormal = mat3(G.view) * nW;
    float h = G.domainOrigin.w;
    vSheet = vec4(t, max(depth * run / max(speed, 1e-3), 0.25) * h, speed * h, 0.0);
    gl_Position = G.proj * view;
}
