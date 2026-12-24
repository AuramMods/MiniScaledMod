#version 150
in vec3 Position;
uniform mat4 InverseClip;
out vec3 ray;

void main() {
    gl_Position = vec4(Position, 1.0);
    vec4 a = InverseClip * vec4(Position.xy, -1.0, 1.0);
    vec4 b = InverseClip * vec4(Position.xy,  0.0, 1.0);
    ray = b.xyz * a.w - a.xyz * b.w;
}
