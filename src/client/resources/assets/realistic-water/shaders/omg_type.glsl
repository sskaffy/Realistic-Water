uint omgType(int k, ivec3 C) {
    return omgIn(k, C) ? mgType[omgIndex(k, C)] : OMG_AIR;
}
