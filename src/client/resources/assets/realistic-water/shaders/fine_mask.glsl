bool outsideWideMask(ivec3 p) {
    ivec3 bd = G.fineBoxMax.xyz - G.fineBoxMin.xyz;
    ivec3 l = p - G.fineBoxMin.xyz;
    ivec3 nb = (bd + ivec3(7, 7, 3)) / ivec3(8, 8, 4);
    return wideMask[(l.x >> 3) + nb.x * ((l.y >> 3) + nb.y * (l.z >> 2))] == 0u;
}
