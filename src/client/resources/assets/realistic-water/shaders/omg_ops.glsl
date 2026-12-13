#include "omg_type.glsl"

void omgStencil(int k, ivec3 C, out float count, out float nsum) {
    count = 0.0;
    nsum = 0.0;
    for (int f = 0; f < 6; f++) {
        ivec3 dir = ivec3(0);
        dir[f >> 1] = (f & 1) == 0 ? -1 : 1;
        ivec3 N = C + dir;
        uint ty = omgType(k, N);
        if (ty == OMG_SOLID) {
            continue;
        }
        count += 1.0;
        if (ty == OMG_WATER) {
            nsum += mgX[omgIndex(k, N)];
        }
    }
}

// residual b - A x of a water cell
float omgResidual(int k, ivec3 C) {
    float count;
    float nsum;
    omgStencil(k, C, count, nsum);
    float c = float(1 << k);
    int i = omgIndex(k, C);
    return mgB[i] - c * (count * mgX[i] - nsum);
}
