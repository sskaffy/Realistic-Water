#version 450

#include "common.glsl"
#include "flow_common.glsl"
layout(binding = 1) uniform sampler2D smoothDist;
layout(binding = 2) uniform sampler2D thickTex;
layout(binding = 3) uniform sampler2D sceneColor;
layout(binding = 4) uniform sampler2D sceneDepth;
layout(std430, binding = 5) readonly buffer RegionLight { uint regionLight[]; };
layout(binding = 6) uniform sampler2D surfAux;
layout(binding = 7) uniform sampler2D surfN;
layout(binding = 8) uniform sampler2D sheetTex;
layout(location = 0) out vec4 outColor;
layout(push_constant) uniform PC { vec4 a; } pc;

const float RIDGE = 0.01;

struct Film {
    vec3 n;
    vec3 wedge;
};

vec4 surface_at(ivec2 px) {
    float z = texelFetch(smoothDist, px, 0).x;
    return vec4(ray_dir(vec2(px) + 0.5) * z, z);
}

vec3 along(ivec2 px, ivec2 d, vec4 here, int apart) {
    int s = apart;
    for (int k = 0; k < 3; k++) {
        vec4 a = surface_at(px + d * s);
        vec4 b = surface_at(px - d * s);
        bool nearA = a.w < FLOW_FAR && abs(a.w - here.w) < 0.25;
        bool nearB = b.w < FLOW_FAR && abs(b.w - here.w) < 0.25;
        if (nearA && nearB) {
            return a.xyz - b.xyz;
        }
        if (nearA) {
            return a.xyz - here.xyz;
        }
        if (nearB) {
            return here.xyz - b.xyz;
        }
        if (s == 1) {
            break;
        }
        s = max(s / 2, 1);
    }
    return vec3(0.0);
}

bool solid_at(vec3 p) {
    float h = G.domainOrigin.w;
    int res = max(int(G.camGrid.w + 0.5), 1);
    ivec3 n = max(G.dims.xyz / res, ivec3(1));
    ivec3 b = ivec3(floor((p - G.domainOrigin.xyz) / h / float(res)));
    if (any(lessThan(b, ivec3(0))) || any(greaterThanEqual(b, n))) {
        return false;
    }
    return (regionLight[b.x + n.x * (b.y + n.y * b.z)] & 0x100u) != 0u;
}

float sky_seen(vec3 p) {
    const vec3 DIRS[3] = vec3[3](vec3(0.0, 1.0, 0.0), vec3(0.55, 0.8, 0.25), vec3(-0.45, 0.8, -0.4));
    float seen = 0.0;
    for (int k = 0; k < 3; k++) {
        float open = 1.0;
        for (int s = 0; s < 10; s++) {
            if (solid_at(p + DIRS[k] * (float(s) * 1.6 + 0.6))) {
                open = 0.0;
                break;
            }
        }
        seen += open;
    }
    return seen / 3.0;
}

float sky_above(vec3 p) {
    for (int s = 0; s < 12; s++) {
        if (solid_at(p + vec3(0.0, float(s) * 1.5 + 0.6, 0.0))) {
            return 0.0;
        }
    }
    return 1.0;
}

float world_depth_at(vec2 uv) {
    ivec2 px = clamp(ivec2(uv * flowSize()), ivec2(0), ivec2(flowSize()) - 1);
    return texelFetch(sceneDepth, px, 0).x;
}

vec4 trace(vec3 p, vec3 r) {
    float stepLen = 0.08 + length(p) * 0.012;
    vec3 last = p;
    vec3 q = p;
    for (int k = 0; k < 20; k++) {
        last = q;
        q += r * stepLen;
        stepLen *= 1.22;
        vec3 s = screen_of(q);
        if (s.z < 0.0) {
            return vec4(0.0);
        }
        if (world_depth_at(s.xy) > s.z) {
            vec3 lo = last;
            vec3 hi = q;
            for (int b = 0; b < 6; b++) {
                vec3 mid = (lo + hi) * 0.5;
                vec3 sm = screen_of(mid);
                if (sm.z >= 0.0 && world_depth_at(sm.xy) > sm.z) {
                    hi = mid;
                } else {
                    lo = mid;
                }
            }
            vec3 sh = screen_of(hi);
            if (sh.z < 0.0) {
                return vec4(0.0);
            }
            float d = world_depth_at(sh.xy);
            if (length(hi) - distance_at(sh.xy * flowSize(), d) > max(stepLen * 1.5, 0.3)) {
                return vec4(0.0);
            }
            float edge = 1.0 - smoothstep(0.75, 1.0, max(abs(sh.x * 2.0 - 1.0), abs(sh.y * 2.0 - 1.0)));
            return vec4(textureLod(sceneColor, sh.xy, 0.0).rgb, edge);
        }
    }
    return vec4(0.0);
}

const float MAX_SHIFT = 0.015;

vec2 shifted(vec2 uv, vec2 d, float waterDist) {
    float len = length(d);
    if (len > MAX_SHIFT) {
        d *= MAX_SHIFT / len;
    }
    for (int k = 0; k < 3; k++) {
        vec2 ruv = clamp(uv + d, vec2(0.0), vec2(1.0));
        float wd = world_depth_at(ruv);
        if (!(wd > 0.0 && distance_at(ruv * flowSize(), wd) < waterDist - 0.05)) {
            return ruv;
        }
        d *= 0.4;
    }
    return uv;
}

vec2 bent(vec3 p, vec3 n, vec3 n0, vec3 v, float path, vec2 uv) {
    vec3 t = refract(-v, n, 0.752);
    vec3 t0 = refract(-v, n0, 0.752);
    if (dot(t, t) < 1e-6 || dot(t0, t0) < 1e-6) {
        return uv;
    }
    vec3 straight = p - v * path;
    vec3 a = screen_of(straight);
    vec3 b = screen_of(straight + (t - t0) * path);
    if (a.z < 0.0 || b.z < 0.0) {
        return uv;
    }
    return shifted(uv, b.xy - a.xy, length(p));
}

vec3 water_color(vec3 p, vec3 n, vec3 v, vec3 behind, float path, float skyVis, float foam, bool mirror) {
    float day = flowDay();
    float clear = max(G.ultraF.w, 0.05);
    vec3 transmit = exp(vec3(-0.11, -0.022, -0.012) * path / clear);
    float lit = max(skyVis * (0.2 + 0.8 * day), 0.06);
    vec3 deep = vec3(0.015, 0.115, 0.17) * lit;
    vec3 body = mix(behind * transmit, deep, 1.0 - exp(-0.05 * path / clear));
    vec3 r = reflect(-v, n);
    vec3 sky = sky_toward(r) * skyVis + vec3(0.015, 0.02, 0.025) * (1.0 - skyVis);
    vec4 mirrored = mirror ? trace(p + n * 0.02, r) : vec4(0.0);
    float chop = smoothstep(0.02, 0.16, 1.0 - abs(n.y)) * smoothstep(0.7, 0.9, abs(n.y) + 0.25);
    vec3 refl = mix(sky, mirrored.rgb, mirrored.w * (1.0 - 0.85 * chop));
    float cosv = max(dot(n, v), 0.0);
    float fresnel = 0.02 + 0.98 * pow(1.0 - cosv, 5.0);
    vec3 color = mix(body, refl, fresnel);
    vec3 l = flowSun();
    float sunUp = smoothstep(-0.03, 0.08, l.y) * step(0.0, G.sunDir.w);
    vec3 hv = normalize(l + v);
    float nh = max(dot(n, hv), 0.0);
    float fh = 0.02 + 0.98 * pow(1.0 - max(dot(v, hv), 0.0), 5.0);
    float facing = dot(n, l) > 0.0 ? 1.0 : 0.0;
    float dd = nh * nh * (0.0012 - 1.0) + 1.0;
    float sharp = 0.0012 / (3.14159 * dd * dd) * fh / (4.0 * max(cosv, 0.05));
    float de = nh * nh * (0.03 - 1.0) + 1.0;
    float soft = 0.03 / (3.14159 * de * de) * fh / (4.0 * max(cosv, 0.05));
    color += vec3(1.0, 0.96, 0.88) * (min(sharp, 40.0) * 0.6 + min(soft, 4.0) * 0.35) * facing * sunUp * skyVis * (1.0 - foam);
    float foamLight = max((0.3 + 0.7 * day) * mix(0.3, 1.0, skyVis), luma(behind)) * (0.86 + 0.14 * max(dot(n, l), 0.0) * sunUp);
    return mix(color, vec3(0.93, 0.96, 0.98) * foamLight * clamp(G.ultraE.x / 0.75, 0.0, 2.0), foam * 0.9);
}

vec4 surface_shade(ivec2 px, vec2 uv, vec3 dir, vec4 here, bool useSurf, bool hasSurf, float surfDist, float worldDist, vec4 th, vec4 film,
    vec3 wedge, vec4 back) {
    vec3 p;
    vec3 n;
    float foam = 0.0;
    float depth = 0.0;
    float curve = 0.0;
    float wet = 1.0;
    float openSky = 1.0;
    bool side = false;
    if (useSurf) {
        p = dir * surfDist;
        vec4 nn = texelFetch(surfN, px, 0);
        vec4 aux = texelFetch(surfAux, px, 0);
        n = flowUnpackNormal(nn.xy);
        foam = nn.z * 0.3 * G.ultraF.x;
        depth = aux.x;
        openSky = aux.y;
        curve = aux.z;
        wet = nn.w;
        if (wet > 1.5) {
            side = true;
            wet = 1.0;
        }
    } else if (film.w > 0.0) {
        p = here.xyz;
        n = film.xyz;
    } else {
        p = here.xyz;
        int apart = clamp(int(flowFilterScale() / max(here.w, 0.1)) / 14, 1, 5);
        n = cross(along(px, ivec2(1, 0), here, apart), along(px, ivec2(0, 1), here, apart));
        n = dot(n, n) < 1e-14 ? -normalize(p) : normalize(n);
        foam = clamp(th.y / max(th.x, 0.0001) * 1.2 - 0.3, 0.0, 0.8) * 0.25 * min(G.ultraF.x, 3.0);
        n = normalize(mix(n, -normalize(p), 0.75 * foam));
    }
    vec3 v = -normalize(p);
    if (dot(n, v) < 0.0) {
        n = -n;
    }
    vec3 worldP = flowWorld(p);
    if (useSurf) {
        vec2 rip = ripples(worldP.xz, flowSeconds()) * smoothstep(0.6, 0.95, n.y) * smoothstep(0.25, 1.5, depth) * G.ultraF.y;
        n = normalize(n + vec3(rip.x, 0.0, rip.y));
    }
    vec3 into = refract(-v, n, 0.752);
    float path = th.x;
    float skyVis = 1.0;
    if (useSurf) {
        skyVis = openSky;
        path = min(depth / max(-into.y, 0.3), max(worldDist - surfDist, 0.0) + 0.3);
        if (side) {
            path = clamp(min(depth, worldDist - surfDist), 0.0, 12.0);
        }
    } else {
        skyVis = film.w > 0.0 ? sky_above(p) : sky_seen(p);
        if (hasSurf && surfDist < worldDist && back.w <= 0.0) {
            path += min(texelFetch(surfAux, px, 0).x * 1.4, clamp(worldDist - surfDist, 0.0, 80.0));
        }
    }
    vec2 ruv = uv;
    if (useSurf) {
        vec3 n0 = side ? n : vec3(0.0, n.y >= 0.0 ? 1.0 : -1.0, 0.0);
        ruv = bent(p, n, n0, v, min(path, 1.5), uv);
    } else if (film.w > 0.0) {
        float gap = clamp(worldDist - here.w, 0.0, 0.8);
        vec3 s = screen_of(p + normalize(dir - wedge * 0.6) * gap);
        if (s.z >= 0.0 && gap > 0.02) {
            float wd = world_depth_at(s.xy);
            if (!(wd > 0.0 && distance_at(s.xy * flowSize(), wd) < here.w - 0.05)) {
                ruv = s.xy;
            }
        }
    } else {
        vec3 behindP = dir * min(worldDist, 80.0);
        vec3 a = screen_of(behindP);
        vec3 s = screen_of(behindP + (into + v) * min(path, 0.8) * 0.6);
        if (a.z >= 0.0 && s.z >= 0.0) {
            ruv = shifted(uv, s.xy - a.xy, here.w);
        }
    }
    vec3 behind = textureLod(sceneColor, ruv, 0.0).rgb;
    if (useSurf) {
        float focus = -0.5 * curve * min(depth, 0.3);
        float lens = mix(1.0, 1.0 + 0.24 * focus / (1.0 + abs(focus)), smoothstep(0.5, 1.0, wet));
        float dampen = mix(1.0, 0.9, smoothstep(0.0, 0.01, depth));
        behind *= lens * dampen;
        behind *= 1.0 - 0.2 * smoothstep(0.0, 0.5, wet) * (1.0 - smoothstep(0.5, 0.95, wet));
        float tint = clamp(G.ultraD.x, 0.0, 1.0);
        if (tint > 0.0 && !side) {
            float lit = max(openSky * (0.2 + 0.8 * flowDay()), 0.1);
            float tinge = tint * (1.0 - exp(-depth * 60.0)) * exp(-depth * 1.6) * smoothstep(0.4, 0.9, wet);
            behind = mix(behind, vec3(0.36, 0.62, 0.9) * lit, clamp(tinge, 0.0, 0.6));
        }
    }
    if (!useSurf && back.w > 0.0) {
        behind = mix(behind, back.rgb, back.w);
    }
    foam = clamp(foam, 0.0, 1.0);
    vec3 color = water_color(p, n, v, behind, path, skyVis, foam, true);
    float alpha = smoothstep(0.0, mix(0.004, 0.03, clamp(foam * 1.25, 0.0, 1.0)), th.x);
    if (film.w > 0.0) {
        alpha = film.w;
    }
    if (useSurf) {
        alpha = smoothstep(0.0003, 0.004, depth);
    }
    return vec4(color, alpha);
}

float sheet_body(float water, float lap, float drops) {
    return mix(water, max(water, sqrt(water * 0.04)), smoothstep(2.0, 3.2, lap)) + RIDGE * min(drops, 2.0);
}

float sheet_cover(float lap, float water) {
    return max(smoothstep(2.0, 3.2, lap), smoothstep(0.0, 0.003, water));
}

vec3 sheet_front(vec2 uv, float far, float relief) {
    vec4 t = textureLod(sheetTex, uv, 0.0);
    float z = far;
    if (t.x > 2e-5) {
        float middle = mix(far, t.z / t.x, smoothstep(2.0, 3.2, t.w));
        z = mix(far, middle - relief * sheet_body(t.x, t.w, t.y), sheet_cover(t.w, t.x));
    }
    return ray_dir(uv * flowSize()) * z;
}

vec3 facing(vec3 xa, vec3 xb, vec3 ya, vec3 yb, vec3 v) {
    vec3 n = cross(xa - xb, ya - yb);
    if (dot(n, n) < 1e-14) {
        return v;
    }
    n = normalize(n);
    return dot(n, v) < 0.0 ? -n : n;
}

Film sheet_facing(vec2 uv, vec3 dir, float middle) {
    vec2 apart = vec2(clamp(flowFilterScale() / max(middle, 0.1) / 8.0, 2.0, 8.0)) / flowSize();
    vec3 v = -dir;
    vec2 ax = vec2(apart.x, 0.0);
    vec2 ay = vec2(0.0, apart.y);
    vec3 flat0 = facing(sheet_front(uv + ax, middle, 0.0), sheet_front(uv - ax, middle, 0.0), sheet_front(uv + ay, middle, 0.0),
        sheet_front(uv - ay, middle, 0.0), v);
    vec3 relief = facing(sheet_front(uv + ax, middle, 1.5), sheet_front(uv - ax, middle, 1.5), sheet_front(uv + ay, middle, 1.5),
        sheet_front(uv - ay, middle, 1.5), v);
    Film f;
    f.n = relief;
    f.wedge = relief - flat0;
    return f;
}

vec3 water_light(vec3 d) {
    float lit = max(0.28 + 0.72 * flowDay(), 0.05);
    float up = mix(1.0, 2.3, smoothstep(-0.8, 0.1, d.y)) + smoothstep(0.1, 1.0, d.y);
    return vec3(0.02, 0.15, 0.225) * lit * up;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec2 uv = gl_FragCoord.xy * G.screen.zw;
    vec4 here0 = surface_at(px);
    vec4 aux = texelFetch(surfAux, px, 0);
    bool hasSurf = aux.w > 0.0;
    float surfDist = hasSurf ? aux.w : FLOW_FAR;
    bool hasPart = here0.w < FLOW_FAR;
    vec3 dir = ray_dir(vec2(px) + 0.5);
    vec4 th = texelFetch(thickTex, px, 0);
    vec4 sh = textureLod(sheetTex, uv, 0.0);
    float middle = FLOW_FAR;
    float cover = 0.0;
    if (sh.x > 2e-5) {
        middle = sh.z / sh.x;
        cover = sheet_cover(sh.w, sh.x);
    }
    bool litUnder = G.ultraA.w > 0.5;
    float sceneDev = texelFetch(sceneDepth, px, 0).x;
    if (!hasPart && !hasSurf && cover <= 0.0 && !litUnder) {
        discard;
    }
    vec4 here = here0;
    vec4 film = vec4(0.0);
    vec3 wedge = vec3(0.0);
    if (cover > 0.0) {
        float body = sheet_body(sh.x, sh.w, sh.y);
        float front = middle - 0.5 * body;
        if (front < here0.w - 0.02 && (cover > 0.5 || !hasPart)) {
            here = vec4(dir * front, front);
            Film f = sheet_facing(uv, dir, middle);
            film = vec4(f.n, cover);
            wedge = f.wedge;
            th = vec4(th.x + 1.5 * body, 0.0, 0.0, 0.0);
        } else {
            th.x += 0.5 * sh.x * cover;
        }
    }
    bool hasLiquid = here.w < FLOW_FAR;
    bool useSurf = hasSurf && (!hasLiquid || surfDist < here.w - 0.03);
    float worldDist = 200.0;
    float wd = world_depth_at(uv);
    if (wd > 0.0) {
        worldDist = distance_at(uv * flowSize(), wd);
    }
    if (litUnder) {
        float clear = max(G.ultraF.w, 0.05);
        float path = wd > 0.0 ? min(worldDist, 400.0) : 1000.0;
        vec3 seen = textureLod(sceneColor, uv, 0.0).rgb;
        if (useSurf && surfDist < worldDist && texelFetch(surfN, px, 0).w <= 1.5) {
            path = surfDist;
            vec3 n = flowUnpackNormal(texelFetch(surfN, px, 0).xy);
            float cosI = dot(dir, n);
            float window = smoothstep(0.62, 0.7, cosI);
            vec3 lean = n - vec3(0.0, 1.0, 0.0);
            vec3 right = normalize(mat3(G.invView) * vec3(1.0, 0.0, 0.0));
            vec3 up = normalize(mat3(G.invView) * vec3(0.0, 1.0, 0.0));
            vec2 shift = vec2(dot(lean, right), -dot(lean, up)) * 0.12 * window;
            vec3 above = textureLod(sceneColor, uv + shift, 0.0).rgb;
            if (window > 0.0 && world_depth_at(uv + shift) <= 0.0) {
                vec3 out_ = refract(dir, -n, 1.333);
                if (dot(out_, out_) < 1e-6) {
                    out_ = normalize(vec3(dir.x, 0.02, dir.z));
                }
                above = sky_toward(out_);
            }
            seen = mix(water_light(dir - 2.0 * cosI * n), above * vec3(0.9, 0.97, 1.0), window);
        }
        vec3 transmit = exp(vec3(-0.11, -0.022, -0.012) * path / clear);
        float veil = 1.0 - exp(-0.035 * path / clear);
        outColor = vec4(mix(seen * transmit, water_light(dir), veil), 1.0);
        gl_FragDepth = sceneDev;
        return;
    }
    vec3 color = vec3(0.0);
    float alpha = 0.0;
    float near = FLOW_FAR;
    if (hasLiquid || hasSurf) {
        vec4 back = vec4(0.0);
        if (!useSurf && hasSurf && surfDist < worldDist) {
            back = surface_shade(px, uv, dir, here, true, true, surfDist, worldDist, th, vec4(0.0), vec3(0.0), vec4(0.0));
        }
        vec4 front = surface_shade(px, uv, dir, here, useSurf, hasSurf, surfDist, worldDist, th, film, wedge, back);
        float both = front.w + back.w * (1.0 - front.w);
        color = (front.rgb * front.w + back.rgb * back.w * (1.0 - front.w)) / max(both, 1e-5);
        alpha = both;
        near = useSurf ? surfDist : here.w;
    }
    if (alpha <= 0.0) {
        discard;
    }
    if (pc.a.x > 0.5) {
        vec3 tag = vec3(1.0, 0.15, 0.1);
        if (useSurf) {
            tag = texelFetch(surfN, px, 0).w > 1.5 ? vec3(0.15, 0.35, 1.0) : vec3(0.15, 1.0, 0.2);
        } else if (film.w > 0.0) {
            tag = vec3(1.0, 0.9, 0.1);
        }
        color = tag * (0.35 + 0.65 * clamp(luma(color) * 1.5, 0.0, 1.0));
        alpha = 1.0;
    }
    outColor = vec4(color * alpha, alpha);
    float waterDev = sceneDev;
    if (alpha >= 0.5 && near < FLOW_FAR) {
        vec4 clip = flowViewProj() * vec4(dir * near, 1.0);
        waterDev = max(clip.z / clip.w, sceneDev);
    }
    gl_FragDepth = waterDev;
}
