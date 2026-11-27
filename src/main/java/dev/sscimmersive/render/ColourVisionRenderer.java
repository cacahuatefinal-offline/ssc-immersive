package dev.sscimmersive.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.sscimmersive.SscImmersiveClient;
import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The screen filter: our own post-effect processors (like SSC's TransformFX_V2), so the vanilla
 * post-effect slot stays free for spectator mob vision. Two chains:
 * <ul>
 *   <li>{@code animal_vision}: our program {@code ssc_immersive_animal_vision} (daylight glare,
 *   colour vision, the colour field, dusk colour loss, drying haze, heat haze and pain);</li>
 *   <li>{@code animal_vision_blur}: the same with blurry vision in front of it (two passes,
 *   {@code ssc_immersive_blur_h} and {@code _v}), used only while there is blur to show.</li>
 * </ul>
 * Drawn after the world and the hand, before the HUD (see GameRendererMixin). The world's depth is
 * copied just before the hand is drawn ({@link #captureWorldDepth}), for short sight by distance
 * and to keep the player's own hand sharp.
 */
public final class ColourVisionRenderer {
    private static final Identifier PLAIN = SscImmersiveClient.id("shaders/post/animal_vision.json");
    private static final Identifier BLUR = SscImmersiveClient.id("shaders/post/animal_vision_blur.json");
    private static final String[] VISION_UNIFORMS = {"RedMatrix", "GreenMatrix", "BlueMatrix", "Saturation",
            "LowerSaturation", "FieldStart", "FieldEnd", "Glare", "Dazzle", "NightGlare", "Haze", "Heat", "Pain", "Beat", "AttentionOn"};
    private static final String[] BLUR_UNIFORMS = {"BlurShape", "BlurZoneSize", "BlurZone", "BlurEdge", "BlurFar",
            "FarStart", "FarEnd", "DepthA", "DepthB", "DepthOk", "ProjScaleX", "ProjScaleY", "EchoStrength", "EchoClear", "EchoFar",
            "EchoRange", "InvViewProj", "AttentionStrength", "Box0", "Box1", "Box2", "Box3", "Box4", "Box5", "Box6", "Box7",
            "Size0", "Size1", "Size2", "Size3", "Size4", "Size5", "Size6", "Size7"};
    /** The inverse of the world's projection times its view rotation, from the start of the world drawing: screen position and depth to a position relative to the camera. */
    private static final Matrix4f invViewProj = new Matrix4f();
    /**
     * The world's projection when its depth was copied, for real distances on screen: distance =
     * depthB / (ndc depth + depthA), sideways = ndc x * scaleX * distance. Read from the game, as
     * mods change it (Pehkui moves the near plane for small players).
     */
    private static float depthA = -1;
    private static float depthB = -0.1f;
    private static float projScaleX = 1;
    private static float projScaleY = 1;

    private static @Nullable Chain plain;
    private static @Nullable Chain blurred;
    private static boolean failed;
    /** True when the world's depth was copied this frame and the copy worked. */
    private static boolean depthCaptured;
    private static boolean depthFailureLogged;

    private ColourVisionRenderer() {
    }

    /** Called when the world is drawn, before the hand: copies the world's depth while there is blur to show. */
    public static void captureWorldDepth(float tickDelta) {
        depthCaptured = false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || !needsDepth(blur(client, tickDelta), tickDelta)) {
            return;
        }
        Chain chain = blurChain(client);
        if (chain == null) {
            return;
        }
        Framebuffer main = client.getFramebuffer();
        chain.resize(main.textureWidth, main.textureHeight);
        Framebuffer copy = chain.processor.getSecondaryTarget("world_depth");
        if (copy == null) {
            return;
        }
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        for (int i = 0; i < 8 && GlStateManager._getError() != GL11.GL_NO_ERROR; i++) {
            // clear older errors, so the check below only sees the copy's
        }
        copy.copyDepthFrom(main);
        int error = GlStateManager._getError();
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        if (projection.m00() != 0 && projection.m11() != 0) {
            depthA = projection.m22();
            depthB = projection.m32();
            projScaleX = 1 / projection.m00();
            projScaleY = 1 / projection.m11();
        }
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        depthCaptured = error == GL11.GL_NO_ERROR;
        if (!depthCaptured && !depthFailureLogged) {
            depthFailureLogged = true;
            SscImmersiveClient.LOGGER.warn("Could not copy the world's depth (GL error {}); short sight guesses distance from "
                    + "the screen height and the hand is blurred with the rest", error);
        }
    }

    public static void render(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) {
            depthCaptured = false;
            return;
        }
        SenseState senses = SenseState.INSTANCE;
        float strength = senses.colourStrength(tickDelta);
        float fieldStrength = senses.colourFieldStrength(tickDelta);
        float dusk = senses.duskColourLoss(tickDelta);
        // Torch and lava dazzle washes out like the daylight dazzle, and adds to it.
        float torchDazzle = senses.torchDazzle(tickDelta);
        float glare = Math.min(1, senses.daylightGlare(tickDelta) + torchDazzle);
        float dazzle = Math.min(1, senses.daylightDazzle(tickDelta) + torchDazzle);
        float nightGlare = senses.nightGlare(tickDelta);
        float haze = senses.dryingHaze(tickDelta);
        float heat = senses.heatHaze(tickDelta);
        float pain = senses.heatPain(tickDelta);
        BlurSettings blur = blur(client, tickDelta);
        boolean filter = strength > 0.001f || fieldStrength > 0.001f || dusk > 0.001f || glare > 0.001f || haze > 0.001f
                || heat > 0.001f || pain > 0.001f || dazzle > 0.001f || nightGlare > 0.001f;
        boolean depthEffects = needsDepth(blur, tickDelta);
        if (!filter && !depthEffects) {
            depthCaptured = false;
            return;
        }
        Chain chain = depthEffects ? blurChain(client) : plainChain(client);
        if (chain == null) {
            depthCaptured = false;
            return;
        }
        Framebuffer main = client.getFramebuffer();
        chain.resize(main.textureWidth, main.textureHeight);

        float[] matrix = senses.colourMatrix();
        if (matrix == null) {
            matrix = AnimalProfile.IDENTITY;
        }
        float[] m = new float[9];
        for (int i = 0; i < 9; i++) {
            m[i] = AnimalProfile.IDENTITY[i] + (matrix[i] - AnimalProfile.IDENTITY[i]) * strength;
        }
        chain.set("RedMatrix", m[0], m[1], m[2]);
        chain.set("GreenMatrix", m[3], m[4], m[5]);
        chain.set("BlueMatrix", m[6], m[7], m[8]);
        float top = (1 + (senses.colourSaturation() - 1) * strength) * (1 - dusk);
        AnimalProfile.ColourField field = senses.colourField();
        float bottom = top;
        if (field != null) {
            bottom = top * (1 + (field.lowerSaturation() - 1) * fieldStrength);
            chain.set("FieldStart", field.from());
            chain.set("FieldEnd", field.to());
        } else {
            chain.set("FieldStart", 0f);
            chain.set("FieldEnd", 1f);
        }
        chain.set("Saturation", top);
        chain.set("LowerSaturation", bottom);
        chain.set("Glare", glare);
        chain.set("Dazzle", dazzle);
        chain.set("NightGlare", nightGlare);
        chain.set("Haze", haze);
        chain.set("Heat", heat);
        chain.set("Pain", pain);
        chain.set("Beat", pain > 0.001f ? senses.heartbeat(tickDelta) : 0f);
        if (chain == blurred) {
            chain.set("BlurShape", blur.shape());
            chain.set("BlurZoneSize", blur.zoneSize());
            chain.set("BlurZone", blur.zone());
            chain.set("BlurEdge", blur.edge());
            chain.set("BlurFar", blur.far());
            chain.set("FarStart", blur.farStart());
            chain.set("FarEnd", blur.farEnd());
            chain.set("DepthA", depthA);
            chain.set("DepthB", depthB);
            chain.set("DepthOk", depthCaptured ? 1f : 0f);
            chain.set("ProjScaleX", projScaleX);
            chain.set("ProjScaleY", projScaleY);
            AnimalProfile.Echolocation echo = senses.echolocationProfile();
            float echoStrength = echo == null || !depthCaptured ? 0 : senses.echolocation(tickDelta);
            chain.set("EchoStrength", echoStrength);
            chain.set("EchoClear", echo == null ? 8 : echo.clearWithin());
            chain.set("EchoRange", echo == null ? 16 : echo.range());
            chain.set("EchoFar", depthCaptured ? blur.echoFar() : 0f);
            lastEchoStrength = echoStrength;
            // Prey and predators: boxes around them; the shader keeps the colour and sharpness of
            // the pixels whose surface is inside one.
            java.util.List<float[]> targets = depthCaptured ? attentionTargets(tickDelta) : java.util.List.of();
            float attention = targets.isEmpty() ? 0 : senses.attention(tickDelta);
            chain.set("AttentionStrength", attention);
            chain.set("AttentionOn", attention > 0.001f ? 1f : 0f);
            chain.set("InvViewProj", invViewProj);
            for (int i = 0; i < AttentionTargets.MAX; i++) {
                float[] box = i < targets.size() ? targets.get(i) : null;
                chain.set("Box" + i, box == null ? 0 : box[0], box == null ? 0 : box[1], box == null ? 0 : box[2], box == null ? 0 : box[5]);
                chain.set("Size" + i, box == null ? 0 : box[3], box == null ? 0 : box[4], box == null ? 0 : box[5], 0);
            }
            lastAttention = attention;
            lastAttentionTargets = targets.size();
        } else {
            lastEchoStrength = 0;
            chain.set("AttentionOn", 0f);
            lastAttention = 0;
            lastAttentionTargets = 0;
        }
        lastBlur = chain == blurred ? blur : BlurSettings.NONE;
        lastDepthOk = chain == blurred && depthCaptured;

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.resetTextureMatrix();
        int mainFilter = main.texFilter;
        try {
            if (chain == blurred) {
                // Linear filtering, so the blur's spread-out taps blend neighbouring pixels.
                main.setTexFilter(GL11.GL_LINEAR);
                Framebuffer half = chain.processor.getSecondaryTarget("blur_h");
                if (half != null) {
                    half.setTexFilter(GL11.GL_LINEAR);
                }
            }
            chain.processor.render(tickDelta);
        } finally {
            if (chain == blurred) {
                main.setTexFilter(mainFilter);
            }
            main.beginWrite(true);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            depthCaptured = false;
        }
    }

    private static BlurSettings blur(MinecraftClient client, float tickDelta) {
        double playerFov = client.options.getFov().getValue();
        double fov = SenseState.INSTANCE.fieldOfView(playerFov, tickDelta);
        return BlurSettings.now(tickDelta, client.getWindow().getFramebufferHeight(), fov);
    }

    /** For tests: the blur used by the last frame drawn, and whether it had the world's depth. */
    private static BlurSettings lastBlur = BlurSettings.NONE;
    private static boolean lastDepthOk;
    private static float lastEchoStrength;

    private static float lastAttention;
    private static int lastAttentionTargets;

    /** For tests: how strongly prey and predators stood out in the last frame drawn, and how many were near. */
    public static float lastAttention() {
        return lastAttention;
    }

    public static int lastAttentionTargets() {
        return lastAttentionTargets;
    }

    /** For tests: echolocation's strength in the last frame drawn. */
    public static float lastEchoStrength() {
        return lastEchoStrength;
    }

    /** For tests: the world's near plane in blocks, from the projection read with the depth. */
    public static float nearPlane() {
        return depthB / (depthA - 1);
    }

    /** Effects that need the world's depth (and so the longer chain): blur, short sight, and prey or predators in view. */
    private static boolean needsDepth(BlurSettings blur, float tickDelta) {
        return blur.active() || !attentionTargets(tickDelta).isEmpty();
    }

    /** Prey or predators to colour and sharpen this frame (none when the sense is off or weak). */
    private static java.util.List<float[]> attentionTargets(float tickDelta) {
        SenseState senses = SenseState.INSTANCE;
        AnimalProfile.Attention attention = senses.attentionProfile();
        if (attention == null || senses.attention(tickDelta) <= 0.001f) {
            return java.util.List.of();
        }
        MinecraftClient client = MinecraftClient.getInstance();
        return AttentionTargets.find(client, client.gameRenderer.getCamera(), tickDelta, attention);
    }

    /** Called at the start of world drawing: the view rotation and projection, to place prey on screen. */
    public static void captureCamera(Matrix4f view, Matrix4f projection) {
        invViewProj.set(projection).mul(view).invert();
    }

    public static BlurSettings lastBlur() {
        return lastBlur;
    }

    public static boolean lastDepthOk() {
        return lastDepthOk;
    }

    private static @Nullable Chain plainChain(MinecraftClient client) {
        if (plain == null) {
            plain = load(client, PLAIN, VISION_UNIFORMS);
        }
        return plain;
    }

    private static @Nullable Chain blurChain(MinecraftClient client) {
        if (blurred == null) {
            blurred = load(client, BLUR, VISION_UNIFORMS, BLUR_UNIFORMS);
        }
        return blurred;
    }

    private static @Nullable Chain load(MinecraftClient client, Identifier id, String[]... required) {
        if (failed) {
            return null;
        }
        try {
            Chain chain = new Chain(client, id);
            for (String[] names : required) {
                for (String name : names) {
                    if (!chain.uniforms.containsKey(name)) {
                        throw new IllegalStateException("uniform " + name + " not found in " + id);
                    }
                }
            }
            return chain;
        } catch (Exception e) {
            SscImmersiveClient.LOGGER.error("Screen filter disabled until resources reload (F3+T)", e);
            close();
            failed = true;
            return null;
        } finally {
            client.getFramebuffer().beginWrite(true);
        }
    }

    /** Called on resource reload: the processors are rebuilt on next use. */
    public static void close() {
        if (plain != null) {
            plain.processor.close();
        }
        if (blurred != null) {
            blurred.processor.close();
        }
        plain = null;
        blurred = null;
        failed = false;
        depthCaptured = false;
        depthFailureLogged = false;
    }

    /** One post-effect processor and its uniforms by name (a name can be in several passes). */
    private static final class Chain {
        final PostEffectProcessor processor;
        final Map<String, List<GlUniform>> uniforms = new HashMap<>();
        private int width = -1;
        private int height = -1;

        Chain(MinecraftClient client, Identifier id) throws IOException {
            processor = new PostEffectProcessor(client.getTextureManager(), client.getResourceManager(), client.getFramebuffer(), id);
            for (PostEffectPass pass : processor.passes) {
                for (String name : VISION_UNIFORMS) {
                    add(pass, name);
                }
                for (String name : BLUR_UNIFORMS) {
                    add(pass, name);
                }
            }
        }

        private void add(PostEffectPass pass, String name) {
            GlUniform uniform = pass.getProgram().getUniformByName(name);
            if (uniform != null) {
                uniforms.computeIfAbsent(name, k -> new ArrayList<>()).add(uniform);
            }
        }

        void resize(int w, int h) {
            if (w != width || h != height) {
                processor.setupDimensions(w, h);
                width = w;
                height = h;
            }
        }

        void set(String name, float value) {
            for (GlUniform uniform : uniforms.getOrDefault(name, List.of())) {
                uniform.set(value);
            }
        }

        void set(String name, float x, float y, float z) {
            for (GlUniform uniform : uniforms.getOrDefault(name, List.of())) {
                uniform.set(x, y, z);
            }
        }

        void set(String name, float x, float y, float z, float w) {
            for (GlUniform uniform : uniforms.getOrDefault(name, List.of())) {
                uniform.set(x, y, z, w);
            }
        }

        void set(String name, Matrix4f matrix) {
            for (GlUniform uniform : uniforms.getOrDefault(name, List.of())) {
                uniform.set(matrix);
            }
        }
    }
}
