#define TILE_LIST_START 16

ivec3 tileDims() {
    return (G.boxMax.xyz - G.boxMin.xyz + 7) >> 3;
}

int tileOf(ivec3 c) {
    ivec3 t = (c - G.boxMin.xyz) >> 3;
    ivec3 d = tileDims();
    return t.x + d.x * (t.y + d.y * t.z);
}

ivec3 tileOrigin(int tile) {
    ivec3 d = tileDims();
    return G.boxMin.xyz + ivec3(tile % d.x, (tile / d.x) % d.y, tile / (d.x * d.y)) * 8;
}

#ifndef TILES_NO_LIST

bool tileCell(int t, out ivec3 c) {
    c = ivec3(0);
    uint k = uint(t) >> 9;
    if (k >= tiles[0]) {
        return false;
    }
    int l = t & 511;
    c = tileOrigin(int(tiles[TILE_LIST_START + k])) + ivec3(l & 7, (l >> 3) & 7, l >> 6);
    return all(lessThan(c, G.boxMax.xyz));
}
#endif
