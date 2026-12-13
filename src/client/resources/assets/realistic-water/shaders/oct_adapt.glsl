#define MERGE_MASS 8.0

bool adaptMergeZone(ivec3 c) {
    if (!inBox(c) || octFineType(c) != CELL_FLUID || octLeafLevel(c) < 1) {
        return false;
    }
    for (int f = 0; f < 6; f++) {
        ivec3 dir = ivec3(0);
        dir[f >> 1] = (f & 1) == 0 ? -1 : 1;
        ivec3 n = c + dir;
        if (!inBox(n) || octFineType(n) != CELL_FLUID || octLeafLevel(n) < 1) {
            return false;
        }
    }
    return true;
}

bool adaptSplitZone(ivec3 c) {
    return !inBox(c) || octFineType(c) != CELL_FLUID || octLeafLevel(c) < 1;
}

uint adaptBin(ivec3 c) {
    return uint(octIndex(1, octOf(c, 1)) - octOffset(1));
}
