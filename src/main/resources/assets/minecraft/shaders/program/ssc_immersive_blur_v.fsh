#version 150

// SSC-immersive blurry vision, second half: blurs up and down by the blur size (in pixels, divided
// by 64) that the first half stored in alpha. Writes how much each pixel belongs to prey or a
// predator in alpha, for the colour pass (they keep their real colour).

uniform sampler2D DiffuseSampler;
// The world's depth, copied before the hand is drawn, and the depth now (see the first half).
uniform sampler2D WorldDepthSampler;
uniform sampler2D DepthSampler;

in vec2 texCoord;
in vec2 oneTexel;

// Prey and predators: areas around them relative to the camera (centre, w = how much it stands out; size:
// radius, half height), the inverse of the world's projection and view, and how strongly they stand out.
uniform mat4 InvViewProj;
uniform float AttentionStrength;
uniform vec4 Box0;
uniform vec4 Box1;
uniform vec4 Box2;
uniform vec4 Box3;
uniform vec4 Box4;
uniform vec4 Box5;
uniform vec4 Box6;
uniform vec4 Box7;
uniform vec4 Size0;
uniform vec4 Size1;
uniform vec4 Size2;
uniform vec4 Size3;
uniform vec4 Size4;
uniform vec4 Size5;
uniform vec4 Size6;
uniform vec4 Size7;

out vec4 fragColor;

const int MAX_TAPS = 32;

float inBox(vec3 pos, vec4 box, vec4 size) {
    if (box.w <= 0.0) {
        return 0.0;
    }
    // An upright cylinder: covers heads and tails whichever way the creature faces. w is how much
    // it stands out (a creature that stopped moving fades).
    vec3 d = pos - box.xyz;
    return length(d.xz) <= size.x && abs(d.y) <= size.y ? box.w : 0.0;
}

// How much this pixel stands out: its surface (from the world's depth) lies inside a box, so only
// what is really in view counts. Never the player's own hand.
float attention() {
    if (AttentionStrength <= 0.0) {
        return 0.0;
    }
    float world = texture(WorldDepthSampler, texCoord).r;
    float now = texture(DepthSampler, texCoord).r;
    if (world >= 1.0 || (now < 1.0 && abs(now - world) > 0.00001) || world < 0.56) {
        return 0.0;
    }
    vec4 p = InvViewProj * vec4(texCoord * 2.0 - 1.0, world * 2.0 - 1.0, 1.0);
    vec3 pos = p.xyz / p.w;
    float hit = max(max(max(inBox(pos, Box0, Size0), inBox(pos, Box1, Size1)), max(inBox(pos, Box2, Size2), inBox(pos, Box3, Size3))),
            max(max(inBox(pos, Box4, Size4), inBox(pos, Box5, Size5)), max(inBox(pos, Box6, Size6), inBox(pos, Box7, Size7))));
    return hit * AttentionStrength;
}

void main() {
    vec4 here = texture(DiffuseSampler, texCoord);
    float stands = attention();
    float sigma = here.a * 64.0;
    if (sigma < 0.3) {
        fragColor = vec4(here.rgb, stands);
        return;
    }
    float reach = 3.0 * sigma;
    float stride = max(1.0, reach / float(MAX_TAPS));
    int taps = int(ceil(reach / stride));
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = -MAX_TAPS; i <= MAX_TAPS; i++) {
        if (i < -taps || i > taps) {
            continue;
        }
        float y = float(i) * stride;
        float k = exp(-y * y / (2.0 * sigma * sigma));
        sum += texture(DiffuseSampler, texCoord + vec2(0.0, y * oneTexel.y)).rgb * k;
        total += k;
    }
    fragColor = vec4(sum / total, stands);
}
