#version 450
#include "common.glsl"
layout(binding = 2) uniform sampler2D sceneDepth;
layout(binding = 3) uniform sampler2D gbuffer;
layout(std430, binding = 4) readonly buffer ViewState { vec4 viewState; };
layout(location = 0) in vec2 vUV;
layout(location = 1) in vec3 vCenter;
layout(location = 2) in float vRadius;
layout(location = 3) in vec4 vData;
layout(location = 0) out vec4 outFoam;
layout(location = 1) out vec4 outSurface;

float linearDepth(float device) {
    vec4 v = G.invProj * vec4(0.0, 0.0, device, 1.0);
    return -v.z / v.w;
}

void main() {
    float r2 = dot(vUV, vUV);
    if (r2 > 1.0) {
        discard;
    }
    vec2 uv = gl_FragCoord.xy * G.screen.zw;
    float myDist = -vCenter.z - vRadius * sqrt(1.0 - r2);
    if (myDist > linearDepth(texture(sceneDepth, uv).r)) {
        discard;
    }
    float type = vData.y;
    float a = vData.z;
    vec3 color = vec3(1.0);
    bool ultraDot = ultraRegion() && type < 2.5;
    if (ultraDot) {
        a *= 1.0 - smoothstep(0.75, 1.0, r2);
        a *= smoothstep(0.0, 0.3, vData.x);
        float sunTerm = 0.5 * G.sunDir.w;
        float skyTerm = 0.75;
        color = vec3(0.9) * (vec3(1.0, 0.96, 0.9) * sunTerm + vec3(0.85, 0.92, 1.0) * skyTerm * 0.65);
        if (type > 1.5) {
            color *= vec3(0.9, 0.96, 1.0);
        }
    } else if (type > 2.5) {
        float rim = smoothstep(0.55, 1.0, r2);
        float spot = 1.0 - smoothstep(0.0, 0.08, dot(vUV - vec2(-0.35, 0.4), vUV - vec2(-0.35, 0.4)));
        a *= 0.08 + 0.55 * rim + 0.6 * spot;
        color = vec3(0.92, 0.97, 1.0);
    } else if (type < 0.5) {
        a *= G.foamA.w;
        color = vec3(0.85, 0.92, 1.0);
    } else if (type > 1.5) {
        a *= G.foamA.z;
        color = vec3(0.8, 0.9, 1.0);
    } else {
        a *= 0.9 * clamp(vData.x * 0.8, 0.0, 1.0) * exp(-2.5 * r2);
    }
    if (type < 2.5 && !ultraDot) {
        vec3 n = vec3(vUV.x, vUV.y, sqrt(max(1.0 - r2, 0.0)));
        vec3 L = G.sunDir.w > 0.0 ? normalize(G.sunDir.xyz) : normalize(mat3(G.view) * vec3(0.0, 1.0, 0.0));
        color *= mix(0.6, 1.12, clamp((dot(n, L) + 0.4) / 1.4, 0.0, 1.0));
    }
    float fd = texture(gbuffer, uv).w;
    float submerged = 0.0;
    if (viewState.x > 0.5) {
        if (type > 0.5 && type < 1.5) {
            a *= 0.15;
        }
        a *= exp(-myDist * G.scatter.w * G.misc.x * 2.0);
    } else if (fd > 0.0 && myDist > fd + 0.08) {
        submerged = myDist - fd;
        if (ultraDot) {
            color *= exp(-vec3(0.9, 0.3, 0.06) * clamp(G.ultraD.x, 0.0, 3.0) * submerged);
            a *= exp(-0.25 * submerged);
        } else {
            float path = submerged * G.misc.x;
            color *= exp(-G.absorb.rgb * path);
            a *= exp(-G.scatter.w * path);
        }
    }
    outFoam = vec4(color * a, a);
    outSurface = vec4(submerged > 0.0 ? 0.0 : a, a * myDist, ultraRegion() ? a : 0.0, 0.0);
}
