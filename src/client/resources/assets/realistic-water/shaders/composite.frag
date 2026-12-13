#version 450
#include "common.glsl"
layout(binding = 1) uniform sampler2D gbuffer;
layout(binding = 2) uniform sampler2D thicknessTex;
layout(binding = 3) uniform sampler2D sceneColor;
layout(binding = 4) uniform sampler2D sceneDepth;
layout(binding = 5) uniform sampler2D foamTex;
layout(binding = 6) uniform sampler2D materialTex;
layout(std430, binding = 7) readonly buffer ViewState { vec4 viewState; };
layout(std430, binding = 8) readonly buffer SlimeTex { int slimeTex[]; };
#define LIGHTMAP_BINDING 9
#include "fluid_light.glsl"
layout(binding = 10) uniform sampler2D foamSurfaceTex;
layout(std430, binding = 11) readonly buffer SeaColors { uint seaColors[]; };
layout(push_constant) uniform Push { vec4 area; float filterMat; float sea; float background; float debug; float colorMap; float traced; } pc;
layout(std430, binding = 12) readonly buffer Caustics { uint causticMap[]; };
layout(std430, binding = 13) readonly buffer Traced { uvec2 traced[]; };

vec4 tracedAt() {
    if (pc.traced < 0.5) {
        return vec4(0.0);
    }
    ivec2 px = ivec2(gl_FragCoord.xy);
    uvec2 v = traced[px.x + px.y * int(G.screen.x + 0.5)];
    vec2 rg = unpackHalf2x16(v.x);
    vec2 ba = unpackHalf2x16(v.y);
    return vec4(rg, ba);
}
#include "ultra_water.glsl"
bool gUltra = false;
float gSheetT = -1.0;
vec3 shadeFallSheet(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, vec2 bs);
vec3 shadeUltraWater(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, float thickness, float vertical, vec2 bs);
#define SEA_COLOR_CELLS 512
const vec3 OCEAN_WATER = vec3(63.0, 118.0, 228.0) / 255.0;
const float VANILLA_WATER_TEXTURE = 0.694;

bool readable(vec2 uv) {
    return all(greaterThanEqual(uv, pc.area.xy)) && all(lessThanEqual(uv, pc.area.zw));
}

float thicknessAt(vec2 uv) {
    return readable(uv) ? texture(thicknessTex, uv).r : 0.0;
}
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;
const float SPECULAR_CAP = 30.0;

float gBackground = -1.0;
float gDepth = 0.0;
vec3 gScatter = vec3(0.0);
vec3 gAbsorb = vec3(0.0);
bool gCustomSet = false;
vec3 gCustomColor = vec3(0.0);
vec3 gCustomAbsorb = vec3(0.0);
vec3 gCustomScatter = vec3(0.0);

vec3 customHue(float h) {
    vec3 rgb = clamp(abs(fract(h + vec3(0.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
    return pow(mix(vec3(1.0), rgb, 0.85), vec3(2.2));
}

vec3 customColorAt(vec3 world) {
    int style = int(G.liquidC.z + 0.5);
    if (style == 0) {
        return G.liquidB.rgb;
    }
    int dir = int(G.liquidE.x + 0.5);
    float along = dir == 0 ? world.y : dir == 1 ? (world.x + world.z) * 0.70710678 : (world.x + world.y + world.z) * 0.57735027;
    float phase = (along - G.simB.z * G.liquidC.w) / max(G.liquidD.w, 0.25);
    if (style == 2) {
        return customHue(fract(phase));
    }
    return mix(G.liquidB.rgb, G.liquidD.rgb, 0.5 - 0.5 * cos(6.2831853 * phase));
}

void setCustomColor(vec3 world) {
    gCustomSet = true;
    gCustomColor = customColorAt(world);
    gCustomAbsorb = (1.0 - gCustomColor) * G.liquidC.x;
    gCustomScatter = gCustomColor * G.liquidC.y;
}
vec3 gSeaWater = vec3(-1.0);
float gSeaRough = 0.0;
vec3 gSeaRatio = vec3(1.0);

vec3 unpackRgb(uint v) {
    return vec3((v >> 16) & 0xFFu, (v >> 8) & 0xFFu, v & 0xFFu) / 255.0;
}

vec4 seaColorAt(vec3 rel) {
    vec2 local = vec2(G.dims.xz & 3) + G.camGrid.xz + rel.xz;
    vec2 f = local * 0.25 - 0.5;
    vec2 fl = floor(f);
    vec2 t = f - fl;
    ivec2 base = (G.dims.xz >> 2) + ivec2(fl);
    vec4 sum = vec4(0.0);
    for (int k = 0; k < 4; k++) {
        ivec2 c = base + ivec2(k & 1, k >> 1);
        uint v = seaColors[(c.x & (SEA_COLOR_CELLS - 1)) + (c.y & (SEA_COLOR_CELLS - 1)) * SEA_COLOR_CELLS];
        uint tag = 0x80u | uint((c.x >> 9) & 7) | uint((c.y >> 9) & 7) << 3;
        if ((v >> 24) == tag) {
            float w = ((k & 1) != 0 ? t.x : 1.0 - t.x) * ((k >> 1) != 0 ? t.y : 1.0 - t.y);
            sum += vec4(unpackRgb(v) * w, w);
        }
    }
    return sum.w > 1e-4 ? vec4(sum.rgb / sum.w, sum.w) : vec4(0.0);
}

void seaLook(vec3 rel) {
    gScatter = G.scatter.rgb;
    gAbsorb = G.absorb.rgb;
    gSeaWater = vec3(-1.0);
    gSeaRatio = vec3(1.0);
    if (pc.sea < 0.5 || pc.colorMap < 0.5) {
        return;
    }
    vec4 c = seaColorAt(rel);
    if (c.w <= 0.0) {
        return;
    }
    gSeaWater = c.rgb;
    vec3 ratio = clamp(c.rgb / OCEAN_WATER, vec3(0.25), vec3(4.0));
    gSeaRatio = ratio;
    gScatter *= ratio;
    gAbsorb /= ratio;
}

vec3 behindAt(vec2 uv) {
    return gBackground < 0.0 ? texture(sceneColor, uv).rgb : vec3(gBackground);
}

float linearDepth(float device) {
    vec4 v = G.invProj * vec4(0.0, 0.0, device, 1.0);
    return -v.z / v.w;
}

vec3 viewPosAt(vec2 uv, float dist) {
    vec4 v = G.invProj * vec4(uv * 2.0 - 1.0, 0.5, 1.0);
    vec3 dir = v.xyz / v.w;
    return dir * (dist / -dir.z);
}

float pixelFootprint(float dist) {
    return 2.0 * dist / max(G.proj[1][1] * G.screen.y, 1e-4);
}

vec3 skyColor(vec3 dirWorld) {
    float t = dirWorld.y;
    vec3 horizon = G.fogColor.rgb;
    vec3 zenith = G.skyColor.rgb;
    if (t >= 0.0) {
        return mix(horizon, zenith, smoothstep(0.0, 0.45, t));
    }
    return horizon * mix(0.9, 0.35, smoothstep(0.0, 0.35, -t));
}

vec3 traceReflection(vec3 origin, vec3 R, out float hit) {
    hit = 0.0;
    if (gBackground >= 0.0) {
        return vec3(0.0);
    }
    vec3 pos = origin;
    float stepLen = 0.15;
    int steps = int(G.perfA.x + 0.5);
    float growth = G.perfA.y > 1.0 ? G.perfA.y : 1.1;
    for (int i = 0; i < steps; i++) {
        pos += R * stepLen;
        stepLen *= growth;
        vec4 clip = G.proj * vec4(pos, 1.0);
        if (clip.w <= 0.0) {
            break;
        }
        vec2 suv = clip.xy / clip.w * 0.5 + 0.5;
        if (any(lessThan(suv, vec2(0.0))) || any(greaterThan(suv, vec2(1.0)))) {
            break;
        }
        float sceneDist = linearDepth(texture(sceneDepth, suv).r);
        float rayDist = -pos.z;
        if (rayDist > sceneDist && rayDist - sceneDist < stepLen * 2.0 + 0.25) {
            float fluidDist = texture(gbuffer, suv).w;
            if (fluidDist > 0.0 && fluidDist < sceneDist - 0.02) {
                break;
            }
            vec2 edge = smoothstep(vec2(0.0), vec2(0.08), suv) * (1.0 - smoothstep(vec2(0.92), vec2(1.0), suv));
            hit = edge.x * edge.y;
            return texture(sceneColor, suv).rgb;
        }
    }
    return vec3(0.0);
}

const vec2 RIPPLE_DIR[5] = vec2[](vec2(0.94, 0.34), vec2(-0.42, 0.91), vec2(0.71, -0.70), vec2(-0.86, -0.51), vec2(0.21, 0.98));
const float RIPPLE_FREQ[5] = float[](1.0, 1.93, 3.57, 6.41, 11.7);
const float RIPPLE_WEIGHT[5] = float[](0.357, 0.250, 0.179, 0.125, 0.089);

float gRippleLost = 0.0;

vec2 rippleGradient(vec2 p, float t, float footprint) {
    vec2 g = vec2(0.0);
    vec2 q = p;
    float lostVar = 0.0;
    for (int i = 0; i < 5; i++) {
        float lambda = 6.2831853 / RIPPLE_FREQ[i];
        float fade = smoothstep(1.5, 4.0, lambda / max(footprint, 1e-5));
        lostVar += (1.0 - fade * fade) * RIPPLE_WEIGHT[i] * RIPPLE_WEIGHT[i];
    }
    gRippleLost = sqrt(lostVar);
    for (int i = 0; i < 5; i++) {
        float lambda = 6.2831853 / RIPPLE_FREQ[i];
        float fade = smoothstep(1.5, 4.0, lambda / max(footprint, 1e-5));
        if (fade <= 0.0) {
            break;
        }
        float phase = dot(q, RIPPLE_DIR[i]) * RIPPLE_FREQ[i] + t * (0.8 + 0.3 * float(i));
        g += RIPPLE_DIR[i] * (RIPPLE_WEIGHT[i] * fade * cos(phase));
        q += RIPPLE_DIR[i].yx * (RIPPLE_WEIGHT[i] / RIPPLE_FREQ[i] * sin(phase) * 0.6);
    }
    return g;
}

vec3 rippleNormal(vec3 nView, vec3 viewPos, float footprint) {
    gRippleLost = 0.0;
    if (G.shadeA.x <= 0.0) {
        return nView;
    }
    vec3 nWorld = normalize(mat3(G.invView) * nView);
    vec3 world = G.misc.yzw + (G.invView * vec4(viewPos, 1.0)).xyz;
    float scale = max(G.shadeA.y, 1e-3);
    vec2 grad = rippleGradient(world.xz * scale, G.simB.z * G.shadeA.z, footprint * scale);
    vec3 g = vec3(grad.x, 0.0, grad.y) * G.shadeA.x;
    return normalize(mat3(G.view) * normalize(nWorld - (g - nWorld * dot(g, nWorld))));
}

vec3 sunSpecular(vec3 n, vec3 V, float footprint, float extraRough) {
    vec3 L = normalize(G.sunDir.xyz);
    float NoL = dot(n, L);
    if (NoL <= 0.0 || G.sunDir.w <= 0.0) {
        return vec3(0.0);
    }
    vec3 H = normalize(L + V);
    float NoH = max(dot(n, H), 0.0);
    float NoV = max(dot(n, V), 1e-3);
    float base = G.shadeA.w + footprint * 0.25;
    float rough = clamp(extraRough > 0.0 ? sqrt(base * base + extraRough * extraRough) : base, 0.02, 0.7);
    float a2 = rough * rough * rough * rough;
    float den = NoH * NoH * (a2 - 1.0) + 1.0;
    float D = a2 / max(PI * den * den, 1e-9);
    float F = 0.02 + 0.98 * pow(1.0 - max(dot(V, H), 0.0), 5.0);
    float k = rough * rough * 0.5;
    float Vis = 0.5 / max(NoL * (NoV * (1.0 - k) + k) + NoV * (NoL * (1.0 - k) + k), 1e-5);
    return vec3(1.0, 0.96, 0.88) * min(D * Vis * F * NoL * G.shadeB.x, SPECULAR_CAP) * G.sunDir.w;
}

float vnoise(vec3 p);

vec3 lavaTexture(vec3 world, float footprint) {
    float t = G.simB.z;
    vec3 p = world * 1.1 + vec3(0.0, t * 0.02, 0.0);
    vec3 warp = vec3(vnoise(p * 0.8 + 3.1), vnoise(p * 0.8 + 11.7), vnoise(p * 0.8 + 27.3)) - 0.5;
    p += warp * 0.9;
    float broad = 0.6 * vnoise(p) + 0.28 * vnoise(p * 2.1 + 5.0) + 0.12 * vnoise(p * 4.3 + 9.0);
    float crust = smoothstep(0.48, 0.68, broad);
    float vein = 1.0 - abs(2.0 * vnoise(p * 2.6 + warp * 1.5 + vec3(0.0, t * 0.05, 0.0)) - 1.0);
    vein = pow(vein, 5.0) * (1.0 - 0.6 * crust);
    float speckle = vnoise(p * 9.0);
    vec3 tex = mix(vec3(1.12, 1.08, 1.0), vec3(0.42, 0.3, 0.22), crust) * (0.88 + 0.24 * speckle)
        + vec3(0.9, 0.75, 0.35) * vein;
    float detail = 1.0 - smoothstep(0.12, 0.6, footprint);
    return mix(vec3(0.9, 0.85, 0.78), tex, detail);
}

vec3 shadeAboveLava(vec2 uv, vec3 n, float fd, float ambient) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    float footprint = pixelFootprint(fd);
    vec3 wrinkled = rippleNormal(n, P, footprint);
    n = normalize(mix(n, wrinkled, smoothstep(0.0, 0.2, dot(wrinkled, V))));
    float path = max(thicknessAt(uv), 0.0) * G.waterA.y;
    vec3 glow = (gCustomSet ? gCustomScatter : G.scatter.rgb) * (1.4 + ambient);
    if (G.perfA.z > 0.5) {
        glow *= lavaTexture(G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz, footprint);
    }
    vec3 core = glow * (1.0 - exp(-G.scatter.w * path * 0.45));
    float fresnel = pow(1.0 - clamp(dot(n, V), 0.0, 1.0), 2.0);
    vec3 rim = glow * fresnel * 0.85;
    return core + rim + sunSpecular(n, V, footprint, 0.0) * vec3(1.0, 0.65, 0.25);
}

const vec3 STYLE2_ABSORB = vec3(0.11, 0.022, 0.012);
const vec3 STYLE2_DEEP = vec3(0.015, 0.115, 0.17);
const vec3 STYLE2_BELOW = vec3(0.02, 0.12, 0.16);
const vec3 STYLE2_FOAM = vec3(0.93, 0.96, 0.98);
const vec2 STYLE2_RIPPLE_DIR[4] = vec2[](vec2(0.96, 0.28), vec2(-0.37, 0.93), vec2(0.62, -0.78), vec2(-0.98, -0.2));

bool style2() {
    return G.perfA.z > 0.5;
}

float style2Day() {
    return clamp((G.skyColor.w - 0.15) / 0.75, 0.0, 1.0);
}

vec3 style2Sky(vec3 d) {
    float day = style2Day();
    vec3 zenith = G.skyColor.rgb;
    vec3 haze = mix(zenith, mix(G.fogColor.rgb, vec3(0.93, 0.96, 1.0) * (0.06 + 0.94 * day), 0.5), 0.72);
    vec3 c = mix(haze, zenith, smoothstep(0.0, 0.75, d.y));
    vec3 sunW = normalize(mat3(G.invView) * G.sunDir.xyz);
    float toward = max(dot(normalize(d), sunW), 0.0);
    c += vec3(1.0, 0.93, 0.8) * (0.18 * pow(toward, 8.0) + 0.5 * pow(toward, 96.0)) * G.sunDir.w;
    return mix(haze * vec3(0.5, 0.55, 0.5), c, smoothstep(-0.25, 0.0, d.y));
}

vec2 style2Ripples(vec2 xz, float t) {
    vec2 g = vec2(0.0);
    for (int k = 0; k < 4; k++) {
        float f = 5.0 + 3.7 * float(k);
        float phase = dot(STYLE2_RIPPLE_DIR[k], xz) * f + t * (1.3 + 0.45 * float(k));
        g += STYLE2_RIPPLE_DIR[k] * cos(phase) * (0.016 / (1.0 + 0.6 * float(k)));
    }
    return g;
}

float style2Lobe(float rough, float NoH, float FH, float NoV) {
    float a = rough * rough * rough * rough;
    float den = NoH * NoH * (a - 1.0) + 1.0;
    return a / max(PI * den * den, 1e-9) * FH / (4.0 * max(NoV, 0.05));
}

vec3 shadeStyle2Water(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, float thickness, float vertical, vec2 bs) {
    vec3 nW = normalize(mat3(G.invView) * n);
    vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz;
    float stretched = footprint / max(abs(dot(n, V)), 0.02);
    vec2 rip = style2Ripples(world.xz, G.simB.z) * smoothstep(0.6, 0.95, nW.y) * smoothstep(0.25, 1.5, vertical)
        * (1.0 - smoothstep(0.08, 0.3, stretched));
    vec3 rippled = normalize(mat3(G.view) * normalize(nW + vec3(rip.x, 0.0, rip.y)));
    if (dot(rippled, V) > 0.0) {
        n = rippled;
        nW = normalize(mat3(G.invView) * n);
    }
    float lostRough = pc.sea > 0.5 ? gSeaRough : 0.0;
    float path = thickness * G.waterA.y;

    float facing = dot(n, V);
    if (facing < 0.08) {
        n = normalize(n + V * (0.08 - facing));
        nW = normalize(mat3(G.invView) * n);
    }
    vec2 offset = n.xy * G.waterA.z * clamp(thickness, 0.0, 2.0) / max(fd, 1.0);
    vec2 probe = clamp(uv + offset, vec2(0.0), vec2(1.0));
    float keep = smoothstep(0.0, 0.5, linearDepth(texture(sceneDepth, probe).r) - fd) * smoothstep(0.0, 0.05, thicknessAt(probe));
    vec2 ruv = clamp(uv + offset * keep, vec2(0.0), vec2(1.0));
    if (linearDepth(texture(sceneDepth, ruv).r) < fd) {
        ruv = uv;
    }
    vec3 lightColor = vanillaLight(bs);
    vec3 under = behindAt(ruv) * mix(1.0, 0.9, smoothstep(0.0, 0.01, path));
    vec3 deep = STYLE2_DEEP * gSeaRatio * max(lightColor, vec3(0.06));
    vec3 water = mix(under * exp(-STYLE2_ABSORB / gSeaRatio * path), deep, 1.0 - exp(-0.05 * path));
    if (G.compat.w > 0.0) {
        vec3 tint = gSeaWater.r >= 0.0 ? gSeaWater * VANILLA_WATER_TEXTURE * lightColor : STYLE2_DEEP / STYLE2_DEEP.b * 0.6 * lightColor;
        water = mix(water, tint, G.compat.w);
    }

    vec3 Rv = reflect(-V, n);
    vec3 Rw = (G.invView * vec4(Rv, 0.0)).xyz;
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    vec3 sky = style2Sky(Rw) * skyVisible + max(vec3(0.015, 0.02, 0.025), lightColor * 0.05) * (1.0 - skyVisible);
    float chop = smoothstep(0.02, 0.16, 1.0 - abs(nW.y)) * smoothstep(0.7, 0.9, abs(nW.y) + 0.25);
    vec3 reflection = mix(sky, ssr, hit * (1.0 - 0.85 * chop));
    float NoV = max(dot(n, V), 0.0);
    float body = pc.sea > 0.5 ? 1.0
        : smoothstep(0.0, 0.03, thickness) * mix(0.35, 1.0, smoothstep(0.05, 0.6, thickness * max(NoV, 0.1)));
    float F = (0.02 + (max(1.0 - lostRough, 0.02) - 0.02) * pow(1.0 - NoV, 5.0)) * body;
    vec3 color = mix(water, reflection, F);

    vec3 L = normalize(G.sunDir.xyz);
    if (dot(n, L) > 0.0 && G.sunDir.w > 0.0) {
        vec3 H = normalize(L + V);
        float NoH = max(dot(n, H), 0.0);
        float FH = 0.02 + 0.98 * pow(1.0 - max(dot(V, H), 0.0), 5.0);
        float spread = length(vec2(footprint * 0.25, lostRough));
        float sharp = style2Lobe(0.186 + spread, NoH, FH, NoV);
        float soft = style2Lobe(0.416 + spread, NoH, FH, NoV);
        color += vec3(1.0, 0.96, 0.88) * (min(sharp, 40.0) * 0.6 + min(soft, 4.0) * 0.35) * G.sunDir.w * smoothstep(0.5, 0.95, bs.y) * body;
    }
    return color;
}

vec3 shadeAboveWater(vec2 uv, vec3 n, float fd, float sceneDist, float ambient, vec2 bs) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    float footprint = pixelFootprint(fd);
    float thickness = clamp(thicknessAt(uv), 0.0, max(sceneDist - fd, 0.0));
    vec3 upV = normalize(mat3(G.view) * vec3(0.0, 1.0, 0.0));
    float vertical = thickness * abs(dot(V, upV));
    float film = (1.0 - smoothstep(0.02, max(G.shadeB.z, 0.03), vertical)) * smoothstep(0.2, 0.6, dot(n, upV));
    n = normalize(mix(n, upV, film * 0.9));
    if (G.perfA.w > 0.5 && pc.sea < 0.5) {
        n = normalize(mix(n, upV, 0.75 * smoothstep(0.8, 0.97, dot(n, upV))));
    }
    if (gUltra) {
        return shadeUltraWater(uv, P, V, n, fd, footprint, thickness, vertical, bs);
    }
    if (style2()) {
        gRippleLost = 0.0;
        return shadeStyle2Water(uv, P, V, n, fd, footprint, thickness, vertical, bs);
    }
    float stretched = footprint / max(abs(dot(n, V)), 0.02);
    vec3 wrinkled = rippleNormal(n, P, stretched);
    n = normalize(mix(n, wrinkled, smoothstep(0.0, 0.15, dot(wrinkled, V))));
    float lostRough = pc.sea > 0.5 ? length(vec2(gSeaRough, gRippleLost * G.shadeA.x)) : 0.0;

    vec2 offset = n.xy * G.waterA.z * clamp(thickness, 0.0, 2.0) / max(fd, 1.0);
    vec2 ruv = clamp(uv + offset, vec2(0.0), vec2(1.0));
    float refrDist = linearDepth(texture(sceneDepth, ruv).r);
    float path = clamp(thicknessAt(ruv), 0.0, max(refrDist - fd, 0.0));
    if (refrDist < fd) {
        ruv = uv;
        path = thickness;
    }
    path *= G.waterA.y;
    vec3 under = behindAt(ruv);
    float wet = G.shadeB.y * smoothstep(0.0, 0.03, path);
    under = pow(max(under, vec3(0.0)), vec3(1.0 + wet)) * (1.0 - 0.15 * wet);
    vec3 transmitted = under * exp(-gAbsorb * path);
    vec3 lightColor = vanillaLight(bs);
    vec3 scattered = gScatter * lightColor * (1.0 - exp(-G.scatter.w * path));
    vec3 water = transmitted + scattered;
    if (G.compat.w > 0.0) {
        vec3 tint = gSeaWater.r >= 0.0 ? gSeaWater * VANILLA_WATER_TEXTURE * lightColor
            : G.scatter.rgb / max(max(G.scatter.r, G.scatter.g), max(G.scatter.b, 1e-3)) * 0.6 * lightColor;
        water = mix(water, tint, G.compat.w);
    }

    vec3 Rv = reflect(-V, n);
    vec3 Rw = (G.invView * vec4(Rv, 0.0)).xyz;
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    vec3 reflection = mix(skyColor(Rw) * mix(lightColor * 0.3, vec3(1.0), skyVisible), ssr, hit);
    float F = 0.02 + (max(1.0 - lostRough, 0.02) - 0.02) * pow(1.0 - clamp(dot(n, V), 0.0, 1.0), 5.0);
    return mix(water, reflection, F) + sunSpecular(n, V, footprint, lostRough) * smoothstep(0.5, 0.95, bs.y);
}

float hash3(ivec3 c) {
    return float(hash(uint(c.x) * 73856093u ^ uint(c.y) * 19349663u ^ uint(c.z) * 83492791u)) * (1.0 / 4294967295.0);
}

float vnoise(vec3 p) {
    ivec3 b = ivec3(floor(p));
    vec3 f = p - vec3(b);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(hash3(b), hash3(b + ivec3(1, 0, 0)), f.x);
    float c = mix(hash3(b + ivec3(0, 1, 0)), hash3(b + ivec3(1, 1, 0)), f.x);
    float d = mix(hash3(b + ivec3(0, 0, 1)), hash3(b + ivec3(1, 0, 1)), f.x);
    float e = mix(hash3(b + ivec3(0, 1, 1)), hash3(b + ivec3(1, 1, 1)), f.x);
    return mix(mix(a, c, f.y), mix(d, e, f.y), f.z);
}

float grainHeight(vec3 p) {
    return vnoise(p) + 0.5 * vnoise(p * 2.3 + 17.0);
}

vec3 grainNormal(vec3 world, vec3 nWorld, float scale, float amp, float footprint) {
    float fade = 1.0 - smoothstep(0.3, 1.2, footprint * scale);
    if (amp * fade <= 1e-3) {
        return nWorld;
    }
    const float E = 0.35;
    vec3 p = world * scale;
    float h0 = grainHeight(p);
    vec3 g = vec3(grainHeight(p + vec3(E, 0.0, 0.0)), grainHeight(p + vec3(0.0, E, 0.0)), grainHeight(p + vec3(0.0, 0.0, E))) - h0;
    g /= E;
    g -= nWorld * dot(g, nWorld);
    return normalize(nWorld - g * amp * fade);
}

vec3 worldDir(vec3 viewDir) {
    return normalize((G.invView * vec4(viewDir, 0.0)).xyz);
}

vec3 frozenReflection(vec3 P, vec3 n, vec3 V, vec2 bs, vec3 lightColor) {
    vec3 Rv = reflect(-V, n);
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    return mix(skyColor(worldDir(Rv)) * mix(lightColor * 0.3, vec3(1.0), skyVisible), ssr, hit);
}

float crystalSparkle(vec3 world, vec3 nW, vec3 Vw, vec3 Lw, float footprint, float scale) {
    ivec3 c = ivec3(floor(world * scale));
    uint h = hash(uint(c.x) * 73856093u ^ uint(c.y) * 19349663u ^ uint(c.z) * 83492791u);
    if ((h & 7u) > 1u) {
        return 0.0;
    }
    vec3 r = vec3(float((h >> 8) & 255u), float((h >> 16) & 255u), float(h >> 24)) / 255.0 * 2.0 - 1.0;
    vec3 facet = normalize(nW + r * 0.8);
    float s = pow(max(dot(facet, normalize(Lw + Vw)), 0.0), 600.0);
    return s * 6.0 * (1.0 - smoothstep(0.5, 2.0, footprint * scale));
}

float crackAt(vec3 q) {
    ivec3 b = ivec3(floor(q));
    float f1 = 9.0;
    float f2 = 9.0;
    for (int k = 0; k < 27; k++) {
        ivec3 c = b + ivec3(k % 3, (k / 3) % 3, k / 9) - 1;
        uint h = hash(uint(c.x) * 73856093u ^ uint(c.y) * 19349663u ^ uint(c.z) * 83492791u);
        vec3 feature = vec3(c) + vec3(float(h & 1023u), float((h >> 10) & 1023u), float((h >> 20) & 1023u)) / 1023.0;
        float d = length(q - feature);
        if (d < f1) {
            f2 = f1;
            f1 = d;
        } else if (d < f2) {
            f2 = d;
        }
    }
    return 1.0 - smoothstep(0.0, 0.035, f2 - f1);
}

vec3 iceInterior(vec3 entry, vec3 dir, float len, float footprint, out float trans) {
    const int STEPS = 6;
    float stepLen = len / float(STEPS);
    vec3 add = vec3(0.0);
    float T = 1.0;
    float bubbleFade = 1.0 - smoothstep(0.04, 0.12, footprint);
    for (int i = 0; i < STEPS; i++) {
        float s = (float(i) + 0.5) * stepLen;
        vec3 q = entry + dir * s;
        float cloud = vnoise(q * 1.6) * 0.65 + vnoise(q * 4.1 + 5.3) * 0.35;
        float core = smoothstep(0.05, 0.5, s);
        float dens = smoothstep(0.42, 0.85, cloud) * G.freezeB.x * mix(0.3, 1.0, core) * 6.0;
        float a = 1.0 - exp(-dens * stepLen);
        add += T * a * vec3(0.93, 0.96, 1.0);
        vec3 bq = q * vec3(16.0, 6.0, 16.0);
        ivec3 bc = ivec3(floor(bq));
        if (hash3(bc + ivec3(911, 37, 5)) < 0.35 * G.freezeB.y) {
            vec3 centre = vec3(hash3(bc + ivec3(1, 0, 0)), 0.5, hash3(bc + ivec3(0, 0, 1))) * 0.6 + 0.2;
            float r = 0.1 + 0.12 * hash3(bc + ivec3(0, 1, 0));
            float bubble = smoothstep(r, r * 0.35, length((fract(bq) - centre) * vec3(1.0, 0.35, 1.0)));
            add += T * bubble * 0.4 * bubbleFade;
            T *= 1.0 - bubble * 0.25 * bubbleFade;
        }
        if (G.freezeB.z > 0.0 && (i == 1 || i == 4)) {
            float crack = crackAt(q * 1.3) * G.freezeB.z;
            add += T * crack * 0.5;
            T *= 1.0 - crack * 0.3;
        }
        T *= 1.0 - a;
    }
    trans = T;
    return add;
}

vec3 shadeIce(vec2 uv, vec3 n, float fd, vec2 bs) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    float footprint = pixelFootprint(fd);
    vec3 nWorld = worldDir(n);
    vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz;
    vec3 nw = grainNormal(world, nWorld, 1.7, 0.05, footprint);
    n = normalize(mat3(G.view) * nw);
    float thickness = max(thicknessAt(uv), 0.0);
    vec2 offset = n.xy * G.waterA.z * 1.1 * clamp(thickness, 0.0, 2.0) / max(fd, 1.0);
    vec2 ruv = clamp(uv + offset, vec2(0.0), vec2(1.0));
    float path = max(thicknessAt(ruv), 0.0);
    if (linearDepth(texture(sceneDepth, ruv).r) < fd) {
        ruv = uv;
        path = thickness;
    }
    path *= G.waterA.y;
    vec3 lightColor = vanillaLight(bs);
    vec3 Vw = worldDir(V);
    vec3 dir = refract(-Vw, nw, 1.0 / 1.31);
    dir = dot(dir, dir) > 0.0 ? dir : -Vw;
    float trans;
    vec3 inner = iceInterior(world - nw * 0.01, dir, min(path, 3.0), footprint, trans) * lightColor;
    vec3 body = behindAt(ruv) * exp(-vec3(0.30, 0.07, 0.04) * path) * trans + inner;
    vec3 reflection = frozenReflection(P, n, V, bs, lightColor);
    float F = 0.018 + 0.982 * pow(1.0 - clamp(dot(n, V), 0.0, 1.0), 5.0);
    vec3 color = mix(body, reflection, F) + sunSpecular(n, V, footprint, 0.0) * smoothstep(0.5, 0.95, bs.y) * 1.2;
    float frost = smoothstep(0.3, 0.9, nw.y) * (0.5 + 0.5 * vnoise(world * 22.0)) * 0.08;
    return mix(color, vec3(0.9, 0.94, 1.0) * lightColor, frost);
}

vec3 shadeSlush(vec2 uv, vec3 n, float fd, vec2 bs, float f, vec3 waterColor) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    float footprint = pixelFootprint(fd);
    vec3 nWorld = worldDir(n);
    vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz;
    float grain = 7.0 / max(G.freezeB.w, 0.05);
    float lumpy = smoothstep(0.1, 0.7, f);
    vec3 nw = grainNormal(world, nWorld, grain * 0.3, 0.4 * lumpy, footprint);
    nw = grainNormal(world, nw, grain, 0.55 * lumpy, footprint);
    vec3 nv = normalize(mat3(G.view) * nw);
    vec3 lightColor = vanillaLight(bs);
    float tone = vnoise(world * grain * 0.5);
    vec3 albedo = mix(vec3(0.60, 0.68, 0.75), vec3(0.87, 0.92, 0.96), smoothstep(0.25, 0.85, tone));
    albedo = mix(albedo * vec3(0.78, 0.84, 0.9), albedo, f);
    vec3 n2 = nw * nw;
    float face = n2.x * 0.6 + n2.z * 0.8 + n2.y * (nw.y > 0.0 ? 1.0 : 0.5);
    vec3 L = normalize(G.sunDir.xyz);
    float sunWrap = G.sunDir.w > 0.0 ? clamp(dot(nv, L) * 0.5 + 0.5, 0.0, 1.0) : 0.5;
    vec3 lit = albedo * lightColor * face * mix(0.8, 1.1, sunWrap);
    float path = max(thicknessAt(uv), 0.0) * G.waterA.y;
    float opacity = 1.0 - exp(-path * (3.0 + 14.0 * f));
    vec3 behind = behindAt(uv) * vec3(0.70, 0.80, 0.87);
    vec3 mush = mix(behind, lit, opacity);
    float wet = 1.0 - 0.6 * smoothstep(0.5, 1.0, f);
    vec3 reflection = frozenReflection(P, nv, V, bs, lightColor);
    float F = (0.02 + 0.98 * pow(1.0 - clamp(dot(nv, V), 0.0, 1.0), 5.0)) * wet;
    float sunny = smoothstep(0.5, 0.95, bs.y) * G.sunDir.w;
    vec3 spec = sunSpecular(nv, V, footprint, 0.18) * wet * smoothstep(0.5, 0.95, bs.y);
    float sparkle = crystalSparkle(world, nw, worldDir(V), worldDir(L), footprint, grain * 4.0) * sunny * f;
    vec3 slush = mix(mush, reflection, F) + spec + vec3(1.0, 0.98, 0.94) * sparkle;
    return mix(waterColor, slush, smoothstep(0.03, 0.45, f));
}

float vanillaFog(vec3 viewPos) {
    vec3 rel = (G.invView * vec4(viewPos, 1.0)).xyz;
    float spherical = length(rel);
    float cylindrical = max(length(rel.xz), abs(rel.y));
    float env = clamp((spherical - G.fogB.x) / max(G.fogB.y - G.fogB.x, 1e-3), 0.0, 1.0);
    float far = clamp((cylindrical - G.fogB.z) / max(G.fogB.w - G.fogB.z, 1e-3), 0.0, 1.0);
    return max(env, far);
}

vec3 slimeRgb(int argb) {
    return vec3((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF) / 255.0;
}

vec3 slimeTexel(vec2 uv, float texelsPerBlock) {
    ivec2 size = ivec2(slimeTex[0], slimeTex[1]);
    ivec2 t = ivec2(floor(uv * texelsPerBlock));
    t = ((t % size) + size) % size;
    return slimeRgb(slimeTex[4 + t.x + t.y * size.x]);
}

vec3 slimeAlbedo(vec3 world, vec3 nWorld, float footprint) {
    float tpb = float(slimeTex[0]);
    vec3 w = pow(abs(nWorld), vec3(8.0));
    w /= w.x + w.y + w.z;
    vec3 c = w.y * slimeTexel(vec2(world.x, world.z), tpb)
           + w.x * slimeTexel(vec2(world.z, -world.y), tpb)
           + w.z * slimeTexel(vec2(world.x, -world.y), tpb);
    float detail = 1.0 - smoothstep(0.5, 1.5, footprint * tpb);
    return mix(slimeRgb(slimeTex[2]), c, detail);
}

vec3 shadeSlime(vec2 uv, vec3 n, float fd, vec2 bs) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    vec3 nWorld = normalize(mat3(G.invView) * n);
    vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz - nWorld * 0.01;
    vec3 albedo = slimeAlbedo(world, nWorld, pixelFootprint(fd));
    vec3 n2 = nWorld * nWorld;
    float face = n2.x * 0.6 + n2.z * 0.8 + n2.y * (nWorld.y > 0.0 ? 1.0 : 0.5);
    vec3 lit = min(albedo * face * vanillaLight(bs) * G.matD.y, vec3(1.0));
    float path = max(thicknessAt(uv), 0.0) * G.waterA.y;
    float opacity = mix(G.matD.w, 1.0, 1.0 - exp(-path * 3.0));
    vec3 behind = behindAt(uv) * mix(vec3(1.0), albedo * 1.3, 0.75);
    return mix(behind, lit, opacity);
}

vec3 gelScene(vec2 uv) {
    return behindAt(uv);
}

float gelSceneDist(vec2 uv) {
    return linearDepth(texture(sceneDepth, uv).r);
}

vec3 gelReflection(vec3 P, vec3 n, vec3 R, float sky) {
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, R, hit);
    vec3 Rw = (G.invView * vec4(R, 0.0)).xyz;
    vec3 env = skyColor(Rw) * mix(0.08, 1.0, smoothstep(0.0, 0.7, sky));
    return mix(env, ssr, hit);
}

#include "gel_shade.glsl"

vec3 shadeSlimeGel(vec2 uv, vec3 n, float fd, vec2 bs, float sunShadow) {
    Gel gel;
    gel.absorb = gCustomSet ? gCustomAbsorb : G.absorb.rgb;
    gel.scatter = gCustomSet ? gCustomScatter : G.scatter.rgb;
    gel.density = G.scatter.w;
    gel.haze = G.matE.x;
    gel.refraction = G.waterA.z;
    gel.sheen = gel.scatter / max(max(gel.scatter.r, gel.scatter.g), max(gel.scatter.b, 1e-3));
    gel.glow = G.matE.y;
    gel.bubbles = G.matE.z;
    gel.gloss = G.matE.w;
    vec3 P = viewPosAt(uv, fd);
    float thickness = max(thicknessAt(uv), 0.0) * G.waterA.y;
    return gelShade(gel, uv, P, n, thickness, vanillaLight(bs) * G.matD.y, bs.y, (1.0 - sunShadow) * smoothstep(0.5, 0.95, bs.y));
}

float foamLace(vec2 p, float coverage, float footprint) {
    float size = max(G.shadeB.w, 1e-3);
    vec2 q = p / size;
    ivec2 cell = ivec2(floor(q));
    float f1 = 9.0;
    float f2 = 9.0;
    for (int k = 0; k < 9; k++) {
        ivec2 c = cell + ivec2(k % 3 - 1, k / 3 - 1);
        uint s = hash(uint(c.x) * 73856093u ^ uint(c.y) * 19349663u);
        vec2 feature = vec2(c) + 0.1 + 0.8 * vec2(rand(s), rand(s));
        float d = length(q - feature);
        if (d < f1) {
            f2 = f1;
            f1 = d;
        } else if (d < f2) {
            f2 = d;
        }
    }
    float wall = 1.0 - smoothstep(0.0, 0.06 + 0.6 * coverage, f2 - f1);
    float detail = smoothstep(0.7, 2.5, size / max(footprint, 1e-5));
    return mix(0.55, wall, detail);
}

float ultraCaustic(vec3 world) {
    if (G.ultraC.w < 0.5 || G.ultraA.z <= 0.0) {
        return 1.0;
    }
    float tpb = G.ultraB.w;
    int size = int(G.ultraC.y + 0.5);
    float expected = max(G.ultraC.x, 1e-3);
    vec2 t = world.xz * tpb - 0.5;
    ivec2 b = ivec2(floor(t));
    vec2 f = t - vec2(b);
    float sum = 0.0;
    for (int k = 0; k < 4; k++) {
        ivec2 o = ivec2(k & 1, k >> 1);
        ivec2 c = ((b + o) % size + size) % size;
        int i = (c.x + c.y * size) * 2;
        uint v = causticMap[i];
        uint hb = causticMap[i + 1];
        float factor = 1.0;
        if (hb != 0u && abs(uintBitsToFloat(hb) - 1024.0 - world.y) < 0.6) {
            float wet = float(v & 0x3FFFFFu);
            float dry = float(v >> 22) * 32.0;
            if (dry < 0.5 * expected) {
                factor = wet / expected;
            }
        }
        float w = (o.x == 1 ? f.x : 1.0 - f.x) * (o.y == 1 ? f.y : 1.0 - f.y);
        sum += w * factor;
    }
    float sun = G.sunDir.w;
    return max(mix(1.0, sum, clamp(G.ultraA.z, 0.0, 2.0) * sun), 0.0);
}

vec2 ultraUv(vec3 viewPos) {
    vec4 c = G.proj * vec4(viewPos, 1.0);
    return c.xy / c.w * 0.5 + 0.5;
}

vec3 underwaterMirror(vec3 P, vec3 V, vec3 n, vec3 deep) {
    vec3 R = reflect(-V, n);
    vec2 ruv = ultraUv(P + R * 3.0);
    vec2 edge = min(ruv, 1.0 - ruv);
    float onScreen = (P + R * 3.0).z < -0.05 ? smoothstep(0.0, 0.08, min(edge.x, edge.y)) : 0.0;
    vec3 seen = behindAt(clamp(ruv, vec2(0.001), vec2(0.999)));
    return mix(deep, mix(seen, deep, 0.35), onScreen);
}

vec2 ultraWakeSlope(vec3 rel, float footprint, out float foam) {
    foam = 0.0;
    vec2 slope = vec2(0.0);
    float h = G.domainOrigin.w;
    vec3 p = (rel - G.domainOrigin.xyz) / h;
    float t = G.simB.z;
    for (int e = 0; e < numEntities(); e++) {
        if (entIsPump(e) || entIsDrain(e) || entIsBody(e) || entIsExtra(e) || entIsPiston(e) || entIsCapsule(e)) {
            continue;
        }
        vec3 lo = entMin(e);
        vec3 hi = entMax(e);
        float reach = 0.35 / h;
        if (p.y < lo.y - reach || p.y > hi.y + reach) {
            continue;
        }
        vec2 near = clamp(p.xz, lo.xz, hi.xz);
        vec2 away = (p.xz - near) * h;
        float d = length(away);
        if (d > 4.0) {
            continue;
        }
        vec3 vel = entVel(e) * h;
        float speed = length(vel.xz);
        float amp = clamp(0.08 + speed / 3.0 + abs(vel.y) / 4.0, 0.0, 1.2);
        vec2 radial = d > 1e-4 ? away / d : vec2(0.0);
        float kRing = 6.2831853 / 0.3;
        float wRing = sqrt(9.81 * kRing + 7.28e-5 * kRing * kRing * kRing);
        float lambdaFade = smoothstep(1.8, 4.0, 0.3 / max(footprint, 1e-5));
        float ring = exp(-d / 1.1) * smoothstep(0.0, 0.06, d) * lambdaFade;
        slope += radial * (0.16 * amp * ring * cos(kRing * d - wRing * t));
        foam += amp * smoothstep(0.3, 1.2, speed + abs(vel.y)) * exp(-d / 0.1) * 0.9;
        if (speed > 0.4) {
            vec2 dir = vel.xz / speed;
            vec2 centre = 0.5 * (lo.xz + hi.xz) * h;
            vec2 q = p.xz * h - centre;
            float along = -dot(q, dir);
            float side = dot(q, vec2(-dir.y, dir.x));
            if (along > 0.0) {
                float arm = exp(-pow((abs(side) - 0.354 * along) / (0.08 + 0.05 * along), 2.0)) * exp(-along / 5.0);
                float kWake = 9.81 / max(speed * speed, 0.1);
                kWake = clamp(kWake, 6.0, 40.0);
                vec2 armNormal = normalize(vec2(-dir.y, dir.x) * sign(side) - dir * 0.354);
                float fadeW = smoothstep(1.8, 4.0, 6.2831853 / kWake / max(footprint, 1e-5));
                slope += armNormal * (0.12 * min(speed / 2.0, 1.0) * arm * fadeW * cos(kWake * along));
                foam += 0.35 * arm * smoothstep(1.5, 4.0, speed) * exp(-along / 1.5);
            }
        }
    }
    return slope;
}

float gwHash(vec2 c) {
    return float(hash(uint(int(c.x)) * 73856093u ^ uint(int(c.y)) * 19349663u)) * (1.0 / 4294967295.0);
}

vec3 gwNoised(vec2 x) {
    vec2 i = floor(x);
    vec2 f = x - i;
    vec2 u = f * f * (3.0 - 2.0 * f);
    vec2 du = 6.0 * f * (1.0 - f);
    float a = gwHash(i);
    float b = gwHash(i + vec2(1.0, 0.0));
    float c = gwHash(i + vec2(0.0, 1.0));
    float d = gwHash(i + vec2(1.0, 1.0));
    float k = a - b - c + d;
    return vec3(a + (b - a) * u.x + (c - a) * u.y + k * u.x * u.y, du * (vec2(b - a, c - a) + k * u.yx));
}

vec2 gwLayer(vec2 p, vec2 pan, float t, float footprint) {
    vec2 g = vec2(0.0);
    float freq = 1.0;
    float amp = 1.0;
    for (int o = 0; o < 4; o++) {
        float fade = smoothstep(1.5, 4.0, 1.0 / (freq * max(footprint, 1e-5)));
        if (fade <= 0.0) {
            break;
        }
        g += amp * fade * gwNoised(p * freq + pan * t * (1.0 + 0.35 * float(o)) + float(o) * 17.31).yz;
        freq *= 2.03;
        amp *= 0.55;
    }
    return g;
}

vec2 gwSlope(vec2 xy, vec2 flow, float t, float footprint) {
    vec2 a = gwLayer(xy * 1.7, normalize(vec2(0.6, 0.8)) * 0.55 + flow, t, footprint / 1.7);
    vec2 b = gwLayer(mat2(0.8, -0.6, 0.6, 0.8) * xy * 3.3, normalize(vec2(-0.7, 0.4)) * 0.8 + flow * 1.6, t, footprint / 3.3);
    return (a * 0.6 + b * 0.4) * 0.11 * max(G.ultraD.z, 0.0);
}

float gwCellEdge(vec2 p, float t) {
    vec2 cell = floor(p);
    float f1 = 9.0;
    float f2 = 9.0;
    for (int k = 0; k < 9; k++) {
        vec2 c = cell + vec2(float(k % 3 - 1), float(k / 3 - 1));
        float h = gwHash(c);
        float h2 = gwHash(c + 31.7);
        vec2 feature = c + 0.5 + 0.38 * vec2(sin(t * 0.9 + 6.2831853 * h), cos(t * 0.75 + 6.2831853 * h2));
        float d = length(p - feature);
        if (d < f1) {
            f2 = f1;
            f1 = d;
        } else if (d < f2) {
            f2 = d;
        }
    }
    return f2 - f1;
}

float gwCaustic(vec2 xz, float t, float footprint) {
    float a = smoothstep(0.16, 0.0, gwCellEdge(xz * 1.6, t));
    float b = smoothstep(0.13, 0.0, gwCellEdge(mat2(0.6, -0.8, 0.8, 0.6) * xz * 2.4 + 7.0, t * 1.2));
    float detail = 1.0 - smoothstep(0.08, 0.3, footprint * 2.4);
    return (a * 0.7 + b * 0.5) * detail;
}

vec3 gwSky(vec3 d) {
    float day = style2Day();
    vec3 zenith = G.skyColor.rgb;
    vec3 horizon = mix(G.fogColor.rgb, vec3(0.88, 0.94, 1.0), 0.6) * (0.08 + 0.92 * day);
    vec3 c = mix(horizon, zenith, smoothstep(-0.02, 0.6, d.y));
    vec3 sunW = normalize(mat3(G.invView) * G.sunDir.xyz);
    float s = max(dot(normalize(d), sunW), 0.0);
    c += vec3(1.0, 0.94, 0.82) * (0.2 * pow(s, 10.0) + 0.6 * pow(s, 150.0)) * G.sunDir.w;
    return mix(horizon * vec3(0.5, 0.55, 0.5), c, smoothstep(-0.25, 0.0, d.y));
}

vec3 shadeGameWater(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, vec2 bs) {
    vec3 rel = (G.invView * vec4(P, 1.0)).xyz;
    vec3 world = G.misc.yzw + rel;
    float t = G.simB.z;
    vec3 nW = normalize(mat3(G.invView) * n);
    float top = smoothstep(0.45, 0.85, abs(nW.y));
    float stretched = footprint / max(abs(dot(n, V)), 0.05);

    vec2 sTop = gwSlope(world.xz, vec2(0.0), t, stretched);
    vec3 side = normalize(cross(vec3(0.0, 1.0, 0.0), nW) + vec3(1e-4, 0.0, 0.0));
    vec2 sideXY = vec2(dot(world, side) * 1.3, world.y * 0.45);
    vec2 sSide = gwSlope(sideXY, vec2(0.0, 2.2), t, stretched);
    vec3 detailW = normalize(nW - vec3(sTop.x, 0.0, sTop.y) * top - (side * sSide.x + vec3(0.0, sSide.y, 0.0)) * (1.0 - top) * 1.3);
    vec3 nd = normalize(mat3(G.view) * detailW);
    if (dot(nd, V) > 0.03) {
        n = nd;
        nW = detailW;
    }
    float gwVertical = ultraVertical(normalize(mat3(G.invView) * n));
    float gwSheetFoam = 0.0;
    if (gwVertical > 0.01) {
        vec3 sheetN = ultraSheetNormal(normalize(mat3(G.invView) * n));
        float flowing = 1.0 - smoothstep(0.3, 0.75, thicknessAt(uv) * abs(dot(V, normalize(mat3(G.view) * sheetN))));
        vec3 sn = ultraSheetDetail(sheetN, world, 0.9, flowing, t, stretched, gwSheetFoam);
        gwSheetFoam *= gwVertical;
        vec3 blended = normalize(mat3(G.view) * normalize(mix(normalize(mat3(G.invView) * n), sn, gwVertical)));
        if (dot(blended, V) > 0.02) {
            n = blended;
            nW = normalize(mat3(G.invView) * n);
        }
    }
    float NoV = clamp(dot(n, V), 0.0, 1.0);

    float sceneDist = linearDepth(texture(sceneDepth, uv).r);
    float depthStraight = max(sceneDist - fd, 0.0);
    vec2 bend = n.xy * 0.045 * G.waterA.z / 0.15 * smoothstep(0.0, 0.6, depthStraight);
    vec2 ruv = clamp(uv + bend, vec2(0.0), vec2(1.0));
    float refrDist = linearDepth(texture(sceneDepth, ruv).r);
    if (refrDist < fd + 0.02 || !readable(ruv)) {
        ruv = uv;
        refrDist = sceneDist;
    }
    float depth = clamp(refrDist - fd, 0.0, 96.0);
    vec3 behind = behindAt(ruv);

    vec3 light = vanillaLight(bs);
    float sunLit = smoothstep(0.5, 0.95, bs.y) * G.sunDir.w;
    float tint = clamp(G.ultraD.x, 0.0, 3.0);

    vec3 floorWorld = G.misc.yzw + (G.invView * vec4(viewPosAt(ruv, refrDist), 1.0)).xyz;
    float caustic = gwCaustic(floorWorld.xz, t, pixelFootprint(refrDist)) * sunLit * smoothstep(0.08, 0.6, depth) * exp(-0.25 * depth)
        * clamp(G.ultraA.z / 0.6, 0.0, 3.0);
    behind *= 1.0 + caustic * 1.4;

    vec3 absorb = vec3(0.42, 0.085, 0.045) * tint;
    vec3 deepColor = vec3(0.012, 0.22, 0.36) * light * (0.35 + 0.65 * style2Day()) * gSeaRatio;
    float murk = 1.0 - exp(-0.45 * tint * depth);
    vec3 body = mix(behind * exp(-absorb * depth), deepColor, murk);
    body = mix(body, body * vec3(0.9, 1.0, 1.02), smoothstep(0.0, 0.05, depth));

    vec3 Rv = reflect(-V, n);
    vec3 Rw = (G.invView * vec4(Rv, 0.0)).xyz;
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    vec3 sky = gwSky(Rw) * skyVisible + light * 0.05 * (1.0 - skyVisible);
    vec3 reflection = mix(sky, ssr, hit);
    float F = 0.02 + 0.98 * pow(1.0 - NoV, 5.0);
    F *= smoothstep(0.0, 0.04, depthStraight + 0.02);
    vec3 color = mix(body, reflection, F);

    vec3 L = normalize(G.sunDir.xyz);
    if (G.sunDir.w > 0.0 && dot(n, L) > 0.0) {
        vec3 H = normalize(L + V);
        float NoH = max(dot(n, H), 0.0);
        float FH = 0.02 + 0.98 * pow(1.0 - max(dot(V, H), 0.0), 5.0);
        float sharp = style2Lobe(0.06 + footprint * 0.2, NoH, FH, max(NoV, 0.05));
        float soft = style2Lobe(0.25 + footprint * 0.2, NoH, FH, max(NoV, 0.05));
        color += vec3(1.0, 0.95, 0.86) * (min(sharp, 80.0) * 0.55 + min(soft, 5.0) * 0.3) * sunLit;
    }
    if (gwSheetFoam > 0.01) {
        color = mix(color, light * vec3(0.78, 0.82, 0.85) * clamp(G.ultraE.x, 0.0, 1.5), gwSheetFoam * 0.8);
    }
    return color;
}

vec3 shadeFallSheet(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, vec2 bs) {
    float t = gSheetT;
    vec3 rel = (G.invView * vec4(P, 1.0)).xyz;
    vec3 world = G.misc.yzw + rel;
    n = dot(n, V) < 0.0 ? -n : n;
    vec3 nW = normalize(mat3(G.invView) * n);
    float foam;
    vec3 detail = ultraSheetDetail(nW, world, 9.8 * t * t, 1.0, G.simB.z, footprint, foam);
    vec3 nd = normalize(mat3(G.view) * detail);
    if (dot(nd, V) > 0.03) {
        n = nd;
    }
    float NoV = clamp(dot(n, V), 0.0, 1.0);
    float thick = 0.12 / (1.0 + 3.0 * t);

    vec2 ruv = clamp(uv + n.xy * 0.02 * G.waterA.z / 0.15, vec2(0.0), vec2(1.0));
    if (linearDepth(texture(sceneDepth, ruv).r) < fd || !readable(ruv)) {
        ruv = uv;
    }
    vec3 absorb = mix(ULTRA_ABSORB, vec3(0.9, 0.3, 0.06), clamp(G.ultraD.x, 0.0, 3.0));
    vec3 light = vanillaLight(bs);
    vec3 through = behindAt(ruv) * exp(-absorb * thick * 4.0) + vec3(0.01, 0.05, 0.08) * light * clamp(G.ultraD.x, 0.0, 3.0) * 0.5;

    vec3 Rv = reflect(-V, n);
    vec3 Rw = (G.invView * vec4(Rv, 0.0)).xyz;
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    vec3 reflection = mix(gwSky(Rw) * skyVisible + light * 0.05 * (1.0 - skyVisible), ssr, hit);
    float F = ultraFresnel(NoV, 1.0 / ULTRA_ETA);
    vec3 color = mix(through, reflection, F);

    vec3 L = normalize(G.sunDir.xyz);
    float sunLit = smoothstep(0.5, 0.95, bs.y) * G.sunDir.w;
    if (G.sunDir.w > 0.0 && dot(n, L) > 0.0) {
        vec3 H = normalize(L + V);
        float NoH = max(dot(n, H), 0.0);
        float FH = 0.02 + 0.98 * pow(1.0 - max(dot(V, H), 0.0), 5.0);
        float sharp = style2Lobe(0.07 + footprint * 0.2, NoH, FH, max(NoV, 0.05));
        float soft = style2Lobe(0.28 + footprint * 0.2, NoH, FH, max(NoV, 0.05));
        color += vec3(1.0, 0.95, 0.86) * (min(sharp, 60.0) * 0.5 + min(soft, 4.0) * 0.3) * sunLit;
    }
    if (foam > 0.01) {
        color = mix(color, light * vec3(0.8, 0.84, 0.87) * clamp(G.ultraE.x, 0.0, 1.5), foam * 0.75);
    }
    return color;
}

vec3 shadeUltraWater(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, float thickness, float vertical, vec2 bs) {
    vec4 rt = tracedAt();
    if (rt.a > 0.5) {
        return rt.rgb;
    }
    return shadeGameWater(uv, P, V, n, fd, footprint, bs);
}

vec3 shadeUltraPhysical(vec2 uv, vec3 P, vec3 V, vec3 n, float fd, float footprint, float thickness, float vertical, vec2 bs) {
    vec3 rel = (G.invView * vec4(P, 1.0)).xyz;
    vec3 world = G.misc.yzw + rel;
    vec3 nW = normalize(mat3(G.invView) * n);
    float stretched = footprint / max(abs(dot(n, V)), 0.02);
    float onWater = smoothstep(0.015, 0.2, vertical);
    float wakeFoam;
    vec2 slope = ultraRippleSlope(world.xz, G.simB.z, stretched) * onWater + ultraWakeSlope(rel, stretched, wakeFoam) * smoothstep(0.005, 0.05, vertical);
    vec3 rippled = ultraRippled(nW, slope);
    vec3 nr = normalize(mat3(G.view) * rippled);
    if (dot(nr, V) > 0.02) {
        n = nr;
    }
    float NoV = dot(n, V);
    if (NoV < 0.06) {
        n = normalize(n + V * (0.06 - NoV));
        NoV = dot(n, V);
    }

    float travel = clamp(thickness, 0.0, 3.0);
    vec3 straightEnd = P - V * travel;
    vec2 straightUv = ultraUv(straightEnd);
    vec3 etas = mix(vec3(ULTRA_ETA), ULTRA_ETA_RGB, clamp(G.ultraB.x, 0.0, 8.0));
    vec3 under;
    vec2 centreUv = uv;
    for (int c = 0; c < 3; c++) {
        vec3 T = refract(-V, n, 1.0 / etas[c]);
        vec2 ruv = uv + (ultraUv(P + T * travel) - straightUv) * G.waterA.z / 0.15;
        ruv = clamp(ruv, vec2(0.0), vec2(1.0));
        float keep = smoothstep(0.0, 0.4, linearDepth(texture(sceneDepth, ruv).r) - fd) * smoothstep(0.0, 0.04, thicknessAt(ruv));
        ruv = mix(uv, ruv, keep);
        if (c == 1) {
            centreUv = ruv;
        }
        under[c] = behindAt(ruv)[c];
    }
    float refrDist = linearDepth(texture(sceneDepth, centreUv).r);
    float path = clamp(thicknessAt(centreUv), 0.0, max(refrDist - fd, 0.0)) * G.waterA.y;

    vec3 floorView = viewPosAt(centreUv, refrDist);
    vec3 floorWorld = G.misc.yzw + (G.invView * vec4(floorView, 1.0)).xyz;
    float lit = smoothstep(0.5, 0.95, bs.y) * smoothstep(0.08, 0.45, vertical);
    under *= mix(1.0, ultraCaustic(floorWorld), lit);
    float wet = G.shadeB.y * smoothstep(0.0, 0.03, path);
    under = pow(max(under, vec3(0.0)), vec3(1.0 + wet)) * (1.0 - 0.15 * wet);
    vec3 sigma = ultraExtinction();
    float down = clamp(vertical, 0.0, 64.0);
    vec3 transmitted = under * exp(-sigma * (path + down));
    vec3 lightColor = vanillaLight(bs);
    vec3 albedo = (sigma - ULTRA_ABSORB) / sigma;
    vec3 inscatter = albedo * 0.35 * lightColor * (0.55 + 0.45 * style2Day()) * (1.0 - exp(-sigma * path * 2.0));
    vec3 water = transmitted + inscatter * gSeaRatio;
    if (G.compat.w > 0.0) {
        water = mix(water, vec3(0.05, 0.35, 0.45) * lightColor, G.compat.w);
    }

    vec3 Rv = reflect(-V, n);
    vec3 Rw = (G.invView * vec4(Rv, 0.0)).xyz;
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    vec3 sky = style2Sky(Rw) * skyVisible + max(vec3(0.015, 0.02, 0.025), lightColor * 0.05) * (1.0 - skyVisible);
    vec3 reflection = mix(sky, ssr, hit);
    float body = smoothstep(0.0, 0.03, thickness) * mix(0.4, 1.0, smoothstep(0.03, 0.5, thickness * max(NoV, 0.1)));
    float F = ultraFresnel(NoV, 1.0 / ULTRA_ETA) * body;
    vec3 color = mix(water, reflection, F);

    vec3 L = normalize(G.sunDir.xyz);
    if (dot(n, L) > 0.0 && G.sunDir.w > 0.0) {
        vec3 H = normalize(L + V);
        float NoH = max(dot(n, H), 0.0);
        float FH = ultraFresnel(max(dot(V, H), 0.0), 1.0 / ULTRA_ETA);
        float spread = footprint * 0.3 + length(slope) * 0.15;
        float sharp = style2Lobe(0.07 + spread, NoH, FH, NoV);
        float soft = style2Lobe(0.3 + spread, NoH, FH, NoV);
        color += vec3(1.0, 0.95, 0.86) * (min(sharp, 120.0) * 0.5 + min(soft, 6.0) * 0.3) * G.sunDir.w * lit * body;
    }

    float churn = clamp(wakeFoam, 0.0, 0.85);
    if (churn > 0.01) {
        float lace = foamLace(world.xz * 1.3 + vec2(0.0, G.simB.z * 0.2), churn, footprint * 1.3);
        color = mix(color, vec3(0.92, 0.95, 0.97) * lightColor, churn * mix(0.5, 1.0, lace));
    }
    return color;
}

vec3 shadeCustomClear(vec2 uv, vec3 n, float fd, float sceneDist, vec2 bs) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    float footprint = pixelFootprint(fd);
    float thickness = clamp(thicknessAt(uv), 0.0, max(sceneDist - fd, 0.0));
    float stretched = footprint / max(abs(dot(n, V)), 0.02);
    vec3 wrinkled = rippleNormal(n, P, stretched);
    n = normalize(mix(n, wrinkled, smoothstep(0.0, 0.15, dot(wrinkled, V))));
    vec2 offset = n.xy * G.waterA.z * clamp(thickness, 0.0, 2.0) / max(fd, 1.0);
    vec2 ruv = clamp(uv + offset, vec2(0.0), vec2(1.0));
    float refrDist = linearDepth(texture(sceneDepth, ruv).r);
    float path = clamp(thicknessAt(ruv), 0.0, max(refrDist - fd, 0.0));
    if (refrDist < fd) {
        ruv = uv;
        path = thickness;
    }
    path *= G.waterA.y;
    vec3 lightColor = vanillaLight(bs);
    vec3 body = behindAt(ruv) * exp(-gCustomAbsorb * path) + gCustomScatter * lightColor * (1.0 - exp(-G.scatter.w * path));
    vec3 Rv = reflect(-V, n);
    vec3 Rw = (G.invView * vec4(Rv, 0.0)).xyz;
    float hit;
    vec3 ssr = traceReflection(P + n * 0.05, Rv, hit);
    float skyVisible = smoothstep(0.0, 0.7, bs.y);
    vec3 reflection = mix(skyColor(Rw) * mix(lightColor * 0.3, vec3(1.0), skyVisible), ssr, hit);
    float f0 = clamp(G.liquidA.z, 0.0, 1.0);
    float F = f0 + (1.0 - f0) * pow(1.0 - clamp(dot(n, V), 0.0, 1.0), 5.0);
    vec3 metal = mix(vec3(1.0), gCustomColor / max(max(gCustomColor.r, gCustomColor.g), max(gCustomColor.b, 0.05)), smoothstep(0.1, 0.6, f0));
    vec3 color = mix(body, reflection * metal, F);
    color += gCustomColor * G.liquidA.y * (0.35 + 0.65 * (1.0 - exp(-2.0 * path)));
    return color + sunSpecular(n, V, footprint, 0.0) * metal * smoothstep(0.5, 0.95, bs.y);
}

vec3 shadeSurfaceFromBelow(
vec2 uv, vec3 n, float fd, vec3 deep) {
    vec3 P = viewPosAt(uv, fd);
    vec3 V = normalize(-P);
    n = dot(n, V) < 0.0 ? -n : n;
    vec3 wrinkled = rippleNormal(n, P, pixelFootprint(fd));
    n = normalize(mix(n, wrinkled, smoothstep(0.0, 0.15, dot(wrinkled, V))));
    float cosI = clamp(dot(n, V), 0.0, 1.0);
    const float ETA = 1.333;
    float sinT2 = ETA * ETA * (1.0 - cosI * cosI);
    float F;
    if (G.compat.y > 0.5) {
        if (sinT2 >= 1.0) {
            return underwaterMirror(P, V, n, deep * 1.4);
        }
        F = 0.02 + 0.98 * pow(1.0 - sqrt(1.0 - sinT2), 5.0);
    } else {
        F = (0.02 + 0.98 * pow(1.0 - cosI, 5.0)) * 0.25;
    }
    vec2 ruv = clamp(uv - n.xy * G.waterA.z * 0.6, vec2(0.0), vec2(1.0));
    vec3 above = behindAt(ruv);
    return mix(above, G.compat.y > 0.5 ? underwaterMirror(P, V, n, deep * 1.4) : deep * 1.4, F);
}

vec3 shadePixel(vec2 uv) {
    vec4 g = texture(gbuffer, uv);
    float fd = g.w;
    vec4 matSample = texture(materialTex, uv);
    float matId = matSample.r;
    vec2 surfaceLight = matSample.gb;
    bool lavaPass = abs(pc.filterMat - 2.0) < 0.5;
    bool customPass = pc.filterMat > 9.5;
    bool slimePass = pc.filterMat > 2.5 && !customPass;
    bool surfaceOnly = lavaPass || slimePass || customPass;
    vec4 foam = slimePass || !readable(uv) ? vec4(0.0) : texture(foamTex, uv);
    float sceneDev = texture(sceneDepth, uv).r;
    float sceneDist = linearDepth(sceneDev);
    bool hasFluid = fd > 0.0 && fd < sceneDist;
    bool underwater = viewState.x > 0.5 && !slimePass && !customPass;
    bool matTagged = matId >= -0.5;
    if (hasFluid && matTagged) {
        if (abs(matId - pc.filterMat) > 0.25) {
            discard;
        }
    } else if (surfaceOnly && !((slimePass || customPass) && G.matD.x > 0.5) && !(customPass && foam.a > 1e-3)) {
        discard;
    }
    if (!surfaceOnly) {
        bool seaPixel = matSample.a > 1.5;
        if (hasFluid && matTagged ? seaPixel != (pc.sea > 0.5) : pc.background < 0.5) {
            discard;
        }
    }
    if (slimePass) {
        vec3 slime = behindAt(uv);
        float slimeDepth = sceneDev;
        if (hasFluid && matTagged) {
            slime = G.matC.w > 0.5 ? shadeSlimeGel(uv, g.xyz, fd, surfaceLight, matSample.a)
                : shadeSlime(uv, g.xyz, fd, surfaceLight) * (1.0 - matSample.a);
            vec4 clip = G.proj * vec4(viewPosAt(uv, fd), 1.0);
            slimeDepth = clip.z / clip.w;
        }
        if (G.matD.x > 0.5) {
            vec3 insideTint = G.matC.w > 0.5 ? G.scatter.rgb / max(max(G.scatter.r, G.scatter.g), max(G.scatter.b, 1e-3)) * 0.6 : slimeRgb(slimeTex[2]);
            vec3 inside = insideTint * 0.55 * clamp(G.skyColor.w / 0.85, 0.2, 1.0) * G.matD.y;
            slime = mix(slime, inside, G.matD.z);
        }
        gDepth = slimeDepth;
        return slime;
    }
    if (customPass) {
        vec3 liquid = behindAt(uv);
        float liquidDepth = sceneDev;
        setCustomColor(G.misc.yzw + (hasFluid && matTagged ? (G.invView * vec4(viewPosAt(uv, fd), 1.0)).xyz : vec3(0.0)));
        if (hasFluid && matTagged) {
            int look = int(G.liquidA.x + 0.5);
            liquid = look == 2 ? shadeAboveLava(uv, g.xyz, fd, G.skyColor.w)
                : look == 1 ? shadeSlimeGel(uv, g.xyz, fd, surfaceLight, matSample.a)
                : shadeCustomClear(uv, g.xyz, fd, sceneDist, surfaceLight);
            vec4 clip = G.proj * vec4(viewPosAt(uv, fd), 1.0);
            liquidDepth = clip.z / clip.w;
        }
        if (foam.a > 1e-4) {
            float coverage = min(1.0 - exp(-foam.a * G.foamA.y), 0.9);
            vec3 foamColor = mix(foam.rgb / foam.a, gCustomColor, 0.25);
            liquid = mix(liquid, foamColor * vanillaLight(hasFluid && matTagged ? surfaceLight : vec2(0.0, 1.0)), coverage);
        }
        if (G.matD.x > 0.5) {
            setCustomColor(G.misc.yzw);
            vec3 inside = gCustomColor * (0.55 * clamp(G.skyColor.w / 0.85, 0.2, 1.0) + 0.3 * G.liquidA.y);
            liquid = mix(liquid, inside, mix(0.35, 0.95, G.matD.w));
        }
        gDepth = liquidDepth;
        return liquid;
    }
    bool vanillaLavaFog = lavaPass && G.killInfo.w > 0.0;
    if (vanillaLavaFog) {
        if (!hasFluid) {
            discard;
        }
        vec3 lavaColor = underwater ? G.scatter.rgb * (1.2 + G.skyColor.w) * 1.35 : shadeAboveLava(uv, g.xyz, fd, G.skyColor.w);
        float dist = length(viewPosAt(uv, fd));
        float f = clamp((dist - G.killInfo.z) / max(G.killInfo.w - G.killInfo.z, 1e-3), 0.0, 1.0);
        vec4 clip = G.proj * vec4(viewPosAt(uv, fd), 1.0);
        gDepth = clip.z / clip.w;
        return mix(lavaColor, G.fogColor.rgb, f);
    }
    if (!hasFluid && foam.a < 1e-3 && !underwater) {
        discard;
    }
    float ambient = G.skyColor.w;
    vec3 color = behindAt(uv);
    float outDepth = sceneDev;
    gUltra = !lavaPass && pc.sea < 0.5 && hasFluid && matTagged && matId > 0.1 && matId < 0.5;
    gSheetT = gUltra && matSample.a < -0.01 ? -matSample.a - 0.05 : -1.0;
    if (underwater && !lavaPass && pc.sea < 0.5 && G.ultraA.w > 0.5) {
        vec3 lightColor = vanillaLight(hasFluid && matTagged ? surfaceLight : vec2(0.0, 1.0));
        vec3 sigma = ultraExtinction();
        vec3 albedo = (sigma - ULTRA_ABSORB) / sigma;
        vec3 deep = albedo * 0.35 * lightColor * (0.25 + 0.75 * style2Day()) + vec3(0.002, 0.008, 0.012) * lightColor;
        float visible = min(sceneDist, 256.0);
        if (hasFluid) {
            vec3 P = viewPosAt(uv, fd);
            vec3 V = normalize(-P);
            vec3 n = g.xyz;
            n = dot(n, V) < 0.0 ? -n : n;
            vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz;
            vec3 nW = ultraRippled(normalize(mat3(G.invView) * n) * vec3(1.0, -1.0, 1.0), ultraRippleSlope(world.xz, G.simB.z, pixelFootprint(fd)));
            n = normalize(mat3(G.view) * (nW * vec3(1.0, -1.0, 1.0)));
            float F = ultraFresnel(max(dot(n, V), 0.0), ULTRA_ETA);
            vec3 T = refract(-V, n, ULTRA_ETA);
            vec2 ruv = clamp(uv + (ultraUv(P + T * 2.0) - ultraUv(P - V * 2.0)) * 0.5, vec2(0.0), vec2(1.0));
            color = mix(behindAt(ruv), underwaterMirror(P, V, n, deep * 1.2), F);
            visible = fd;
            vec4 clip = G.proj * vec4(P, 1.0);
            outDepth = clip.z / clip.w;
        } else {
            vec3 floorWorld = G.misc.yzw + (G.invView * vec4(viewPosAt(uv, sceneDist), 1.0)).xyz;
            color *= ultraCaustic(floorWorld);
        }
        color = color * exp(-sigma * visible * 4.0 * G.misc.x) + deep * (1.0 - exp(-sigma * visible * 4.0 * G.misc.x));
        if (foam.a > 1e-4) {
            float coverage = min(1.0 - exp(-foam.a * G.foamA.y), 0.9);
            color = mix(color, foam.rgb / foam.a * lightColor, coverage);
        }
        gDepth = outDepth;
        return color;
    }
    bool seaSurface = hasFluid && matTagged && matSample.a > 1.5;
    gSeaRough = seaSurface ? clamp(fract(matSample.a), 0.0, 0.9) : 0.0;
    float whitecap = seaSurface ? floor(matSample.a - 2.0 + 0.01) / 7.0 : 0.0;
    seaLook(underwater || !hasFluid ? vec3(0.0) : (G.invView * vec4(viewPosAt(uv, fd), 1.0)).xyz);

    if (underwater) {
        vec3 deep = lavaPass ? G.scatter.rgb * (1.2 + ambient)
            : style2() ? STYLE2_BELOW * gSeaRatio * (0.25 + 0.75 * style2Day()) / 1.4 : gScatter * ambient;
        float visible = min(sceneDist, 160.0);
        if (hasFluid) {
            color = lavaPass ? deep * 1.35 : shadeSurfaceFromBelow(uv, g.xyz, fd, deep);
            visible = fd;
            vec4 clip = G.proj * vec4(viewPosAt(uv, fd), 1.0);
            outDepth = clip.z / clip.w;
        }
        if (style2() && !lavaPass) {
            vec3 below = STYLE2_BELOW * gSeaRatio * (0.25 + 0.75 * style2Day());
            color = mix(color * mix(vec3(1.0), vec3(0.7, 0.9, 0.95), smoothstep(0.0, 2.0, visible)), below, 1.0 - exp(-0.06 * visible));
        } else {
            float fog = G.scatter.w * G.misc.x;
            color = color * exp(-gAbsorb * visible * G.misc.x) + deep * (1.0 - exp(-fog * visible));
        }
    } else if (hasFluid) {
        if (gSheetT >= 0.0) {
            vec3 Ps = viewPosAt(uv, fd);
            color = shadeFallSheet(uv, Ps, normalize(-Ps), g.xyz, fd, pixelFootprint(fd), surfaceLight);
        } else {
            color = lavaPass ? shadeAboveLava(uv, g.xyz, fd, ambient) : shadeAboveWater(uv, g.xyz, fd, sceneDist, ambient, surfaceLight);
        }
        float frozen = !lavaPass && matTagged && !seaSurface ? matSample.a / 0.7 : 0.0;
        if (frozen > 0.01) {
            vec3 slush = frozen < 1.99 ? mix(color, shadeSlush(uv, g.xyz, fd, surfaceLight, min(frozen, 1.0), color), clamp(G.freezeC.x, 0.0, 1.0)) : color;
            color = frozen > 1.0 ? mix(slush, shadeIce(uv, g.xyz, fd, surfaceLight), clamp(frozen - 1.0, 0.0, 1.0)) : slush;
        }
        vec4 clip = G.proj * vec4(viewPosAt(uv, fd), 1.0);
        outDepth = clip.z / clip.w;
    }

    if (whitecap > 0.0 && !underwater) {
        vec3 P = viewPosAt(uv, fd);
        vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz;
        float lace = foamLace(world.xz * 0.8, whitecap, pixelFootprint(fd) * 0.8);
        float cover = whitecap * mix(0.55, 1.0, lace);
        vec3 L = G.sunDir.w > 0.0 ? normalize(G.sunDir.xyz) : normalize(mat3(G.view) * vec3(0.0, 1.0, 0.0));
        float lit = mix(0.72, 1.08, clamp(dot(normalize(g.xyz), L) * 0.5 + 0.5, 0.0, 1.0));
        color = mix(color, vec3(0.93, 0.96, 1.0) * lit * vanillaLight(surfaceLight), clamp(cover, 0.0, 0.95));
    }

    bool ultraFoam = foam.a > 1e-4 && !underwater && (gUltra || texture(foamSurfaceTex, uv).b > 0.5 * foam.a);
    if (ultraFoam) {
        vec3 foamLight = vanillaLight(hasFluid && matTagged ? surfaceLight : vec2(0.0, 1.0));
        vec3 foamColor = foam.rgb / foam.a * clamp(0.35 + 0.75 * G.ultraE.x, 0.0, 1.3);
        float cover = 1.0 - exp(-foam.a);
        color = mix(color, min(foamColor, vec3(1.0)) * foamLight, cover);
    } else if (foam.a > 1e-4) {
        vec3 foamColor = style2() && !lavaPass ? STYLE2_FOAM : foam.rgb / foam.a;
        float coverage = min(1.0 - exp(-foam.a * G.foamA.y), 0.9);
        vec4 foamSurface = texture(foamSurfaceTex, uv);
        float surface = clamp(foamSurface.r / foam.a, 0.0, 1.0);
        if (hasFluid && !underwater) {
            vec3 world = G.misc.yzw + (G.invView * vec4(viewPosAt(uv, fd), 1.0)).xyz;
            coverage *= mix(1.0, foamLace(world.xz, coverage, pixelFootprint(fd)), surface);
        } else if (!underwater) {
            float foamDist = foamSurface.g / foam.a;
            if (foamDist > 0.0) {
                vec3 P = viewPosAt(uv, foamDist);
                vec3 world = G.misc.yzw + (G.invView * vec4(P, 1.0)).xyz;
                coverage *= mix(1.0, foamLace(world.xz, coverage, pixelFootprint(foamDist)), surface);
                if (!hasFluid && G.compat.x < 0.5 && coverage > 0.35) {
                    vec4 clip = G.proj * vec4(P, 1.0);
                    outDepth = max(outDepth, clip.z / clip.w);
                }
            }
        }
        vec3 foamLight = vanillaLight(hasFluid && matTagged ? surfaceLight : vec2(0.0, 1.0));
        color = mix(color, foamColor * foamLight, coverage);
    }

    if (hasFluid && !underwater && matSample.a > 1.5) {
        color = mix(color, G.fogColor.rgb, vanillaFog(viewPosAt(uv, fd)));
    }

    gDepth = outDepth;
    return color;
}

bool debugView(vec2 uv) {
    if (pc.debug < 0.5 || abs(pc.filterMat) > 0.25) {
        return false;
    }
    if (pc.sea < 0.5) {
        discard;
    }
    float fd = texture(gbuffer, uv).w;
    if (fd <= 0.0) {
        discard;
    }
    vec4 mat = texture(materialTex, uv);
    float sceneDist = linearDepth(texture(sceneDepth, uv).r);
    vec3 c = fd >= sceneDist ? vec3(1.0, 1.0, 0.0) : mat.r < -0.5 ? vec3(1.0, 0.0, 1.0) : mat.a > 1.5 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.3, 1.0);
    outColor = vec4(c, 1.0);
    gl_FragDepth = texture(sceneDepth, uv).r;
    return true;
}

void main() {
    vec2 uv = gl_FragCoord.xy * G.screen.zw;
    if (debugView(uv)) {
        return;
    }
    if (G.compat.x < 0.5) {
        outColor = vec4(shadePixel(uv), 1.0);
        gl_FragDepth = gDepth;
        return;
    }
    gBackground = 0.0;
    vec3 over = shadePixel(uv);
    gBackground = 1.0;
    vec3 through = clamp(shadePixel(uv) - over, vec3(0.0), vec3(1.0));
    outColor = vec4(max(over, vec3(0.0)), 1.0 - dot(through, vec3(1.0 / 3.0)));
    gl_FragDepth = gDepth;
}
