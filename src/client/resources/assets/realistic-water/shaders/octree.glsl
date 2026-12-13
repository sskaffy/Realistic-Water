#define OCT_LEVELS 4

ivec3 octDims(int l) {
    return (boxDims() + (1 << l) - 1) >> l;
}

int octCells(int l) {
    ivec3 d = octDims(l);
    return d.x * d.y * d.z;
}

int octOffset(int l) {
    int o = 0;
    for (int k = 0; k < l; k++) {
        o += octCells(k);
    }
    return o;
}

int octTotal() {
    return octOffset(OCT_LEVELS);
}

bool octIn(int l, ivec3 C) {
    return all(greaterThanEqual(C, ivec3(0))) && all(lessThan(C, octDims(l)));
}

int octIndex(int l, ivec3 C) {
    ivec3 d = octDims(l);
    return octOffset(l) + C.x + d.x * (C.y + d.y * C.z);
}

ivec3 octCoord(int l, int t) {
    ivec3 d = octDims(l);
    return ivec3(t % d.x, (t / d.x) % d.y, t / (d.x * d.y));
}

ivec3 octOf(ivec3 c, int l) {
    return (c - G.boxMin.xyz) >> l;
}

ivec3 octFine(int l, ivec3 C) {
    return G.boxMin.xyz + (C << l);
}

uint octPack(int l, int idx) {
    return uint(idx) | (uint(l) << 30);
}

int octLevelOf(uint e) {
    return int(e >> 30);
}

int octIdxOf(uint e) {
    return int(e & 0x3FFFFFFFu);
}

#define OCT_LIST 16
