#version 150
in vec3 ray;
uniform vec3 Weather;
uniform vec3 SkyColor;
out vec4 color;

void main() {
    vec3 direction = normalize(ray);
    float angle = Weather.x * 6.2831853;
    float alignment = dot(direction, vec3(-sin(angle), cos(angle), 0.0));
    float disc = smoothstep(0.995, 0.996, abs(alignment)) * (1.0 - Weather.y);
    vec3 light = alignment > 0.0 ? vec3(1.0, 0.93, 0.74) : vec3(0.85, 0.90, 0.99);
    float rain = 0.0;
    if (Weather.y > 0.0) {
        vec2 uv = vec2(atan(direction.x, direction.z) * (192.0 / 6.2831853), direction.y * 5.0);
        float phase = fract(sin(floor(uv.x) * 12.9898) * 43758.5453);
        float streak = abs(fract(uv.x) - 0.5);
        rain = Weather.y * 0.35 * (1.0 - smoothstep(0.015, 0.06, streak))
             * (1.0 - smoothstep(0.12, 0.16, fract(uv.y + phase + Weather.z * 0.07)));
    }
    color = vec4(mix(mix(SkyColor, light, disc), vec3(0.76, 0.85, 1.0), rain), 1.0);
}
