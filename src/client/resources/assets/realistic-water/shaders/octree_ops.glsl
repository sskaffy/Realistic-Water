
bool octOkAt(int l, ivec3 C) {
    return octIn(l, C) && octOk[octIndex(l, C)] != 0u;
}

uint octFineType(ivec3 c) {
    return inBox(c) ? (cellFlags[cellIndex(c)] & 0xFFu) : CELL_AIR;
}

int octLeafLevel(ivec3 c) {
    int l = 0;
    while (l + 1 < OCT_LEVELS && octOkAt(l + 1, octOf(c, l + 1))) {
        l++;
    }
    return l;
}

#ifndef OCT_VALUE
#define OCT_VALUE(i) 0.0
#endif

void octStencil(int l, ivec3 C, out float diag, out float offSum) {
    diag = 0.0;
    offSum = 0.0;
    if (l == 0) {
        ivec3 c = octFine(0, C);
        for (int k = 0; k < 6; k++) {
            ivec3 dir = ivec3(0);
            dir[k >> 1] = (k & 1) == 0 ? -1 : 1;
            ivec3 n = c + dir;
            uint t = octFineType(n);
            if (t == CELL_SOLID) {
                continue;
            }
            if (t != CELL_FLUID) {
                diag += 1.0;
                continue;
            }
            int nl = octLeafLevel(n);
            if (nl == 0) {
                diag += 1.0;
                offSum += OCT_VALUE(octIndex(0, octOf(n, 0)));
            } else {
                float coef = 2.0 / (1.0 + float(1 << nl));
                diag += coef;
                offSum += coef * OCT_VALUE(octIndex(nl, octOf(n, nl)));
            }
        }
        return;
    }
    float s = float(1 << l);
    for (int k = 0; k < 6; k++) {
        int axis = k >> 1;
        int sgn = (k & 1) == 0 ? -1 : 1;
        ivec3 dir = ivec3(0);
        dir[axis] = sgn;
        ivec3 N = C + dir;
        if (l + 1 < OCT_LEVELS && octOkAt(l + 1, N >> 1)) {
            float coef = s / 1.5;
            diag += coef;
            offSum += coef * OCT_VALUE(octIndex(l + 1, N >> 1));
        } else if (octOkAt(l, N)) {
            diag += s;
            offSum += s * OCT_VALUE(octIndex(l, N));
        } else {
            float coef = s / 3.0;
            ivec3 base = N * 2 + ivec3(axis == 0 && sgn < 0 ? 1 : 0, axis == 1 && sgn < 0 ? 1 : 0, axis == 2 && sgn < 0 ? 1 : 0);
            for (int j = 0; j < 4; j++) {
                ivec3 o = ivec3(0);
                int a1 = (axis + 1) % 3;
                int a2 = (axis + 2) % 3;
                o[a1] = j & 1;
                o[a2] = j >> 1;
                diag += coef;
                offSum += coef * OCT_VALUE(octIndex(l - 1, base + o));
            }
        }
    }
}
