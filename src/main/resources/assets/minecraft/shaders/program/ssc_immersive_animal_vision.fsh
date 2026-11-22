#version 150

// SSC-immersive colour vision. First daylight glare (light scattering in the eye: bright areas wash
// toward white and spread a soft halo), then the same maths as vanilla color_convolve (a colour
// matrix, then saturation around the brightness), with a saturation that can change from the bottom
// of the view to the top (the rabbit's colour field).

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform vec2 InSize;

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
// Daylight glare, 0 (none) to 1 (strongest): washes out the bright parts and spreads a halo.
uniform float Glare;
// Dazzle just after leaving the dark, 0 to 1: overexposes the whole view.
uniform float Dazzle;
// Drying out on land, 0 to 1: a pale veil (stronger toward the edges) and duller colours.
uniform float Haze;
// Heat, 0 to 1: a warm, bleached haze rising from the bottom of the view.
uniform float Heat;
// Pain from heat or burns, 0 to 1: dark red edges; Beat (0 to 1) is the heartbeat throb.
uniform float Pain;
uniform float Beat;

out vec4 fragColor;

const vec3 LUMA = vec3(0.3, 0.59, 0.11);

float brightPart(vec3 colour) {
    return smoothstep(0.55, 0.95, dot(colour, LUMA));
}

vec3 glare(vec3 colour) {
    // The halo: how bright the surroundings are, sampled on two rings around this pixel. The rings
    // scale with the screen height (14 and 32 pixels at 720p), so the halo looks the same at any size.
    vec2 unit = oneTexel * (InSize.y / 720.0);
    float halo = 0.0;
    for (int i = 0; i < 8; i++) {
        float angle = float(i) * 0.7853982;
        vec2 direction = vec2(cos(angle), sin(angle));
        halo += brightPart(texture(DiffuseSampler, texCoord + direction * unit * 14.0).rgb);
        halo += brightPart(texture(DiffuseSampler, texCoord + direction * unit * 32.0).rgb);
    }
    halo /= 16.0;
    float lift = min(0.95, Glare * (0.6 * brightPart(colour) + 0.48 * halo));
    colour = colour + (1.0 - colour) * lift;
    // Dazzle: everything too bright for a moment, mid-tones and shadows too (most for bright scenes).
    float exposure = Dazzle * (0.35 + 0.35 * halo);
    return colour + (1.0 - colour) * exposure;
}

void main() {
    vec3 inColor = texture(DiffuseSampler, texCoord).rgb;
    if (Glare > 0.0 || Dazzle > 0.0) {
        inColor = glare(inColor);
    }
    vec3 outColor = vec3(dot(inColor, RedMatrix), dot(inColor, GreenMatrix), dot(inColor, BlueMatrix));

    float field = smoothstep(FieldStart, max(FieldEnd, FieldStart + 0.001), texCoord.y);
    float saturation = mix(LowerSaturation, Saturation, field);
    float luma = dot(outColor, LUMA);
    outColor = (outColor - luma) * saturation + luma;

    if (Haze > 0.0) {
        float edge = min(1.0, length((texCoord - 0.5) * 2.0) / 1.2);
        float veil = Haze * (0.18 + 0.32 * edge * edge);
        float hazeLuma = dot(outColor, LUMA);
        outColor = mix(vec3(hazeLuma), outColor, 1.0 - 0.5 * Haze);
        outColor = mix(outColor, vec3(0.80, 0.82, 0.80), veil);
    }

    if (Heat > 0.0) {
        // Thickest at the bottom (heat rising off the ground), lighter toward the top.
        float fromGround = pow(1.0 - texCoord.y, 1.5);
        float veil = Heat * (0.15 + 0.60 * fromGround);
        float heatLuma = dot(outColor, LUMA);
        outColor = mix(vec3(heatLuma), outColor, 1.0 - 0.5 * Heat);
        outColor *= vec3(1.0 + 0.10 * Heat, 1.0, 1.0 - 0.20 * Heat);
        outColor = mix(outColor, vec3(1.0, 0.87, 0.68), veil);
    }

    if (Pain > 0.0) {
        // Feeling faint: dark red edges that creep inward on each heartbeat, then relax.
        vec2 d = (texCoord - 0.5) * 2.0;
        float dist = sqrt(d.x * d.x * 0.85 + d.y * d.y);
        float inner = 0.55 - 0.15 * Beat;
        float edge = smoothstep(inner, 1.25, dist) * Pain;
        float painLuma = dot(outColor, LUMA);
        outColor = mix(vec3(painLuma), outColor, 1.0 - 0.3 * Pain);
        outColor = outColor + (1.0 - outColor) * 0.10 * Beat * Pain;
        outColor = mix(outColor, vec3(0.18, 0.02, 0.015), 0.75 * edge);
    }

    fragColor = vec4(clamp(outColor, 0.0, 1.0), 1.0);
}
