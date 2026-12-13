#define FLOW_FAR 1000000.0

mat4 flowViewProj() {
    return G.proj * G.view;
}

mat4 flowInvViewProj() {
    return G.invView * G.invProj;
}

vec2 flowSize() {
    return G.screen.xy;
}

vec2 ndc_of(vec2 px) {
    return px * G.screen.zw * 2.0 - 1.0;
}

vec3 ray_dir(vec2 px) {
    vec2 n = ndc_of(px);
    mat4 inv = flowInvViewProj();
    vec4 a = inv * vec4(n, 1.0, 1.0);
    vec4 b = inv * vec4(n, 0.5, 1.0);
    return normalize(b.xyz / b.w - a.xyz / a.w);
}

float distance_at(vec2 px, float depth) {
    vec4 p = flowInvViewProj() * vec4(ndc_of(px), depth, 1.0);
    return length(p.xyz / p.w);
}

vec3 screen_of(vec3 q) {
    vec4 c = flowViewProj() * vec4(q, 1.0);
    if (c.w <= 0.0001) {
        return vec3(0.0, 0.0, -1.0);
    }
    vec3 ndc = c.xyz / c.w;
    if (abs(ndc.x) > 1.0 || abs(ndc.y) > 1.0) {
        return vec3(0.0, 0.0, -1.0);
    }
    return vec3(ndc.xy * 0.5 + 0.5, ndc.z);
}

float flowSpacing() {
    float perAxis = max(floor(pow(max(G.simA.y, 1.0), 1.0 / 3.0) + 0.5), 1.0);
    return G.domainOrigin.w / perAxis;
}

vec3 flowSun() {
    return normalize(mat3(G.invView) * G.sunDir.xyz);
}

float flowDay() {
    return clamp((G.skyColor.w - 0.15) / 0.75, 0.0, 1.0);
}

float flowSeconds() {
    return G.simB.z;
}

vec3 flowWorld(vec3 rel) {
    return G.misc.yzw + rel;
}

float flowFilterScale() {
    return 0.16 * abs(G.proj[0][0]) * G.screen.x * 0.5;
}

float hash2_(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.547);
}

float noise2_(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash2_(i), hash2_(i + vec2(1.0, 0.0)), u.x), mix(hash2_(i + vec2(0.0, 1.0)), hash2_(i + vec2(1.0, 1.0)), u.x), u.y);
}

float froth_at(vec2 p) {
    return 0.55 * noise2_(p * 1.9) + 0.3 * noise2_(p * 5.3 + vec2(11.0, 3.0)) + 0.15 * noise2_(p * 13.0 + vec2(5.0, 23.0));
}

float froth(float amount, vec2 place, vec2 run, float t) {
    if (amount <= 0.01) {
        return 0.0;
    }
    float beat = t / 1.3;
    float t0 = fract(beat);
    float t1 = fract(beat + 0.5);
    float a = froth_at(place - run * (t0 - 0.5) * 1.3);
    float b = froth_at(place - run * (t1 - 0.5) * 1.3 + vec2(7.3, 2.1));
    float n = mix(b, a, 1.0 - abs(2.0 * t0 - 1.0));
    return smoothstep(n - 0.3, n + 0.3, amount * 1.3) * min(amount * 3.0, 1.0);
}

vec2 wavelets(vec2 p, float t) {
    const vec2 DIRS[5] = vec2[5](vec2(0.86, 0.5), vec2(-0.34, 0.94), vec2(0.64, -0.77), vec2(-0.98, -0.17), vec2(0.17, 0.98));
    vec2 g = vec2(0.0);
    for (int k = 0; k < 5; k++) {
        float f = 11.0 + 8.3 * float(k);
        float bend = 2.4 * sin(dot(DIRS[(k + 2) % 5], p) * f * 0.29 + float(k) * 1.7);
        float ph = dot(DIRS[k], p) * f + bend + t * (1.5 + 0.6 * float(k));
        g += DIRS[k] * cos(ph) / (1.0 + 0.45 * float(k));
    }
    return g;
}

vec2 riding(vec2 place, vec2 vel, float t) {
    float beat = t / 1.1;
    float t0 = fract(beat);
    float t1 = fract(beat + 0.5);
    vec2 a = wavelets(place - vel * (t0 - 0.5) * 1.1, t);
    vec2 b = wavelets(place - vel * (t1 - 0.5) * 1.1 + vec2(3.7, 1.9), t);
    return mix(b, a, 1.0 - abs(2.0 * t0 - 1.0));
}

vec3 swell(vec2 xz, float t) {
    const vec3 WAVES[3] = vec3[3](vec3(0.8, 0.6, 9.0), vec3(-0.5, 0.86, 14.0), vec3(0.2, -0.98, 23.0));
    vec3 h = vec3(0.0);
    for (int k = 0; k < 3; k++) {
        vec2 d = WAVES[k].xy;
        float len = WAVES[k].z;
        float kk = 6.2831855 / len;
        float w = sqrt(9.81 * kk);
        float a = 0.05 * len / 9.0;
        float ph = dot(d, xz) * kk - w * t;
        h.x += a * sin(ph);
        h.yz += a * kk * cos(ph) * d;
    }
    return h;
}

vec2 ripples(vec2 xz, float t) {
    const vec2 DIRS[4] = vec2[4](vec2(0.96, 0.28), vec2(-0.37, 0.93), vec2(0.62, -0.78), vec2(-0.98, -0.2));
    vec2 g = vec2(0.0);
    for (int k = 0; k < 4; k++) {
        float f = 5.0 + 3.7 * float(k);
        float ph = dot(DIRS[k], xz) * f + t * (1.3 + 0.45 * float(k));
        g += DIRS[k] * cos(ph) * (0.016 / (1.0 + 0.6 * float(k)));
    }
    return g;
}

vec3 sky_toward(vec3 d) {
    float day = flowDay();
    vec3 zenith = G.skyColor.rgb;
    vec3 haze = mix(zenith, vec3(0.93, 0.96, 1.0) * (0.06 + 0.94 * day), 0.72);
    vec3 c = mix(haze, zenith, smoothstep(0.0, 0.75, d.y));
    float towardSun = max(dot(normalize(d), flowSun()), 0.0);
    c += vec3(1.0, 0.93, 0.8) * (0.18 * pow(towardSun, 8.0) + 0.5 * pow(towardSun, 96.0)) * day * step(0.0, G.sunDir.w);
    vec3 ground = haze * vec3(0.5, 0.55, 0.5);
    return mix(ground, c, smoothstep(-0.25, 0.0, d.y));
}

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec2 flowPackNormal(vec3 n) {
    n /= abs(n.x) + abs(n.y) + abs(n.z);
    return n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
}

vec3 flowUnpackNormal(vec2 e) {
    vec3 n = vec3(e, 1.0 - abs(e.x) - abs(e.y));
    if (n.z < 0.0) {
        n.xy = (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    }
    return normalize(n);
}

#define FLOW_STRIDE 6u
