package dev.sscimmersive;

import dev.sscimmersive.config.SensesConfig;
import dev.sscimmersive.profile.ProfileManager;
import dev.sscimmersive.render.ColourVisionRenderer;
import dev.sscimmersive.sense.SenseState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;

/** Client entrypoint: the senses, which only change what the player sees and hears. */
public final class SscImmersiveClient implements ClientModInitializer {
    public static final String MOD_ID = SscImmersive.MOD_ID;
    public static final Logger LOGGER = SscImmersive.LOGGER;

    public static Identifier id(String path) {
        return new Identifier(MOD_ID, path);
    }

    /** The "Prey fears you" switch as the server knows it, or null before it was sent. */
    private static Boolean sentPreyFear;

    /** Tells the server about the switch after joining and when it changes. Servers without the mod aren't sent anything. */
    private static void sendPreyFear(MinecraftClient client) {
        boolean on = SensesConfig.get().preyFear;
        if (client.player == null || sentPreyFear != null && sentPreyFear == on
                || !ClientPlayNetworking.canSend(SscImmersive.PREY_FEAR_PACKET)) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(on);
        ClientPlayNetworking.send(SscImmersive.PREY_FEAR_PACKET, buf);
        sentPreyFear = on;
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
        ClientTickEvents.END_CLIENT_TICK.register(SscImmersiveClient::sendPreyFear);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> sentPreyFear = null);
        // The camera the world is drawn with, to place prey and predators on screen.
        WorldRenderEvents.START.register(context -> ColourVisionRenderer.captureCamera(
                context.matrixStack().peek().getPositionMatrix(), context.projectionMatrix()));
        // The world is drawn; the hand comes next, on a cleared depth buffer.
        WorldRenderEvents.END.register(context -> ColourVisionRenderer.captureWorldDepth(context.tickDelta()));
    }
}
