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
layout(location = 6) flat in vec4 vSoft;
layout(location = 0) out vec4 outSheet;

void main() {
    vec3 d = normalize(vWorld);
    vec3 oc = -vCenter;
    vec3 o = vec3(dot(vM0, oc), dot(vM1, oc), dot(vM2, oc));
    vec3 dd = vec3(dot(vM0, d), dot(vM1, d), dot(vM2, d));
    float a = dot(dd, dd);
    if (a < 1e-12) {
        discard;
    }
    float b = dot(o, dd);
    float rim = dot(o, o) - b * b / a;
    float far = -b / a;
    if (rim >= 1.0 || far <= 0.0) {
        discard;
    }
    float halfLen = 1.0 / sqrt(a);
    vec2 at = gl_FragCoord.xy * 2.0;
    float seen = 1.0;
    float wd = texelFetch(sceneDepth, ivec2(at), 0).x;
    if (wd > 0.0) {
        seen = clamp((distance_at(at, wd) - (far - halfLen)) / (2.0 * halfLen), 0.0, 1.0);
    }
    if (seen <= 0.0) {
        discard;
    }
    float k = 1.0 - rim;
    float water = vSoft.y * k * k * halfLen * seen;
    vec3 scale = vec3(vSoft.z, vSoft.w, vSoft.w);
    vec3 os = o * scale;
    vec3 ds = dd * scale;
    float as = dot(ds, ds);
    float ridge = 0.0;
    if (as > 1e-12) {
        float bs = dot(os, ds);
        float rs = dot(os, os) - bs * bs / as;
        if (rs < 1.0) {
            ridge = (1.0 - rs) * (1.0 - rs) * seen * vSoft.x;
        }
    }
    outSheet = vec4(water, ridge, water * far, k * seen * vFoam);
}
