#version 300 es
precision highp float;

// what is drawn
const int CASE = 0;
const int BUD = 1;
const int TIP = 2;
const int PEBBLE = 3;
const int SHELL = 4;
const int WHITE = 5;
const int RUBBER = 6;
const int GLASS = 7;
const int VENT = 8;
const int METAL = 9;
const int DARK = 10;
const int LETTER = 11;
const int GOLD = 12;

// where the ear tip is on the bud: the same as in tools/intro_models.py
const vec3 TIP_PLACE = vec3(0.70, -0.25, 0.785);
const vec3 TIP_OUT = normalize(vec3(0.67, -0.22, 0.71));
const vec3 TIP_RIGHT = normalize(cross(vec3(0.0, 1.0, 0.0), TIP_OUT));
const vec3 TIP_UP = cross(TIP_OUT, TIP_RIGHT);

uniform int kind;
uniform vec3 eye;
uniform vec3 color;
// the two colors of the theme that light everything from behind
uniform vec3 rimLeft;
uniform vec3 rimRight;
// what comes out of the case
uniform vec3 glow;
uniform vec3 glowPlace;
uniform vec4 led;
uniform float opacity;

in vec3 local;
in vec3 world;
in vec3 facing;
in float openness;

out vec4 result;

float edge(float distance) {
    float width = fwidth(distance);
    return 1.0 - smoothstep(-width, width, distance);
}

float pill(vec2 at, vec2 a, vec2 b, float radius) {
    vec2 d = b - a;
    return length(at - a - d * clamp(dot(at - a, d) / dot(d, d), 0.0, 1.0)) - radius;
}

float capsule(vec3 at, vec3 a, vec3 b, float radius) {
    vec3 d = b - a;
    return length(at - a - d * clamp(dot(at - a, d) / dot(d, d), 0.0, 1.0)) - radius;
}

// a fine metal mesh: where the wires are, and how much they shine
vec2 woven(vec2 at) {
    vec2 cell = abs(fract(mat2(0.7071, 0.7071, -0.7071, 0.7071) * at * 27.0) - 0.5);
    float wire = smoothstep(0.30, 0.40, max(cell.x, cell.y));
    // too small to be seen from far away: its average, instead of dots that blink
    wire = mix(wire, 0.36, smoothstep(0.25, 0.70, (fwidth(at.x) + fwidth(at.y)) * 27.0));
    return vec2(wire, 0.15 + 0.55 * wire);
}

// a lamp of a photo studio, seen in a reflection
float lamp(vec3 ray, vec3 direction, vec3 side, vec2 size, float blur) {
    float front = dot(ray, direction);
    if (front <= 0.0) return 0.0;
    vec3 up = cross(direction, side);
    vec2 at = abs(vec2(dot(ray, side), dot(ray, up)) / front) - size;
    return (1.0 - smoothstep(-blur, blur, at.x)) * (1.0 - smoothstep(-blur, blur, at.y));
}

vec3 studio(vec3 ray, float roughness) {
    float blur = 0.06 + roughness * 0.9;
    vec3 room = mix(vec3(0.04, 0.04, 0.05), vec3(0.55, 0.57, 0.64), smoothstep(-0.7, 0.9, ray.y));
    float top = lamp(ray, normalize(vec3(0.0, 0.92, 0.40)), vec3(1.0, 0.0, 0.0), vec2(0.95, 0.40), blur);
    float left = lamp(ray, normalize(vec3(-0.86, 0.18, 0.48)), normalize(vec3(0.48, 0.0, 0.86)), vec2(0.20, 1.15), blur);
    float right = lamp(ray, normalize(vec3(0.90, 0.10, 0.42)), normalize(vec3(0.42, 0.0, -0.90)), vec2(0.13, 1.15), blur);
    return room + vec3(3.6) * top + mix(vec3(3.6), rimLeft * 6.0, 0.4) * left + mix(vec3(2.8), rimRight * 5.0, 0.4) * right;
}

void main() {
    vec3 n = normalize(facing);
    vec3 toEye = normalize(eye - world);
    if (dot(n, toEye) < 0.0) n = normalize(n - 1.02 * dot(n, toEye) * toEye);

    vec3 albedo = color;
    float roughness = 0.16;
    float metal = 0.0;
    float shine = 1.0;
    vec3 emitted = vec3(0.0);
    float light = openness;

    if (kind == CASE || kind == SHELL) {
        // the light in front
        float d = length(local.xy - vec2(0.0, 0.30));
        float inside = edge(max(d - 0.05, 0.5 - local.z));
        albedo = mix(albedo, vec3(0.03), inside);
        emitted += led.rgb * led.a * (inside * 0.9 + 0.35 * exp(-d * d * 70.0) * step(0.5, local.z));
        if (kind == CASE) {
            // the hinge behind, and on the edges that touch each other
            vec2 seam = local.xy - vec2(0.0, 0.87);
            float hinge = length(max(abs(local.xy - vec2(0.0, 0.97)) - vec2(1.24, 0.15), 0.0)) - 0.13;
            float under = length(max(abs(vec2(local.x, local.z + 1.15)) - vec2(1.24, seam.y > 0.0 ? 0.21 : 0.06), 0.0)) - 0.13;
            metal = edge(min(max(hinge, local.z + 1.0), max(under, abs(seam.y) - 0.04)));
            // a thin line follows the edge of both halves
            vec2 corner = max((abs(local.xz) - vec2(3.10 - 1.24, 0.03)) / vec2(1.24, 1.06), 0.0);
            float line = abs(length(corner) - 0.885) - 0.0035;
            albedo *= 1.0 - 0.30 * edge(max(line, abs(seam.y) - 0.03)) * (1.0 - metal);
            // where a strap goes, and the plug
            float strap = pill(local.zy, vec2(0.0, -0.25), vec2(0.0, 0.25), 0.20);
            float hole = pill(vec2(local.z, abs(local.y)), vec2(0.0, 0.21), vec2(0.0, 0.25), 0.12);
            metal += edge(max(strap, 2.8 - local.x));
            hole = max(hole, 2.8 - local.x);
            hole = edge(min(hole, max(pill(local.xz, vec2(-0.29, 0.0), vec2(0.29, 0.0), 0.16), local.y + 2.0)));
            albedo = mix(albedo, vec3(0.02), hole);
            metal *= 1.0 - hole;
        }
    } else if (kind == BUD) {
        // the sensors that see the ear
        float window = max(pill(local.xy, vec2(-0.345, 0.415), vec2(-0.195, 0.315), 0.115), 0.05 - local.z);
        window = min(window, capsule(local, vec3(0.60, -0.57, 0.00), vec3(0.86, -0.25, 0.10), 0.10));
        float black = edge(window);
        // the grids of the microphones: outside, and on top
        float outer = max(pill(local.xy, vec2(-0.205, 0.40), vec2(-0.305, 0.01), 0.175), local.z + 0.40);
        float upper = max(pill(local.xz, vec2(-0.15, 0.10), vec2(0.15, 0.13), 0.135), 0.5 - local.y);
        float vent = edge(min(outer, upper));
        // the contacts at the end of the stem, and what listens to the voice between them. It's unrolled, to follow its curve
        vec2 around = local.xz - vec2(-0.27, -0.86);
        vec2 front = vec2(atan(around.x, around.y) * 0.337, local.y);
        vec2 behind = vec2(atan(around.x, -around.y) * 0.337, local.y);
        float contact = min(pill(front, vec2(-0.11, -2.115), vec2(0.24, -2.115), 0.066), pill(behind, vec2(-0.17, -2.115), vec2(0.09, -2.115), 0.066));
        metal = edge(contact);
        float hole = edge(pill(behind, vec2(-0.10, -2.115), vec2(0.03, -2.115), 0.026));
        // where the fingers press
        float press = edge(pill(front, vec2(0.63, -1.53), vec2(0.63, -0.98), 0.12));
        albedo *= 1.0 - 0.07 * press;
        // both halves of the shell meet there
        float seam = abs(dot(local, vec3(0.26, -0.06, 1.0)) - 0.02) - 0.004;
        albedo *= 1.0 - 0.25 * edge(seam) * step(-0.75, local.y);

        albedo = mix(albedo, vec3(0.012, 0.012, 0.015), black);
        roughness = mix(roughness, 0.10, black);
        albedo = mix(albedo, vec3(0.02), hole);
        metal *= 1.0 - hole;
        shine = 1.0 - 0.25 * black;
        vec2 wires = woven(outer < upper ? local.xy : local.xz);
        albedo = mix(albedo, mix(vec3(0.004), vec3(0.066), wires.x), vent);
        shine = mix(shine, wires.y, vent);
        roughness = mix(roughness, 0.35, vent);
    } else if (kind == TIP) {
        roughness = 0.46;
        shine = 0.55;
        vec3 at = (local - TIP_PLACE) * mat3(TIP_RIGHT, TIP_UP, TIP_OUT);
        // a fine grid at the bottom of the hole
        vec2 oval = mat2(0.9135, 0.4067, -0.4067, 0.9135) * at.xy;
        float bottom = edge(max(length(oval / vec2(0.80, 1.22)) - 0.225, at.z - 0.14));
        vec2 wires = woven(at.xy);
        albedo = mix(albedo, mix(vec3(0.004), vec3(0.066), wires.x), bottom);
        shine = mix(shine, wires.y, bottom);
    } else if (kind == RUBBER) {
        roughness = 0.46;
        shine = 0.55;
    } else if (kind == GLASS) {
        roughness = 0.10;
        shine = 0.8;
    } else if (kind == VENT) {
        // from its most open side
        vec3 a = abs(n);
        vec2 wires = woven(a.x > a.y && a.x > a.z ? local.zy : a.y > a.z ? local.xz : local.xy);
        albedo = mix(vec3(0.004), albedo * 2.2, wires.x);
        roughness = 0.35;
        shine = wires.y;
    } else if (kind == METAL || kind == GOLD) {
        roughness = 0.24;
    } else if (kind == DARK) {
        roughness = 0.8;
        shine = 0.2;
    } else if (kind == PEBBLE) {
        roughness = 0.22;
    }

    if (kind == METAL || kind == GOLD) {
        metal = 1.0;
    } else if (metal > 0.0) {
        albedo = mix(albedo, vec3(0.62, 0.63, 0.66), metal);
        roughness = mix(roughness, 0.24, metal);
    }

    // the light of the room, softer in the hollows
    vec3 key = normalize(vec3(-0.38, 0.52, 0.76));
    float wrapped = clamp((dot(n, key) + 0.40) / 1.40, 0.0, 1.0);
    vec3 diffuse = mix(vec3(0.27, 0.27, 0.30), vec3(0.38, 0.39, 0.43), 0.5 + 0.5 * n.y) + vec3(0.62, 0.61, 0.60) * wrapped * wrapped;

    float facingEye = clamp(dot(n, toEye), 0.0, 1.0);
    // what is soft lets some light through
    diffuse += 0.14 * facingEye;
    if (kind == TIP || kind == RUBBER) diffuse = mix(diffuse, vec3(0.80, 0.81, 0.86), 0.35);
    if (kind == PEBBLE) diffuse += 0.30 * pow(1.0 - facingEye, 2.0);

    float grazing = pow(1.0 - facingEye, 5.0);
    vec3 mirror = studio(reflect(-toEye, n), roughness);
    vec3 f0 = mix(vec3(0.045), albedo, metal);
    vec3 fresnel = f0 + (max(vec3(1.0 - roughness), f0) - f0) * grazing;

    vec3 rim = rimLeft * pow(clamp(dot(n, normalize(vec3(-0.80, 0.05, -0.50))), 0.0, 1.0), 1.4)
        + rimRight * pow(clamp(dot(n, normalize(vec3(0.80, 0.00, -0.50))), 0.0, 1.0), 1.4);

    vec3 toGlow = glowPlace - world;
    float far = length(toGlow);
    float reached = clamp(dot(n, toGlow / far) * 0.7 + 0.3, 0.0, 1.0) / (1.0 + 0.55 * far * far);

    float hollow = light * light;
    vec3 lit = albedo * (1.0 - metal) * (diffuse * hollow + glow * reached * 3.0);
    lit += mirror * fresnel * shine * mix(0.2, 1.0, hollow);
    lit += rim * mix(albedo, vec3(1.0), 0.4) * 1.3 * hollow;
    lit += emitted;

    // bright parts keep their shape instead of becoming flat white, and the screen expects its own curve
    lit = lit * (1.0 + lit * 0.10) / (1.0 + lit * 0.45);
    result = vec4(pow(clamp(lit * 1.32, 0.0, 1.0), vec3(0.4545)), 1.0) * opacity;
}
