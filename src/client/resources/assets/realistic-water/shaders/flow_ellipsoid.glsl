vec2 ellipsoidHit() {
    vec3 d = normalize(vWorld);
    vec3 oc = -vCenter;
    vec3 o = vec3(dot(vM0, oc), dot(vM1, oc), dot(vM2, oc));
    vec3 dd = vec3(dot(vM0, d), dot(vM1, d), dot(vM2, d));
    float a = dot(dd, dd);
    float b = dot(o, dd);
    float c = dot(o, o) - 1.0;
    float disc = b * b - a * c;
    if (disc <= 0.0 || a < 1e-12) {
        return vec2(-1.0);
    }
    float s = sqrt(disc);
    return vec2((-b - s) / a, (-b + s) / a);
}
