#define OMG_AIR 0u
#define OMG_WATER 1u
#define OMG_SOLID 2u

ivec3 omgDims(int k) {
    return (boxDims() + (1 << k) - 1) >> k;
}

int omgCells(int k) {
    ivec3 d = omgDims(k);
    return d.x * d.y * d.z;
}

int omgOffset(int k) {
    int o = 0;
    for (int j = 1; j < k; j++) {
        o += omgCells(j);
    }
    return o;
}

bool omgIn(int k, ivec3 C) {
    return all(greaterThanEqual(C, ivec3(0))) && all(lessThan(C, omgDims(k)));
}

int omgIndex(int k, ivec3 C) {
    ivec3 d = omgDims(k);
    return omgOffset(k) + C.x + d.x * (C.y + d.y * C.z);
}

ivec3 omgCoord(int k, int t) {
    ivec3 d = omgDims(k);
    return ivec3(t % d.x, (t / d.x) % d.y, t / (d.x * d.y));
}
