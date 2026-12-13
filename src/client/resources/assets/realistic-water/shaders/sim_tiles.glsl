#define SIM_TILE_LIST 16

ivec3 simTileDims() {
    return (G.dims.xyz + 7) >> 3;
}

ivec3 simTileOrigin(int tile) {
    ivec3 d = simTileDims();
    return ivec3(tile % d.x, (tile / d.x) % d.y, tile / (d.x * d.y)) * 8;
}

bool simTileCell(int t, out ivec3 c) {
    c = ivec3(0);
    uint k = uint(t) >> 9;
    if (k >= simTiles[0]) {
        return false;
    }
    int l = t & 511;
    c = simTileOrigin(int(simTiles[SIM_TILE_LIST + k])) + ivec3(l & 7, (l >> 3) & 7, l >> 6);
    return inBox(c);
}
