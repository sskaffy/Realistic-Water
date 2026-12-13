#version 450

#include "common.glsl"
#include "flow_common.glsl"
layout(binding = 2) uniform sampler2D sceneDepth;
layout(location = 0) in vec3 vWorld;
layout(location = 1) flat in vec3 vCenter;
layout(location = 2) flat in vec3 vM0;
layout(location = 3) flat in vec3 vM1;
layout(location = 4) flat in vec3 vM2;
layout(location = 5) flat in float vFoam;
layout(location = 0) out vec4 outThick;
#include "flow_ellipsoid.glsl"

void main() {
    vec2 hit = ellipsoidHit();
    if (hit.x <= 0.0) {
        discard;
    }
    vec4 c = flowViewProj() * vec4(normalize(vWorld) * hit.x, 1.0);
    if (c.z / c.w < texelFetch(sceneDepth, ivec2(gl_FragCoord.xy), 0).x) {
        discard;
    }
    float halfChord = (hit.y - hit.x) * 0.5;
    outThick = vec4(halfChord, vFoam * halfChord, 0.0, 0.0);
}
