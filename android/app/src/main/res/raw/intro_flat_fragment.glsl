#version 300 es
precision highp float;

const int SHADOW = 0;
const int RAYS = 1;
const int HALO = 2;

uniform int kind;
uniform vec3 color;
uniform vec3 color2;
uniform float strength;
uniform float time;
// 0 to add light to what's behind, 1 to cover it: light doesn't show on a white page
uniform float cover;
in vec2 at;
out vec4 result;

float noise(float x) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(fract(sin(i * 12.9898) * 43758.5453), fract(sin((i + 1.0) * 12.9898) * 43758.5453), f);
}

void main() {
    float d = length(at);
    if (kind == SHADOW) {
        float a = strength * exp(-d * d * 4.5) * smoothstep(1.0, 0.6, d);
        result = vec4(0.0, 0.0, 0.0, a);
    } else if (kind == HALO) {
        float a = strength * exp(-d * d * 5.0) * smoothstep(1.0, 0.5, d);
        result = vec4(mix(color, color2, clamp(at.x * 0.5 + 0.5, 0.0, 1.0)) * a, a * cover);
    } else {
        // from the bottom of the square, opening upwards
        float up = at.y * 0.5 + 0.5;
        float angle = at.x / (0.24 + 0.76 * up);
        float beams = 0.35 + 0.65 * noise(angle * 7.0 + time * 0.7) * noise(angle * 13.0 - time * 1.1 + 40.0) * 2.0;
        float a = beams * smoothstep(1.0, 0.25, abs(angle)) * pow(1.0 - up, 1.7) * smoothstep(0.0, 0.05, up) * strength;
        result = vec4(mix(color, color2, clamp(angle * 0.5 + 0.5, 0.0, 1.0)) * a, a * cover);
    }
}
