shared float octSums[256];

bool octLeaf(out int l, out ivec3 C, out int idx) {
    uint t = GID_U;
    l = 0;
    C = ivec3(0);
    idx = 0;
    if (t >= list[0]) {
        return false;
    }
    uint e = list[OCT_LIST + t];
    l = octLevelOf(e);
    idx = octIdxOf(e);
    C = octCoord(l, idx - octOffset(l));
    return true;
}

void octPartial(float v) {
    uint t = gl_LocalInvocationID.x;
    octSums[t] = v;
    barrier();
    for (uint s = 128u; s > 0u; s >>= 1) {
        if (t < s) {
            octSums[t] += octSums[t + s];
        }
        barrier();
    }
    if (t == 0u) {
        partials[gl_WorkGroupID.x + gl_WorkGroupID.y * gl_NumWorkGroups.x] = octSums[0];
    }
}
