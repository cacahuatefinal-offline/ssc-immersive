#version 150

// SSC-immersive blurry vision, first half. Works out how blurry each pixel is, blurs sideways, and
// stores the blur size in alpha so the second half (ssc_immersive_blur_v) blurs up and down by the
// same amount. Blur sizes are Gaussian sigmas in pixels, worked out from the animal's sharpness by
// the mod (render/BlurSettings). Echolocation clears what is near the player, even through blurry
// eyes.

uniform sampler2D DiffuseSampler;
// The world's depth, copied before the hand is drawn.
uniform sampler2D WorldDepthSampler;
// The depth now: without shader packs only the hand (drawn after the world, on a cleared depth)
// differs from the world's.
uniform sampler2D DepthSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform vec2 InSize;

// Where the animal sees sharpest: 0 = everywhere alike, 1 = a horizontal band, 2 = a spot,
// 3 = a band with a weaker spot.
uniform float BlurShape;
// Size of the sharp zone, 1 = normal.
uniform float BlurZoneSize;
// Blur inside the sharp zone and outside it.
uniform float BlurZone;
uniform float BlurEdge;
// Short sight: blur for far things, and the distances (blocks) where it starts and is full.
uniform float BlurFar;
uniform float FarStart;
uniform float FarEnd;
// From the world's projection, to turn depth into blocks: distance = DepthB / (ndc depth + DepthA).
// Read from the game each frame, because mods change it (Pehkui moves the near plane for small
// players such as SSC's bat).
uniform float DepthA;
uniform float DepthB;
// 1 when the depth copy worked; without it, short sight guesses distance from the screen height,
// the hand is blurred with the rest and echolocation clears nothing.
uniform float DepthOk;
// How far a screen position (-1 to 1) is off to the side and up, per block of distance, from the
// world's projection.
uniform float ProjScaleX;
uniform float ProjScaleY;
// Echolocation, the clear sound bubble: strength (0 = none), blocks within which everything is
// clear, and blocks by which the eyes' blur is back.
uniform float EchoStrength;
uniform float EchoClear;
uniform float EchoRange;
// Echolocation: the blur of things beyond the bubble (the eyes alone; may be stronger than the
// playable limit, since what is near stays clear).
uniform float EchoFar;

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
// what is really in view counts.
float attentionAt(float depth) {
    if (AttentionStrength <= 0.0 || depth >= 1.0) {
        return 0.0;
    }
    vec4 p = InvViewProj * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 pos = p.xyz / p.w;
    float hit = max(max(max(inBox(pos, Box0, Size0), inBox(pos, Box1, Size1)), max(inBox(pos, Box2, Size2), inBox(pos, Box3, Size3))),
            max(max(inBox(pos, Box4, Size4), inBox(pos, Box5, Size5)), max(inBox(pos, Box6, Size6), inBox(pos, Box7, Size7))));
    return hit * AttentionStrength;
}

out vec4 fragColor;

const float MAX_BLUR = 60.0;
const int MAX_TAPS = 32;

float blocksAway(float depth) {
    return DepthB / (depth * 2.0 - 1.0 + DepthA);
}

void main() {
    // Distance from the centre in half screen heights, so a spot is round.
    vec2 d = (texCoord - 0.5) * 2.0;
    d.x *= InSize.x / InSize.y;
    float band = smoothstep(0.15 * BlurZoneSize, 0.8 * BlurZoneSize, abs(d.y));
    float spot = smoothstep(0.25 * BlurZoneSize, 1.5 * BlurZoneSize, length(d));
    float edge = 0.0;
    if (BlurShape > 2.5) {
        edge = 0.6 * band + 0.4 * spot;
    } else if (BlurShape > 1.5) {
        edge = spot;
    } else if (BlurShape > 0.5) {
        edge = band;
    }
    float shaped = mix(BlurZone, BlurEdge, edge);

    float far = 0.0;
    bool hand = false;
    float echoSharp = 0.0;
    float echoAway = 0.0;
    float attention = 0.0;
    if (DepthOk > 0.5) {
        float world = texture(WorldDepthSampler, texCoord).r;
        float now = texture(DepthSampler, texCoord).r;
        // Vanilla draws the hand after the world, on a cleared depth buffer. Iris draws it with the
        // world, with its depth squeezed below 0.56 (as OptiFine does; shader packs test this
        // too): nothing in the world is that close (about a tenth of a block).
        hand = (now < 1.0 && abs(now - world) > 0.00001) || world < 0.56;
        attention = hand ? 0.0 : attentionAt(world);
        float z = blocksAway(world);
        if (BlurFar > 0.0) {
            far = BlurFar * smoothstep(FarStart, FarEnd, z);
        }
        if (EchoStrength > 0.0 && !hand) {
            // Real distance (not just depth straight ahead), so the bubble is round.
            vec2 ndc = texCoord * 2.0 - 1.0;
            float dist = length(vec3(ndc.x * ProjScaleX * z, ndc.y * ProjScaleY * z, z));
            echoAway = smoothstep(EchoClear, EchoRange, dist);
            echoSharp = EchoStrength * (1.0 - echoAway);
        }
    } else if (BlurFar > 0.0) {
        far = BlurFar * smoothstep(0.05, 0.5, texCoord.y);
    }
    // Blurs add up like this (two Gaussians in a row make one with these sigmas combined).
    float sigma = hand ? 0.0 : min(MAX_BLUR, sqrt(shaped * shaped + far * far));
    // Beyond the sound bubble, the eyes alone; what the echoes reach is clear, even through
    // blurry eyes.
    sigma = hand ? 0.0 : max(sigma, min(MAX_BLUR, EchoFar * echoAway));
    sigma *= 1.0 - echoSharp;
    // Prey and predators stay sharp.
    sigma *= 1.0 - attention;

    vec3 colour;
    if (sigma < 0.3) {
        colour = texture(DiffuseSampler, texCoord).rgb;
    } else {
        // Up to 32 taps each side; past that the taps spread out (the texture is read with linear
        // filtering, so nothing in between is skipped).
        float reach = 3.0 * sigma;
        float stride = max(1.0, reach / float(MAX_TAPS));
        int taps = int(ceil(reach / stride));
        vec3 sum = vec3(0.0);
        float total = 0.0;
        for (int i = -MAX_TAPS; i <= MAX_TAPS; i++) {
            if (i < -taps || i > taps) {
                continue;
            }
            float x = float(i) * stride;
            float k = exp(-x * x / (2.0 * sigma * sigma));
            sum += texture(DiffuseSampler, texCoord + vec2(x * oneTexel.x, 0.0)).rgb * k;
            total += k;
        }
        colour = sum / total;
    }
    fragColor = vec4(colour, sigma / 64.0);
}
