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
const vec3 TIP_PLACE = vec3(0.50, -0.29, 0.50);
const vec3 TIP_OUT = normalize(vec3(0.60, -0.27, 0.75));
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
        // the light in front, and the hinge behind
        if (local.z > 0.5) {
            float d = length(local.xy - vec2(0.0, 0.30));
            float inside = edge(d - 0.05);
            albedo = mix(albedo, vec3(0.03), inside);
            emitted += led.rgb * led.a * (inside * 0.9 + 0.35 * exp(-d * d * 70.0));
        }
        if (kind == CASE && local.z < -0.6) {
            float d = max(abs(local.x) - 0.98, abs(local.y - 0.90) - 0.16);
            metal = edge(d);
        }
    } else if (kind == BUD) {
        float side = local.z;
        float window = 1.0;
        if (side > 0.0) window = pill(local.xy, vec2(-0.44, 0.33), vec2(-0.32, 0.25), 0.088);
        else window = pill(local.xy, vec2(-0.30, 0.34), vec2(0.06, 0.40), 0.075);
        float black = edge(window);
        albedo = mix(albedo, vec3(0.015, 0.016, 0.02), black);
        roughness = mix(roughness, 0.10, black);
        shine = 1.0 - 0.72 * black;
        // the contacts at the end of the stem
        float contact = max(pill(local.xy, vec2(-0.12, -2.255), vec2(0.16, -2.255), 0.055), -side);
        metal = edge(contact);
        // where the stem meets the microphone
        float hole = side < 0.0 ? pill(local.xy, vec2(0.02, -0.52), vec2(0.02, -0.40), 0.035) : 1.0;
        albedo = mix(albedo, vec3(0.03), edge(hole));
    } else if (kind == TIP) {
        roughness = 0.46;
        shine = 0.55;
        vec3 at = (local - TIP_PLACE) * mat3(TIP_RIGHT, TIP_UP, TIP_OUT);
        float inside = length(at.xy / vec2(0.80, 1.12)) - 0.172;
        float deep = edge(max(inside, at.z - 0.30));
        vec2 cell = fract(at.xy * 26.0) - 0.5;
        float mesh = smoothstep(0.20, 0.34, length(cell));
        float bottom = edge(max(inside, at.z - 0.20));
        albedo = mix(albedo, vec3(0.30, 0.31, 0.34), deep);
        albedo = mix(albedo, mix(vec3(0.02), vec3(0.34, 0.36, 0.40), mesh), bottom);
    } else if (kind == RUBBER) {
        roughness = 0.46;
        shine = 0.55;
    } else if (kind == GLASS) {
        roughness = 0.10;
        shine = 0.8;
    } else if (kind == VENT) {
        // a fine metal mesh, seen from its most open side
        vec3 a = abs(n);
        vec2 at = a.x > a.y && a.x > a.z ? local.zy : a.y > a.z ? local.xz : local.xy;
        vec2 cell = abs(fract(mat2(0.7071, 0.7071, -0.7071, 0.7071) * at * 27.0) - 0.5);
        float wire = smoothstep(0.30, 0.40, max(cell.x, cell.y));
        // too small to be seen from far away: its average, instead of dots that blink
        wire = mix(wire, 0.36, smoothstep(0.25, 0.70, (fwidth(at.x) + fwidth(at.y)) * 27.0));
        albedo = mix(vec3(0.004), albedo * 2.2, wire);
        roughness = 0.35;
        shine = 0.15 + 0.55 * wire;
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
        albedo = mix(albedo, vec3(0.80, 0.81, 0.84), metal);
        roughness = mix(roughness, 0.42, metal);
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
