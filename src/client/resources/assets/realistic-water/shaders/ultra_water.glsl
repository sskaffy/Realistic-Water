#define ULTRA_WAVES 10
#define ULTRA_ETA 1.333

const vec3 ULTRA_ABSORB = vec3(0.45, 0.064, 0.0145);
const vec3 ULTRA_SCATTER = vec3(0.012, 0.022, 0.034);
const vec3 ULTRA_ETA_RGB = vec3(1.3311, 1.3330, 1.3371);

float ultraHash(int i, int salt) {
    return float(hash(uint(i) * 2654435761u ^ uint(salt) * 40503u) >> 8) * (1.0 / 16777216.0);
}

vec2 ultraRippleSlope(vec2 xz, float t, float footprint) {
    vec2 slope = vec2(0.0);
    const vec2 WIND = vec2(0.8, 0.6);
    for (int i = 0; i < ULTRA_WAVES; i++) {
        float lambda = 0.6 * pow(0.74, float(i));
        float fade = smoothstep(1.8, 4.0, lambda / max(footprint, 1e-5));
        if (fade <= 0.0) {
            break;
        }
        float k = 6.2831853 / lambda;
        float omega = sqrt(9.81 * k + 7.28e-5 * k * k * k);
        float angle = (ultraHash(i, 7) - 0.5) * 2.4;
        vec2 dir = mat2(cos(angle), -sin(angle), sin(angle), cos(angle)) * WIND;
        float steep = mix(0.035, 0.075, ultraHash(i, 13)) * mix(0.3, 1.0, float(i) / float(ULTRA_WAVES - 1));
        float phase = k * dot(dir, xz) - omega * t + 6.2831853 * ultraHash(i, 29);
        slope += dir * (steep * fade * cos(phase));
    }
    return slope * G.ultraC.z;
}

vec3 ultraRippled(vec3 nWorld, vec2 slope) {
    float onTop = smoothstep(0.55, 0.9, nWorld.y);
    return normalize(nWorld - vec3(slope.x, 0.0, slope.y) * onTop);
}

float ultraFresnel(float cosI, float eta) {
    cosI = clamp(cosI, 0.0, 1.0);
    float sinT2 = eta * eta * (1.0 - cosI * cosI);
    if (sinT2 >= 1.0) {
        return 1.0;
    }
    float cosT = sqrt(1.0 - sinT2);
    float rs = (eta * cosI - cosT) / (eta * cosI + cosT);
    float rp = (cosI - eta * cosT) / (cosI + eta * cosT);
    return 0.5 * (rs * rs + rp * rp);
}

float ultraVertical(vec3 nWorld) {
    return 1.0 - smoothstep(0.45, 0.75, abs(nWorld.y));
}

vec3 ultraSheetNormal(vec3 nWorld) {
    vec2 h = nWorld.xz;
    float l = length(h);
    if (l < 1e-4) {
        return nWorld;
    }
    h /= l;
    vec2 axis = abs(h.x) > abs(h.y) ? vec2(sign(h.x), 0.0) : vec2(0.0, sign(h.y));
    vec2 m = normalize(mix(h, axis, 0.75));
    return normalize(vec3(m.x, 0.0, m.y));
}

vec3 ultraSheetDetail(vec3 sheetN, vec3 world, float fall, float flowing, float t, float footprint, out float foam) {
    vec3 up = vec3(0.0, 1.0, 0.0);
    vec3 across = normalize(cross(sheetN, up) + vec3(1e-4, 0.0, 0.0));
    float u = dot(world, across);
    float tFall = sqrt(2.0 * max(fall, 0.0) / 19.6);
    float down = fall;
    float grow = smoothstep(0.02, 0.35, tFall) * flowing;
    float fadeStrand = smoothstep(1.5, 4.0, 0.09 / max(footprint, 1e-5));
    float fadeWave = smoothstep(1.5, 4.0, 0.2 / max(footprint, 1e-5));
    float strands = (sin(u * 31.0 + sin(u * 7.3) * 2.0) * 0.5 + sin(u * 67.0 + 1.3) * 0.3 * fadeStrand);
    float waves = sin(down * 14.0 - t * 9.0 + sin(u * 11.0) * 2.5) * 0.4 + sin(down * 31.0 - t * 17.0 + u * 23.0) * 0.25 * fadeWave;
    foam = clamp(smoothstep(0.25, 1.1, tFall) * (0.45 + 0.4 * strands) + smoothstep(0.9, 1.8, tFall) * 0.4, 0.0, 0.9) * flowing;
    return normalize(sheetN + across * (strands * 0.35 * grow * fadeStrand) + up * (waves * 0.25 * grow * fadeWave));
}

float ultraVnHash(vec3 p) {
    ivec3 c = ivec3(floor(p));
    return float(hash(uint(c.x) * 73856093u ^ uint(c.y) * 19349663u ^ uint(c.z) * 83492791u) >> 8) * (1.0 / 16777216.0);
}

float ultraVnoise(vec3 p) {
    vec3 b = floor(p);
    vec3 f = p - b;
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(ultraVnHash(b), ultraVnHash(b + vec3(1, 0, 0)), f.x);
    float c = mix(ultraVnHash(b + vec3(0, 1, 0)), ultraVnHash(b + vec3(1, 1, 0)), f.x);
    float d = mix(ultraVnHash(b + vec3(0, 0, 1)), ultraVnHash(b + vec3(1, 0, 1)), f.x);
    float e = mix(ultraVnHash(b + vec3(0, 1, 1)), ultraVnHash(b + vec3(1, 1, 1)), f.x);
    return mix(mix(a, c, f.y), mix(d, e, f.y), f.z);
}

float ultraFoamVeins(vec3 world, float t, float footprint) {
    vec3 p = world * 2.6 + vec3(t * 0.15, t * 0.45, -t * 0.2);
    vec3 warp = vec3(ultraVnoise(p * 0.55 + 11.3), ultraVnoise(p * 0.55 + 27.1), ultraVnoise(p * 0.55 + 43.7)) - 0.5;
    p += warp * 2.2;
    float sum = 0.0;
    float total = 0.0;
    float freq = 1.0;
    float amp = 1.0;
    for (int o = 0; o < 3; o++) {
        float fade = smoothstep(1.5, 4.0, 0.38 / (freq * max(footprint, 1e-5)));
        float r = 1.0 - abs(2.0 * ultraVnoise(p * freq + float(o) * 17.0) - 1.0);
        float ridge = r * r * r * r;
        sum += amp * mix(1.0, ridge * 4.0, fade);
        total += amp;
        freq *= 2.3;
        amp *= 0.6;
    }
    return sum / total;
}

vec3 ultraExtinction() {
    return ULTRA_ABSORB + ULTRA_SCATTER * max(G.ultraB.y, 0.0);
}
