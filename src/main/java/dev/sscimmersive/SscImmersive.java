package dev.sscimmersive;

import dev.sscimmersive.world.HunterProfiles;
import dev.sscimmersive.world.Hunters;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entrypoint for both sides: how the world reacts to the player's form. It runs on the server (in
 * singleplayer, the one inside the game). Nothing is registered that the other side would have to
 * know, so players can join servers without the mod and the other way round; the senses
 * ({@link SscImmersiveClient}) only need the client.
 */
public final class SscImmersive implements ModInitializer {
    public static final String MOD_ID = "ssc_immersive";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    /** Client to server: the player's "Prey fears you" switch (a boolean). */
    public static final Identifier PREY_FEAR_PACKET = id("prey_fear");

    public static Identifier id(String path) {
        return new Identifier(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ResourceManagerHelper.get(ResourceType.SERVER_DATA).registerReloadListener(HunterProfiles.INSTANCE);
        Hunters.register();
    }
}
