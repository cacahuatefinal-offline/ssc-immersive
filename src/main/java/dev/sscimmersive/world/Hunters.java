package dev.sscimmersive.world;

import dev.sscimmersive.SscImmersive;
import dev.sscimmersive.ssc.SscBridge;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.FernBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The players in hunter forms right now, per world, worked out once a tick for every animal to use. */
public final class Hunters {
    /**
     * One hunting player. {@code reach} is how far (blocks) prey facing them notices them now: their
     * animal's distance, by stage, and by how they move.
     */
    public record Hunter(ServerPlayerEntity player, HunterProfile profile, double reach) {
    }

    /** Even a first-stage hunter is a little frightening; the final stage fully. */
    private static final float FIRST_STAGE_FEAR = 0.3f;
    private static final float[] STAGE_FEAR = {FIRST_STAGE_FEAR, 0.5f, 0.75f, 1};
    private static final double SPRINTING = 1.5;
    private static final double STANDING = 0.5;
    /** Sneaking shrinks the area a lot: prey may still spot the hunter, but only from close by. */
    private static final double SNEAKING = 0.2;
    private static final double SNEAKING_STILL = 0.12;
    /** Sneaking inside tall grass or ferns hides a hunter further. */
    private static final double IN_GRASS = 0.5;
    /** Moving less than this per tick (blocks, sideways) counts as standing still. */
    private static final double STILL = 0.02;

    /** The mod Flee On Sight already makes these run from every player: they are left to it. */
    private static final Set<EntityType<?>> FLEE_ON_SIGHT = FabricLoader.getInstance().isModLoaded("fleeonsight")
            ? Set.of(EntityType.SHEEP, EntityType.COW, EntityType.PIG) : Set.of();

    private static final Map<ServerWorld, List<Hunter>> byWorld = new HashMap<>();
    private static final Map<UUID, Vec3d> lastPositions = new HashMap<>();
    /** Players who switched "Prey fears you" off. */
    private static final Set<UUID> switchedOff = new HashSet<>();

    private Hunters() {
    }

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof AnimalEntity animal && !FLEE_ON_SIGHT.contains(animal.getType())) {
                // As urgent as vanilla's own panic: over eating, following and wandering, under swimming.
                animal.goalSelector.add(1, new FearHunterGoal(animal));
            }
        });
        ServerTickEvents.START_WORLD_TICK.register(Hunters::update);
        ServerPlayNetworking.registerGlobalReceiver(SscImmersive.PREY_FEAR_PACKET, (server, player, handler, buf, sender) -> {
            boolean on = buf.readBoolean();
            server.execute(() -> {
                if (on) {
                    switchedOff.remove(player.getUuid());
                } else {
                    switchedOff.add(player.getUuid());
                }
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            switchedOff.remove(handler.player.getUuid());
            lastPositions.remove(handler.player.getUuid());
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            byWorld.clear();
            lastPositions.clear();
            switchedOff.clear();
        });
    }

    public static List<Hunter> in(ServerWorld world) {
        return byWorld.getOrDefault(world, List.of());
    }

    private static void update(ServerWorld world) {
        List<Hunter> hunters = new ArrayList<>();
        for (ServerPlayerEntity player : world.getPlayers()) {
            Vec3d last = lastPositions.put(player.getUuid(), player.getPos());
            Hunter hunter = hunter(player, last == null ? 0 : player.getPos().subtract(last).horizontalLength());
            if (hunter != null) {
                hunters.add(hunter);
            }
        }
        byWorld.put(world, hunters);
    }

    private static @Nullable Hunter hunter(ServerPlayerEntity player, double moved) {
        if (player.isSpectator() || !player.isAlive() || player.isInvisible() || switchedOff.contains(player.getUuid())) {
            return null;
        }
        SscBridge.FormInfo form = SscBridge.form(player);
        HunterProfile profile = form == null ? null : HunterProfiles.INSTANCE.find(form);
        if (profile == null) {
            return null;
        }
        boolean still = moved < STILL;
        double movement = player.isSneaking() ? still ? SNEAKING_STILL : SNEAKING : still ? STANDING : player.isSprinting() ? SPRINTING : 1;
        if (player.isSneaking()) {
            BlockState feet = player.getBlockStateAtPos();
            if (feet.getBlock() instanceof FernBlock || feet.getBlock() instanceof TallPlantBlock) {
                movement *= IN_GRASS;
            }
        }
        return new Hunter(player, profile, profile.noticeDistance() * stageFear(form.stage(), form.stages()) * movement);
    }

    /** The last stage always counts as full, whatever the number of stages. */
    private static float stageFear(int stage, int stages) {
        return stage + 1 >= stages ? 1 : STAGE_FEAR[Math.min(stage, STAGE_FEAR.length - 1)];
    }
}
