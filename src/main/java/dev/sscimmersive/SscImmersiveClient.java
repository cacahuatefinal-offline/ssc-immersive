package dev.sscimmersive;

import dev.sscimmersive.config.SensesConfig;
import dev.sscimmersive.profile.ProfileManager;
import dev.sscimmersive.render.ColourVisionRenderer;
import dev.sscimmersive.sense.SenseState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entrypoint. The whole mod is client-only: it only changes what the player sees and hears. */
public final class SscImmersiveClient implements ClientModInitializer {
    public static final String MOD_ID = "ssc_immersive";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return new Identifier(MOD_ID, path);
    }

    @Override
    public void onInitializeClient() {
        SensesConfig.load();
        ResourceManagerHelper resources = ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES);
        resources.registerReloadListener(ProfileManager.INSTANCE);
        resources.registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return id("colour_vision_shader");
            }

            @Override
            public void reload(ResourceManager manager) {
                ColourVisionRenderer.close();
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(SenseState.INSTANCE::tick);
        ClientTickEvents.END_CLIENT_TICK.register(dev.sscimmersive.render.AttentionTargets::tick);
        // The camera the world is drawn with, to place prey and predators on screen.
        WorldRenderEvents.START.register(context -> ColourVisionRenderer.captureCamera(
                context.matrixStack().peek().getPositionMatrix(), context.projectionMatrix()));
        // The world is drawn; the hand comes next, on a cleared depth buffer.
        WorldRenderEvents.END.register(context -> ColourVisionRenderer.captureWorldDepth(context.tickDelta()));
    }
}
