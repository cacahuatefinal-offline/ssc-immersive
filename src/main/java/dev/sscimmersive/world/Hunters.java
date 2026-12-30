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
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.FleeEntityGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.PrioritizedGoal;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.TadpoleEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.predicate.entity.EntityPredicates;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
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
     * animal's distance, by stage, and by how they move. {@code grown}: animal enough (the last two
     * stages) that fish no longer take them for a person.
     */
    public record Hunter(ServerPlayerEntity player, HunterProfile profile, double reach, boolean grown) {
    }

    /** Even a first-stage hunter is a little frightening; the final stage fully. */
    private static final float FIRST_STAGE_FEAR = 0.3f;
    private static final float[] STAGE_FEAR = {FIRST_STAGE_FEAR, 0.5f, 0.75f, 1};
    private static final float GROWN = 0.75f;
    private static final double SPRINTING = 1.5;
    private static final double STANDING = 0.5;
    /** Sneaking shrinks the area a lot: prey may still spot the hunter, but only from close by. */
    private static final double SNEAKING = 0.2;
    private static final double SNEAKING_STILL = 0.12;
    /** Sneaking inside tall grass or ferns hides a hunter further. */
    private static final double IN_GRASS = 0.5;
    /** Moving less than this per tick (blocks, sideways) counts as standing still. */
    private static final double STILL = 0.02;

    /** Underwater, sneaking and sprinting mean little: the water a hunter stirs up gives it away, by its speed (blocks per tick). */
    private static final double DRIFTING_SPEED = 0.1;
    /** SSC's final axolotl swims this fast without even sprinting; prey has to notice it early to react at all. */
    private static final double RUSHING_SPEED = 0.85;
    private static final double DRIFTING = 0.25;
    private static final double RUSHING = 3;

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
            } else if (entity instanceof FishEntity fish && !(entity instanceof TadpoleEntity)) {
                replaceFleeingPlayers(fish);
                fish.goalSelector.add(1, new FearHunterGoal(fish));
            } else if (entity instanceof SquidEntity squid) {
                squid.goalSelector.add(1, new FearHunterGoal(squid));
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

    /** Vanilla fish flee every player within 8 blocks, however they move. They still do, except from a grown hunter of theirs. */
    private static void replaceFleeingPlayers(FishEntity fish) {
        List<Goal> fromPlayers = new ArrayList<>();
        for (PrioritizedGoal goal : fish.goalSelector.getGoals()) {
            if (goal.getGoal() instanceof FleeEntityGoal<?> flee && flee.classToFleeFrom == PlayerEntity.class) {
                fromPlayers.add(flee);
            }
        }
        if (fromPlayers.isEmpty()) {
            return;
        }
        fromPlayers.forEach(fish.goalSelector::remove);
        fish.goalSelector.add(2, new FleeEntityGoal<>(fish, PlayerEntity.class, 8, 1.6, 1.4,
                player -> EntityPredicates.EXCEPT_SPECTATOR.test(player) && !stalks(player, fish)));
    }

    private static boolean stalks(LivingEntity player, FishEntity fish) {
        if (!(fish.getWorld() instanceof ServerWorld world) || FearHunterGoal.isTrusting(fish)) {
            return false;
        }
        for (Hunter hunter : in(world)) {
            if (hunter.player() == player) {
                return hunter.grown() && hunter.profile().hunts(fish.getType());
            }
        }
        return false;
    }

    public static List<Hunter> in(ServerWorld world) {
        return byWorld.getOrDefault(world, List.of());
    }

    private static void update(ServerWorld world) {
        List<Hunter> hunters = new ArrayList<>();
        for (ServerPlayerEntity player : world.getPlayers()) {
            Vec3d last = lastPositions.put(player.getUuid(), player.getPos());
            Hunter hunter = hunter(player, last == null ? Vec3d.ZERO : player.getPos().subtract(last));
            if (hunter != null) {
                hunters.add(hunter);
            }
        }
        byWorld.put(world, hunters);
    }

    private static @Nullable Hunter hunter(ServerPlayerEntity player, Vec3d moved) {
        if (player.isSpectator() || !player.isAlive() || player.isInvisible() || switchedOff.contains(player.getUuid())) {
            return null;
        }
        SscBridge.FormInfo form = SscBridge.form(player);
        HunterProfile profile = form == null ? null : HunterProfiles.INSTANCE.find(form);
        if (profile == null) {
            return null;
        }
        float fear = stageFear(form.stage(), form.stages());
        double movement = player.isSubmergedInWater() || player.isSwimming() ? stirring(moved.length()) : onLand(player, moved.horizontalLength());
        return new Hunter(player, profile, profile.noticeDistance() * fear * movement, fear >= GROWN);
    }

    private static double stirring(double speed) {
        return MathHelper.clampedMap(speed, DRIFTING_SPEED, RUSHING_SPEED, DRIFTING, RUSHING);
    }

    private static double onLand(ServerPlayerEntity player, double moved) {
        boolean still = moved < STILL;
        double movement = player.isSneaking() ? still ? SNEAKING_STILL : SNEAKING : still ? STANDING : player.isSprinting() ? SPRINTING : 1;
        if (player.isSneaking()) {
            BlockState feet = player.getBlockStateAtPos();
            if (feet.getBlock() instanceof FernBlock || feet.getBlock() instanceof TallPlantBlock) {
                movement *= IN_GRASS;
            }
        }
        return movement;
    }

    /** The last stage always counts as full, whatever the number of stages. */
    private static float stageFear(int stage, int stages) {
        return stage + 1 >= stages ? 1 : STAGE_FEAR[Math.min(stage, STAGE_FEAR.length - 1)];
    }
}
