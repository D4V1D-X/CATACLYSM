#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 texCoord0;
out vec4 vertexColor;
out float additive;
out float vertexDistance;
out float erosion;
out float fireMode;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;
    vertexDistance = length(viewPos.xyz);
    texCoord0 = UV0;
    vertexColor = Color;
    additive = clamp(float(UV2.x) / 255.0, 0.0, 1.0);
    int e = UV2.y;
    fireMode = e >= 128 ? 1.0 : 0.0;
    erosion = clamp(float(e >= 128 ? e - 128 : e) / 127.0, 0.0, 1.0);
}
