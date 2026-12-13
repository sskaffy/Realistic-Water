struct Particle {
    vec4 pos;
    vec4 vel;
};

#define GID_U (gl_GlobalInvocationID.x + gl_GlobalInvocationID.y * gl_NumWorkGroups.x * gl_WorkGroupSize.x)
#define GROUP_ID (gl_WorkGroupID.x + gl_WorkGroupID.y * gl_NumWorkGroups.x)

#define MAX_ENTITIES 32
#define MAX_SOURCES 64
#define MAX_REMOVE 16
#define AABB_BIAS 1048576

#define C_DIR_SPEED 16
#define REPORT_DIR_SPEED(v) { \
    vec3 dirNeg_ = vec3(subgroupMax(max(-(v).x, 0.0)), subgroupMax(max(-(v).y, 0.0)), subgroupMax(max(-(v).z, 0.0))); \
    vec3 dirPos_ = vec3(subgroupMax(max((v).x, 0.0)), subgroupMax(max((v).y, 0.0)), subgroupMax(max((v).z, 0.0))); \
    if (subgroupElect()) { \
        atomicMax(counters[C_DIR_SPEED], floatBitsToUint(dirNeg_.x)); \
        atomicMax(counters[C_DIR_SPEED + 1], floatBitsToUint(dirNeg_.y)); \
        atomicMax(counters[C_DIR_SPEED + 2], floatBitsToUint(dirNeg_.z)); \
        atomicMax(counters[C_DIR_SPEED + 3], floatBitsToUint(dirPos_.x)); \
        atomicMax(counters[C_DIR_SPEED + 4], floatBitsToUint(dirPos_.y)); \
        atomicMax(counters[C_DIR_SPEED + 5], floatBitsToUint(dirPos_.z)); \
    } \
}

layout(std140, set = 0, binding = 0) uniform Globals {
    ivec4 dims;
    ivec4 faces;
    ivec4 caps;
    ivec4 flags;
    vec4 gravityDt;
    vec4 simA;
    vec4 simB;
    vec4 wwA;
    vec4 wwB;
    vec4 wwC;
    vec4 wwD;
    mat4 proj;
    mat4 view;
    mat4 invProj;
    mat4 invView;
    vec4 domainOrigin;
    vec4 screen;
    vec4 sunDir;
    vec4 skyColor;
    vec4 fogColor;
    vec4 waterA;
    vec4 absorb;
    vec4 scatter;
    vec4 foamA;
    vec4 ent[MAX_ENTITIES * 3];
    vec4 sources[MAX_SOURCES];
    vec4 camGrid;
    vec4 misc;
    ivec4 fine;
    vec4 surf;
    ivec4 boxMin;
    ivec4 boxMax;
    ivec4 fineBoxMin;
    ivec4 fineBoxMax;
    ivec4 removeInfo;
    vec4 removeBox[MAX_REMOVE * 2];
    vec4 killInfo;
    vec4 shadeA;
    vec4 shadeB;
    vec4 matA;
    vec4 matB;
    vec4 matC;
    vec4 matD;
    vec4 matE;
    vec4 compat;
    mat4 packShadowMV;
    mat4 packShadowProj;
    vec4 packShadow;
    vec4 heatA;
    vec4 heatB;
    vec4 heatC;
    vec4 heatD;
    vec4 fogB;
    vec4 oceanA;
    vec4 oceanB;
    vec4 oceanC;
    vec4 wavePhase[2];
    vec4 waveA[8];
    vec4 heatE;
    vec4 seaFoam;
    vec4 freezeA;
    vec4 freezeB;
    vec4 freezeC;
    vec4 perfA;
    vec4 heatF;
    ivec4 split;
    vec4 liquidA;
    vec4 liquidB;
    vec4 liquidC;
    vec4 liquidD;
    vec4 liquidE;
    vec4 ultraA;
    vec4 ultraB;
    vec4 ultraC;
    vec4 ultraD;
    vec4 ultraE;
    vec4 ultraF;
} G;

bool ultraRegion() {
    return G.ultraA.x > 0.5;
}

float particleMass(float w) {
    return ultraRegion() && w >= 2.0 ? floor(w * 0.5) + 1.0 : 1.0;
}

float particleDryness(float w) {
    return ultraRegion() && w >= 2.0 ? w - 2.0 * floor(w * 0.5) : w;
}

float particleTag(float mass, float dryness) {
    return 2.0 * (mass - 1.0) + dryness;
}

float ultraFallWeight(vec3 velCells) {
    if (!ultraRegion() || G.ultraE.y < 0.5) {
        return 1.0;
    }
    float res = G.camGrid.w;
    float downward = -velCells.y;
    if (downward < 2.0 * res || downward < 1.5 * length(velCells.xz)) {
        return 1.0;
    }
    return mix(1.0, 0.3, smoothstep(2.0 * res, 4.0 * res, downward));
}

#define SPLIT_FINE uint(G.split.x)
#define SPLIT_VERTEX uint(G.split.y)
#define SPLIT_ACCUM uint(G.split.z)
#define SPLIT_PART uint(G.split.w)

float latentFreeze() {
    return max(G.freezeA.z, 1.0);
}

float iceFraction(float h) {
    return clamp(-h / latentFreeze(), 0.0, 1.0);
}

bool solidIce(float h) {
    return h <= -latentFreeze();
}

bool isWater() {
    return G.matA.x < 0.5;
}

bool heatOn() {
    return G.heatA.x > 0.5 && isWater();
}

#define HEAT_FP 256.0

#define WW_VAPOUR 3.0
#define WW_CLING 4.0

ivec3 worldCell(vec3 x) {
    return ivec3(floor(x - G.camGrid.xyz + G.misc.yzw * G.camGrid.w));
}

bool isSand() {
    return G.matA.x > 0.5 && G.matA.x < 1.5;
}

bool isLava() {
    return abs(G.matA.x - 2.0) < 0.5;
}

bool isSlime() {
    return abs(G.matA.x - 3.0) < 0.5;
}

bool isLeaves() {
    return abs(G.matA.x - 4.0) < 0.5;
}

bool isSteam() {
    return G.matA.x > 4.5 && G.matA.x < 9.5;
}

bool isCustom() {
    return G.matA.x > 9.5;
}

bool stickyLiquid() {
    return isSlime() || isCustom();
}

#define NX G.dims.x
#define NY G.dims.y
#define NZ G.dims.z
#define NCELLS G.dims.w
#define NU G.faces.x
#define NV G.faces.y
#define NW G.faces.z
#define NFACES G.faces.w
#define DT G.gravityDt.w
#define CELL_H G.simB.y

#define CELL_AIR 0u
#define CELL_FLUID 1u
#define CELL_SOLID 2u

const float FP_SCALE = 65536.0;

int cellIndex(ivec3 c) {
    return c.x + NX * (c.y + NY * c.z);
}

bool inGrid(ivec3 c) {
    return c.x >= 0 && c.y >= 0 && c.z >= 0 && c.x < NX && c.y < NY && c.z < NZ;
}

ivec3 cellCoord(int i) {
    return ivec3(i % NX, (i / NX) % NY, i / (NX * NY));
}

ivec3 faceDims(int comp) {
    return ivec3(NX, NY, NZ) + ivec3(comp == 0 ? 1 : 0, comp == 1 ? 1 : 0, comp == 2 ? 1 : 0);
}

int faceBase(int comp) {
    return comp == 0 ? 0 : (comp == 1 ? NU : NU + NV);
}

int faceIndex(int comp, ivec3 f) {
    ivec3 d = faceDims(comp);
    return faceBase(comp) + f.x + d.x * (f.y + d.y * f.z);
}

vec3 faceOffset(int comp) {
    return vec3(comp == 0 ? 0.0 : 0.5, comp == 1 ? 0.0 : 0.5, comp == 2 ? 0.0 : 0.5);
}

ivec3 axisVec(int comp) {
    return ivec3(comp == 0 ? 1 : 0, comp == 1 ? 1 : 0, comp == 2 ? 1 : 0);
}

void decodeFace(int i, out int comp, out ivec3 f) {
    if (i < NU) {
        comp = 0;
    } else if (i < NU + NV) {
        comp = 1;
        i -= NU;
    } else {
        comp = 2;
        i -= NU + NV;
    }
    ivec3 d = faceDims(comp);
    f = ivec3(i % d.x, (i / d.x) % d.y, i / (d.x * d.y));
}

ivec3 boxDims() {
    return G.boxMax.xyz - G.boxMin.xyz;
}

bool inBox(ivec3 c) {
    return all(greaterThanEqual(c, G.boxMin.xyz)) && all(lessThan(c, G.boxMax.xyz));
}

int boxIndex(ivec3 c) {
    ivec3 d = boxDims();
    ivec3 l = c - G.boxMin.xyz;
    return l.x + d.x * (l.y + d.y * l.z);
}

ivec3 sortBricks() {
    return (boxDims() + 3) >> 2;
}

int sortKeyCount() {
    ivec3 b = sortBricks();
    return b.x * b.y * b.z * 64;
}

int sortKey(ivec3 c) {
    ivec3 l = c - G.boxMin.xyz;
    ivec3 b = l >> 2;
    ivec3 i = l & 3;
    ivec3 nb = sortBricks();
    return ((b.x + nb.x * (b.y + nb.y * b.z)) << 6) | i.x | (i.y << 2) | (i.z << 4);
}

bool inInnerBox(vec3 x) {
    return all(greaterThanEqual(x, vec3(G.boxMin.xyz) + 2.0)) && all(lessThan(x, vec3(G.boxMax.xyz) - 2.0));
}

ivec3 boxCell(int t) {
    ivec3 d = boxDims();
    return G.boxMin.xyz + ivec3(t % d.x, (t / d.x) % d.y, t / (d.x * d.y));
}

bool faceInBox(int comp, ivec3 f) {
    return all(greaterThanEqual(f, G.boxMin.xyz)) && all(lessThan(f, G.boxMax.xyz + axisVec(comp)));
}

bool boxFace(int t, out int comp, out ivec3 f) {
    ivec3 d = boxDims();
    for (comp = 0; comp < 3; comp++) {
        ivec3 fd = d + axisVec(comp);
        int n = fd.x * fd.y * fd.z;
        if (t < n) {
            f = G.boxMin.xyz + ivec3(t % fd.x, (t / fd.x) % fd.y, t / (fd.x * fd.y));
            return true;
        }
        t -= n;
    }
    f = ivec3(0);
    return false;
}

int numEntities() {
    return G.caps.z;
}

bool entIsCell(int e) { return abs(G.ent[e * 3 + 2].w - 1.0) < 0.5; }
bool entIsPump(int e) { return abs(G.ent[e * 3 + 2].w - 2.0) < 0.5; }
bool entIsDrain(int e) { return abs(G.ent[e * 3 + 2].w - 3.0) < 0.5; }
bool entIsBox(int e) { return G.ent[e * 3 + 2].w < -1e-4; }
bool entIsContainer(int e) { return abs(G.ent[e * 3 + 2].w - 4.0) < 0.5; }
bool entIsExtra(int e) { return abs(G.ent[e * 3 + 2].w - 5.0) < 0.5; }
bool entIsPiston(int e) { return abs(G.ent[e * 3 + 2].w - 6.0) < 0.5; }
bool entIsCapsule(int e) { return abs(G.ent[e * 3 + 2].w - 7.0) < 0.5; }
bool entIsOutline(int e) { return abs(G.ent[e * 3 + 2].w - 8.0) < 0.5; }
bool entIsBody(int e) { return entIsCell(e) || entIsBox(e) || entIsContainer(e); }

struct Vessel {
    vec3 c;
    vec4 q;
    vec3 h;
    float wall;
    float floorTop;
};

Vessel vesselOf(int e) {
    Vessel s;
    s.c = G.ent[e * 3].xyz;
    vec3 qv = vec3(G.ent[e * 3].w, G.ent[e * 3 + 1].w, G.ent[e * 3 + 2].x);
    s.q = vec4(qv, sqrt(max(1.0 - dot(qv, qv), 0.0)));
    s.h = vec3(G.ent[e * 3 + 2].y, G.ent[e * 3 + 2].z, G.ent[e * 3 + 3].x);
    s.wall = G.ent[e * 3 + 3].y;
    s.floorTop = -s.h.y + G.ent[e * 3 + 3].z;
    return s;
}
vec3 entMin(int e) { return G.ent[e * 3].xyz; }
vec3 entMax(int e) { return G.ent[e * 3 + 1].xyz; }
vec3 entVel(int e) { return entIsBody(e) ? G.ent[e * 3 + 1].xyz : G.ent[e * 3 + 2].xyz; }

vec3 quatRotate(vec4 q, vec3 v) {
    vec3 t = 2.0 * cross(q.xyz, v);
    return v + q.w * t + cross(q.xyz, t);
}

bool vesselInCavity(Vessel s, vec3 l) {
    return abs(l.x) < s.h.x - s.wall && abs(l.z) < s.h.z - s.wall && l.y > s.floorTop;
}

bool vesselSolid(Vessel s, vec3 l, float pad) {
    vec3 h = s.h + pad;
    if (any(greaterThan(abs(l), h))) {
        return false;
    }
    return !(abs(l.x) < s.h.x - s.wall - pad && abs(l.z) < s.h.z - s.wall - pad && l.y > s.floorTop + pad);
}

bool vesselPrefersCavity(Vessel s, vec3 l) {
    float toOut = min(min(s.h.x - abs(l.x), s.h.z - abs(l.z)), min(s.h.y - l.y, l.y + s.h.y));
    float ix = abs(l.x) - (s.h.x - s.wall);
    float iz = abs(l.z) - (s.h.z - s.wall);
    float iy = s.floorTop - l.y;
    float toIn = max(max(ix, iz), iy);
    return toIn < toOut && l.y > -s.h.y + 0.5 * (s.floorTop + s.h.y);
}

bool vesselExit(Vessel s, vec3 l, float pad, bool cavity, out vec3 lp, out vec3 ln) {
    lp = l;
    ln = vec3(0.0, 1.0, 0.0);
    if (cavity) {
        float ex = s.h.x - s.wall - pad - 0.01;
        float ez = s.h.z - s.wall - pad - 0.01;
        float fy = s.floorTop + pad + 0.01;
        if (ex <= 0.0 || ez <= 0.0) {
            return false;
        }
        float dx = abs(l.x) - ex;
        float dz = abs(l.z) - ez;
        float dy = fy - l.y;
        lp = vec3(clamp(l.x, -ex, ex), max(l.y, fy), clamp(l.z, -ez, ez));
        if (dy >= dx && dy >= dz) {
            ln = vec3(0.0, 1.0, 0.0);
        } else if (dx >= dz) {
            ln = vec3(-sign(l.x), 0.0, 0.0);
        } else {
            ln = vec3(0.0, 0.0, -sign(l.z));
        }
        return true;
    }
    vec3 h = s.h + pad;
    vec3 d = h - abs(l);
    int a = d.x < d.y ? (d.x < d.z ? 0 : 2) : (d.y < d.z ? 1 : 2);
    ln = vec3(0.0);
    ln[a] = l[a] >= 0.0 ? 1.0 : -1.0;
    lp[a] = ln[a] * (h[a] + 0.01);
    return true;
}

bool insideVesselCavity(vec3 p) {
    for (int e = 0; e < MAX_ENTITIES; e++) {
        if (e >= G.caps.z) {
            break;
        }
        if (entIsContainer(e)) {
            Vessel s = vesselOf(e);
            if (vesselInCavity(s, quatRotate(vec4(-s.q.xyz, s.q.w), p - s.c))) {
                return true;
            }
        }
    }
    return false;
}

bool entInside(int e, vec3 p, float pad, out vec3 surface, out vec3 normal) {
    surface = p;
    normal = vec3(0.0, 1.0, 0.0);
    if (entIsPump(e) || entIsDrain(e) || entIsExtra(e) || entIsOutline(e)) {
        return false;
    }
    if (entIsCapsule(e)) {
        vec3 a = G.ent[e * 3].xyz;
        vec3 ab = G.ent[e * 3 + 1].xyz - a;
        float r = G.ent[e * 3].w + pad;
        float t = clamp(dot(p - a, ab) / max(dot(ab, ab), 1e-6), 0.0, 1.0);
        vec3 c = a + ab * t;
        vec3 d = p - c;
        float l2 = dot(d, d);
        if (l2 >= r * r) {
            return false;
        }
        float l = sqrt(l2);
        normal = l > 1e-5 ? d / l : vec3(0.0, 1.0, 0.0);
        surface = c + normal * (r + 0.01);
        return true;
    }
    if (entIsContainer(e)) {
        Vessel s = vesselOf(e);
        vec3 l = quatRotate(vec4(-s.q.xyz, s.q.w), p - s.c);
        vec3 lp;
        vec3 ln;
        if (!vesselSolid(s, l, pad) || !vesselExit(s, l, pad, vesselPrefersCavity(s, l), lp, ln)) {
            return false;
        }
        surface = s.c + quatRotate(s.q, lp);
        normal = quatRotate(s.q, ln);
        return true;
    }
    if (entIsBody(e)) {
        vec3 c = G.ent[e * 3].xyz;
        vec4 q;
        vec3 h;
        if (entIsBox(e)) {
            vec3 qv = vec3(G.ent[e * 3].w, G.ent[e * 3 + 1].w, G.ent[e * 3 + 2].x);
            q = vec4(qv, sqrt(max(1.0 - dot(qv, qv), 0.0)));
            h = vec3(G.ent[e * 3 + 2].y, G.ent[e * 3 + 2].z, -G.ent[e * 3 + 2].w) + pad;
        } else {
            q = vec4(G.ent[e * 3].w, G.ent[e * 3 + 1].w, G.ent[e * 3 + 2].x, G.ent[e * 3 + 2].y);
            h = vec3(G.ent[e * 3 + 2].z + pad);
        }
        vec3 l = quatRotate(vec4(-q.xyz, q.w), p - c);
        vec3 d = h - abs(l);
        if (any(lessThan(d, vec3(0.0)))) {
            return false;
        }
        int a = d.x < d.y ? (d.x < d.z ? 0 : 2) : (d.y < d.z ? 1 : 2);
        vec3 n = vec3(0.0);
        n[a] = l[a] >= 0.0 ? 1.0 : -1.0;
        vec3 ls = l;
        ls[a] = n[a] * (h[a] + 0.01);
        surface = c + quatRotate(q, ls);
        normal = quatRotate(q, n);
        return true;
    }
    vec3 lo = entMin(e) - pad;
    vec3 hi = entMax(e) + pad;
    if (any(lessThan(p, lo)) || any(greaterThan(p, hi))) {
        return false;
    }
    vec3 dLo = p - lo;
    vec3 dHi = hi - p;
    int axis = 0;
    float best = 1e9;
    float dir = 1.0;
    for (int a = 0; a < 3; a++) {
        if (dLo[a] < best) { best = dLo[a]; axis = a; dir = -1.0; }
        if (dHi[a] < best) { best = dHi[a]; axis = a; dir = 1.0; }
    }
    surface = p;
    surface[axis] = dir > 0.0 ? hi[axis] + 0.01 : lo[axis] - 0.01;
    normal = vec3(0.0);
    normal[axis] = dir;
    return true;
}

bool insideBodyCell(vec3 p) {
    vec3 s;
    vec3 n;
    for (int e = 0; e < numEntities(); e++) {
        if (entIsBody(e) && entInside(e, p, 0.0, s, n)) {
            return true;
        }
    }
    return false;
}

int entityAt(vec3 p) {
    vec3 s;
    vec3 n;
    for (int e = 0; e < numEntities(); e++) {
        if (entInside(e, p, 0.0, s, n)) {
            return e;
        }
    }
    return -1;
}

uint hash(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return x;
}

float rand(inout uint state) {
    state = hash(state + 0x9e3779b9u);
    return float(state >> 8) * (1.0 / 16777216.0);
}

vec3 randInSphere(inout uint state) {
    for (int i = 0; i < 8; i++) {
        vec3 p = vec3(rand(state), rand(state), rand(state)) * 2.0 - 1.0;
        if (dot(p, p) <= 1.0) {
            return p;
        }
    }
    return vec3(0.0);
}

float clampPhi(float v, float lo, float hi) {
    return clamp((v - lo) / max(hi - lo, 1e-6), 0.0, 1.0);
}

int fineIndex(ivec3 p) {
    return p.x + G.fine.x * (p.y + G.fine.y * p.z);
}

bool inFine(ivec3 p) {
    return all(greaterThanEqual(p, G.fineBoxMin.xyz)) && all(lessThan(p, G.fineBoxMax.xyz));
}

uint packNormal(vec3 n, bool flag) {
    n /= abs(n.x) + abs(n.y) + abs(n.z);
    vec2 e = n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    uvec2 q = uvec2(clamp(e * 0.5 + 0.5, 0.0, 1.0) * 32767.0 + 0.5);
    return q.x | (q.y << 15) | (flag ? 0x40000000u : 0u);
}

vec3 unpackNormal(uint v, out bool flag) {
    flag = (v & 0x40000000u) != 0u;
    vec2 e = vec2(float(v & 0x7FFFu), float((v >> 15) & 0x7FFFu)) / 32767.0 * 2.0 - 1.0;
    vec3 n = vec3(e, 1.0 - abs(e.x) - abs(e.y));
    if (n.z < 0.0) {
        n.xy = (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    }
    return normalize(n);
}
