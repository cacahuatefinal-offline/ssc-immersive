package dev.sscimmersive.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.sscimmersive.SscImmersiveClient;
import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.util.Identifier;

/**
 * The colour screen filter: our own post-effect processor (like SSC's TransformFX_V2), so the
 * vanilla post-effect slot stays free for spectator mob vision. Our program
 * ({@code shaders/program/ssc_immersive_animal_vision}) applies a colour matrix, then a saturation
 * that can differ between the bottom and the top of the view. It carries four effects, each with
 * its own switch: daylight glare, colour vision (matrix and saturation), the colour field and dusk
 * colour loss.
 * Drawn after the world and the hand, before the HUD (see GameRendererMixin).
 */
public final class ColourVisionRenderer {
    private static final Identifier SHADER = SscImmersiveClient.id("shaders/post/animal_vision.json");

    private static PostEffectProcessor processor;
    private static GlUniform red;
    private static GlUniform green;
    private static GlUniform blue;
    private static GlUniform saturation;
    private static GlUniform lowerSaturation;
    private static GlUniform fieldStart;
    private static GlUniform fieldEnd;
    private static GlUniform glareUniform;
    private static GlUniform dazzleUniform;
    private static GlUniform hazeUniform;
    private static GlUniform heatUniform;
    private static GlUniform painUniform;
    private static GlUniform beatUniform;
    private static boolean failed;
    private static int width = -1;
    private static int height = -1;

    private ColourVisionRenderer() {
    }

    public static void render(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) {
            return;
        }
        SenseState senses = SenseState.INSTANCE;
        float strength = senses.colourStrength(tickDelta);
        float fieldStrength = senses.colourFieldStrength(tickDelta);
        float dusk = senses.duskColourLoss(tickDelta);
        float glare = senses.daylightGlare(tickDelta);
        float haze = senses.dryingHaze(tickDelta);
        float heat = senses.heatHaze(tickDelta);
        float pain = senses.heatPain(tickDelta);
        if (strength <= 0.001f && fieldStrength <= 0.001f && dusk <= 0.001f && glare <= 0.001f && haze <= 0.001f
                && heat <= 0.001f && pain <= 0.001f) {
            return;
        }
        if (!ensureProcessor(client)) {
            return;
        }
        int w = client.getWindow().getFramebufferWidth();
        int h = client.getWindow().getFramebufferHeight();
        if (w != width || h != height) {
            processor.setupDimensions(w, h);
            width = w;
            height = h;
        }
        float[] matrix = senses.colourMatrix();
        if (matrix == null) {
            matrix = AnimalProfile.IDENTITY;
        }
        float[] m = new float[9];
        for (int i = 0; i < 9; i++) {
            m[i] = AnimalProfile.IDENTITY[i] + (matrix[i] - AnimalProfile.IDENTITY[i]) * strength;
        }
        red.set(m[0], m[1], m[2]);
        green.set(m[3], m[4], m[5]);
        blue.set(m[6], m[7], m[8]);

        float top = (1 + (senses.colourSaturation() - 1) * strength) * (1 - dusk);
        AnimalProfile.ColourField field = senses.colourField();
        float bottom = top;
        if (field != null) {
            bottom = top * (1 + (field.lowerSaturation() - 1) * fieldStrength);
            fieldStart.set(field.from());
            fieldEnd.set(field.to());
        } else {
            fieldStart.set(0f);
            fieldEnd.set(1f);
        }
        saturation.set(top);
        lowerSaturation.set(bottom);
        glareUniform.set(glare);
        dazzleUniform.set(senses.daylightDazzle(tickDelta));
        hazeUniform.set(haze);
        heatUniform.set(heat);
        painUniform.set(pain);
        beatUniform.set(pain > 0.001f ? senses.heartbeat(tickDelta) : 0f);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.resetTextureMatrix();
        try {
            processor.render(tickDelta);
        } finally {
            client.getFramebuffer().beginWrite(true);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }
    }

    private static boolean ensureProcessor(MinecraftClient client) {
        if (processor != null) {
            return true;
        }
        if (failed) {
            return false;
        }
        try {
            processor = new PostEffectProcessor(client.getTextureManager(), client.getResourceManager(), client.getFramebuffer(), SHADER);
            width = -1;
            for (PostEffectPass pass : processor.passes) {
                if (pass.getProgram().getUniformByName("RedMatrix") != null) {
                    red = pass.getProgram().getUniformByName("RedMatrix");
                    green = pass.getProgram().getUniformByName("GreenMatrix");
                    blue = pass.getProgram().getUniformByName("BlueMatrix");
                    saturation = pass.getProgram().getUniformByName("Saturation");
                    lowerSaturation = pass.getProgram().getUniformByName("LowerSaturation");
                    fieldStart = pass.getProgram().getUniformByName("FieldStart");
                    fieldEnd = pass.getProgram().getUniformByName("FieldEnd");
                    glareUniform = pass.getProgram().getUniformByName("Glare");
                    dazzleUniform = pass.getProgram().getUniformByName("Dazzle");
                    hazeUniform = pass.getProgram().getUniformByName("Haze");
                    heatUniform = pass.getProgram().getUniformByName("Heat");
                    painUniform = pass.getProgram().getUniformByName("Pain");
                    beatUniform = pass.getProgram().getUniformByName("Beat");
                    break;
                }
            }
            if (red == null || green == null || blue == null || saturation == null || lowerSaturation == null
                    || fieldStart == null || fieldEnd == null || glareUniform == null || dazzleUniform == null
                    || hazeUniform == null || heatUniform == null || painUniform == null || beatUniform == null) {
                throw new IllegalStateException("animal vision shader uniforms not found");
            }
            return true;
        } catch (Exception e) {
            SscImmersiveClient.LOGGER.error("Colour vision filter disabled until resources reload (F3+T)", e);
            close();
            failed = true;
            return false;
        } finally {
            client.getFramebuffer().beginWrite(true);
        }
    }

    /** Called on resource reload: the processor is rebuilt on next use. */
    public static void close() {
        if (processor != null) {
            processor.close();
        }
        processor = null;
        red = green = blue = saturation = lowerSaturation = fieldStart = fieldEnd = glareUniform = dazzleUniform
                = hazeUniform = heatUniform = painUniform = beatUniform = null;
        failed = false;
    }
}
