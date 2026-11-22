#version 150

// SSC-immersive blurry vision, first half. Works out how blurry each pixel is, blurs sideways, and
// stores the blur size in alpha so the second half (ssc_immersive_blur_v) blurs up and down by the
// same amount. Blur sizes are Gaussian sigmas in pixels, worked out from the animal's sharpness by
// the mod (render/BlurSettings).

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
// The world's near and far planes, to turn depth into blocks.
uniform float DepthNear;
uniform float DepthFar;
// 1 when the depth copy worked; without it, short sight guesses distance from the screen height
// and the hand is blurred with the rest.
uniform float DepthOk;

out vec4 fragColor;

const float MAX_BLUR = 60.0;
const int MAX_TAPS = 32;

float blocksAway(float depth) {
    float z = depth * 2.0 - 1.0;
    return 2.0 * DepthNear * DepthFar / (DepthFar + DepthNear - z * (DepthFar - DepthNear));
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
    if (DepthOk > 0.5) {
        float world = texture(WorldDepthSampler, texCoord).r;
        float now = texture(DepthSampler, texCoord).r;
        // Vanilla draws the hand after the world, on a cleared depth buffer. Iris draws it with the
        // world, with its depth squeezed below 0.56 (as OptiFine does; shader packs test this
        // too): nothing in the world is that close (about a tenth of a block).
        hand = (now < 1.0 && abs(now - world) > 0.00001) || world < 0.56;
        if (BlurFar > 0.0) {
            far = BlurFar * smoothstep(FarStart, FarEnd, blocksAway(world));
        }
    } else if (BlurFar > 0.0) {
        far = BlurFar * smoothstep(0.05, 0.5, texCoord.y);
    }
    // Blurs add up like this (two Gaussians in a row make one with these sigmas combined).
    float sigma = hand ? 0.0 : min(MAX_BLUR, sqrt(shaped * shaped + far * far));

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
