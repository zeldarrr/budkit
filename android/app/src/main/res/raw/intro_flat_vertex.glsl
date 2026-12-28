#version 300 es
uniform mat4 model;
uniform mat4 camera;

out vec2 at;

void main() {
    // the four corners of a square
    at = vec2(gl_VertexID % 2, gl_VertexID / 2) * 2.0 - 1.0;
    gl_Position = camera * model * vec4(at, 0.0, 1.0);
}
