#version 150

// SSC-immersive colour vision. Same maths as vanilla color_convolve (a colour matrix, then
// saturation around the brightness), plus a saturation that can change from the bottom of the
// view to the top (the rabbit's colour field).

uniform sampler2D DiffuseSampler;

in vec2 texCoord;

// Each output channel = dot(screen colour, row).
uniform vec3 RedMatrix;
uniform vec3 GreenMatrix;
uniform vec3 BlueMatrix;
// Saturation at the top of the view, and at the bottom of it.
uniform float Saturation;
uniform float LowerSaturation;
// Screen heights (0 = bottom, 1 = top) between which the bottom saturation turns into the top one.
uniform float FieldStart;
uniform float FieldEnd;

out vec4 fragColor;

void main() {
    vec3 inColor = texture(DiffuseSampler, texCoord).rgb;
    vec3 outColor = vec3(dot(inColor, RedMatrix), dot(inColor, GreenMatrix), dot(inColor, BlueMatrix));

    float field = smoothstep(FieldStart, max(FieldEnd, FieldStart + 0.001), texCoord.y);
    float saturation = mix(LowerSaturation, Saturation, field);
    float luma = dot(outColor, vec3(0.3, 0.59, 0.11));
    outColor = (outColor - luma) * saturation + luma;

    fragColor = vec4(clamp(outColor, 0.0, 1.0), 1.0);
}
