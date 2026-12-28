#version 300 es
layout(location = 0) in vec3 place;
layout(location = 1) in vec3 normal;
layout(location = 2) in float light;

uniform mat4 model;
uniform mat4 camera;
uniform mat3 normals;
uniform float size;

out vec3 local;
out vec3 world;
out vec3 facing;
out float openness;

void main() {
    local = place * size;
    vec4 at = model * vec4(local, 1.0);
    world = at.xyz;
    facing = normals * normal;
    openness = light;
    gl_Position = camera * at;
}
