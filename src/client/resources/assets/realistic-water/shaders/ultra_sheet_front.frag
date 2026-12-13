#version 450

#include "common.glsl"
layout(location = 0) in vec3 vView;
layout(location = 1) in vec3 vNormal;
layout(location = 2) in vec3 vRel;
layout(location = 3) in vec4 vSheet;
layout(location = 0) out vec4 outG;
layout(location = 1) out vec4 outMat;
#define REGION_LIGHT_BINDING 2
#include "region_light.glsl"

void main() {
    float dist = -vView.z;
    if (dist < G.surf.z) {
        discard;
    }
    float t = vSheet.x;
    float thick = vSheet.y;
    vec3 world = G.misc.yzw + vRel;
    vec3 nW = normalize(mat3(G.invView) * vNormal);
    vec3 across = normalize(cross(nW, vec3(0.0, 1.0, 0.0)) + vec3(1e-4, 0.0, 0.0));
    float u = dot(world, across);
    float down = 9.8 * t * t;
    float grow = smoothstep(0.02, 0.35, t);
    float whole = smoothstep(0.002, 0.02, thick * (1.0 + vSheet.z * 0.5)) * mix(1.0, 0.75, smoothstep(0.3, 1.2, t));
    float gaps = 0.5 + 0.5 * sin(u * 43.0 + sin(u * 9.1 + 1.7) * 3.0 + sin(down * 6.0 - G.simB.z * 5.0) * 0.8 * grow);
    if (gaps > whole + 0.08) {
        discard;
    }
    vec3 n = normalize(vNormal);
    if (dot(n, -normalize(vView)) < 0.0) {
        n = -n;
    }
    outG = vec4(n, dist);
    vec3 sim = (vRel - G.domainOrigin.xyz) / G.domainOrigin.w;
    outMat = vec4(G.matA.x + 0.2, regionLightAt(sim + vec3(0.0, 0.5, 0.0)), -(0.05 + min(t, 1.9)));
}
