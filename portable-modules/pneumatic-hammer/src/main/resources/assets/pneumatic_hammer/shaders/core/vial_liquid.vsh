#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform sampler2D Sampler2;

out vec2 texCoord;
out vec3 liquidData;
out vec3 illumination;
out float vertexDistance;

void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vertexDistance = length(view.xyz);
    texCoord = UV0;
    liquidData = Color.rgb;
    vec3 n = normalize(Normal);
    float diffuse = 0.79 + 0.21 * abs(dot(n, normalize(vec3(0.35, 0.85, 0.4))));
    illumination = diffuse * texelFetch(Sampler2, UV2 / 16, 0).rgb;
}
