package dev.sscimmersive.world;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.AboveGroundTargeting;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.PrioritizedGoal;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * Prey and a hunting player. The animal's alarm (0-1) rises while it notices a hunter, faster the
 * closer they are, and settles when it doesn't. Nervous, it stops and stares; at full alarm it
 * bolts, and animals of its kind nearby bolt with it a moment later. How close a hunter gets depends
 * on how they move ({@link Hunters}), whether the animal faces them and whether it can see them.
 */
public final class FearHunterGoal extends Goal {
    private static final float NERVOUS = 0.3f;
    private static final float CALM = 0.12f;
    /** Alarm per tick at the edge of the noticing distance, and what is added right next to the animal. */
    private static final float RISE_FAR = 0.015f;
    private static final float RISE_NEAR = 0.12f;
    private static final float SETTLE = 0.01f;
    /** A hunter behind the animal is noticed from this share of the distance; one it can't see, by sound only. */
    private static final double BEHIND = 0.45;
    private static final double UNSEEN = 0.35;
    /** Inside this angle from where the head points (cosine; about 100 degrees to each side) it sees a hunter fully. */
    private static final double SEES_COS = -0.17;

    private static final double RUN_SPEED = 1.5;
    private static final double RABBIT_RUN_SPEED = 2.2;
    /**
     * Fish dart away first, then swim on as vanilla fish flee a player close by. Vanilla caps a fish's own
     * push, so 0.1 blocks per tick is its top speed whatever is asked for; this push (blocks per tick, each
     * tick) brings it to about 0.4 while it darts.
     */
    private static final double FISH_DART_PUSH = 0.03;
    private static final int FISH_DART_TICKS = 30;
    private static final double FISH_RUN_SPEED = 1.6;
    /** A squid's swimming vector while fleeing (vanilla: 0.2 when it just swims). */
    private static final double SQUID_RUN_SPEED = 0.4;
    private static final double SAFE_DISTANCE = 22;
    private static final int MIN_RUN_TICKS = 40;
    /** Out of breath after this long, so prey can be run down. */
    private static final int MAX_RUN_TICKS = 160;
    private static final double HERD_DISTANCE = 10;

    private final PathAwareEntity mob;
    private float alarm;
    private long lastLook = -1;
    private @Nullable ServerPlayerEntity threat;
    private int running;
    /** World time at which this animal bolts because another one did, or -1. */
    private long joinsAt = -1;

    public FearHunterGoal(PathAwareEntity mob) {
        this.mob = mob;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    public float alarm() {
        return alarm;
    }

    public boolean isBolting() {
        return running > 0;
    }

    /** This animal's fear, or null for animals that have none. */
    public static @Nullable FearHunterGoal of(PathAwareEntity animal) {
        for (PrioritizedGoal goal : animal.goalSelector.getGoals()) {
            if (goal.getGoal() instanceof FearHunterGoal fear) {
                return fear;
            }
        }
        return null;
    }

    @Override
    public boolean canStart() {
        notice();
        return alarm >= NERVOUS && threat != null;
    }

    @Override
    public boolean shouldContinue() {
        return threat != null && threat.isAlive() && !threat.isSpectator() && threat.getWorld() == mob.getWorld() && !isTrusting()
                && (running > 0 || alarm > CALM);
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        if (mob instanceof AnimalEntity) {
            mob.playAmbientSound();
        }
    }

    @Override
    public void stop() {
        running = 0;
        joinsAt = -1;
        threat = null;
        alarm = Math.min(alarm, NERVOUS / 2);
        mob.getNavigation().stop();
    }

    @Override
    public boolean shouldRunEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (threat == null) {
            return;
        }
        if (running > 0) {
            run();
            return;
        }
        notice();
        if (threat == null) {
            return;
        }
        if (alarm >= 1) {
            boolean firstToBolt = joinsAt < 0;
            joinsAt = -1;
            running = 1;
            if (firstToBolt) {
                warnHerd();
            }
            if (mob instanceof SquidEntity squid) {
                squid.squirt();
            }
            run();
            return;
        }
        mob.getNavigation().stop();
        mob.getLookControl().lookAt(threat, 30, 30);
    }

    private void run() {
        running++;
        double distance = mob.distanceTo(threat);
        if (running > MAX_RUN_TICKS || running > MIN_RUN_TICKS && distance > SAFE_DISTANCE) {
            // Far enough or out of breath: still wary, so a hunter close by scares it again soon.
            running = 0;
            alarm = NERVOUS;
            lastLook = mob.getWorld().getTime();
            mob.getNavigation().stop();
            return;
        }
        if (mob instanceof SquidEntity squid) {
            jet(squid);
            return;
        }
        double speed = mob instanceof RabbitEntity ? RABBIT_RUN_SPEED : mob instanceof FishEntity ? FISH_RUN_SPEED : RUN_SPEED;
        if (mob.getNavigation().isIdle()) {
            Vec3d away = findAway(threat.getPos());
            if (away != null && away.squaredDistanceTo(threat.getPos()) > mob.squaredDistanceTo(threat)) {
                mob.getNavigation().startMovingTo(away.x, away.y, away.z, speed);
            }
        }
        if (mob instanceof FishEntity && running < FISH_DART_TICKS && mob.isTouchingWater() && !mob.getNavigation().isIdle()) {
            mob.setVelocity(mob.getVelocity().add(Vec3d.fromPolar(0, mob.getYaw()).multiply(FISH_DART_PUSH)));
        }
        if (mob instanceof RabbitEntity rabbit) {
            rabbit.setSpeed(speed);                              // rabbits hop at their own speed, as in vanilla's panic
        }
    }

    /** Squid don't find paths: they swim along a vector. Straight away, but along walls and never up out of the water. */
    private void jet(SquidEntity squid) {
        Vec3d away = squid.getPos().subtract(threat.getPos()).normalize();
        if (squid.horizontalCollision) {
            away = new Vec3d(-away.z, away.y, away.x);
        }
        double up = squid.getWorld().getFluidState(squid.getBlockPos().up()).isIn(FluidTags.WATER) ? away.y : Math.min(away.y, 0);
        squid.setSwimmingVector((float) (away.x * SQUID_RUN_SPEED), (float) (up * SQUID_RUN_SPEED), (float) (away.z * SQUID_RUN_SPEED));
    }

    private @Nullable Vec3d findAway(Vec3d from) {
        if (mob.getNavigation() instanceof BirdNavigation) {
            // The search below only finds ground to walk on; birds need a place in the air or on a tree.
            Vec3d direction = mob.getPos().subtract(from);
            return AboveGroundTargeting.find(mob, 16, 7, direction.x, direction.z, MathHelper.HALF_PI, 4, 1);
        }
        return NoPenaltyTargeting.findFrom(mob, 16, 7, from);
    }

    /** The first to bolt takes its kind along, each a fraction of a second later. They don't warn others in turn. */
    private void warnHerd() {
        long now = mob.getWorld().getTime();
        for (PathAwareEntity other : mob.getWorld().getEntitiesByClass(PathAwareEntity.class, mob.getBoundingBox().expand(HERD_DISTANCE, 4, HERD_DISTANCE),
                a -> a != mob && a.getType() == mob.getType())) {
            FearHunterGoal fear = of(other);
            if (fear != null && fear.running == 0 && fear.joinsAt < 0 && !fear.isTrusting()) {
                fear.threat = threat;
                fear.joinsAt = now + 4 + mob.getRandom().nextInt(12);
            }
        }
    }

    /** Looks (and listens) for hunters, and moves the alarm for the time since the last look. */
    private void notice() {
        if (!(mob.getWorld() instanceof ServerWorld world)) {
            return;
        }
        long now = world.getTime();
        int ticks = lastLook < 0 ? 1 : (int) MathHelper.clamp(now - lastLook, 0, 10);
        lastLook = now;
        if (joinsAt >= 0 && threat != null) {
            if (now >= joinsAt) {
                alarm = 1;
            }
            return;
        }
        Hunters.Hunter scariest = null;
        double closeness = 0;
        for (Hunters.Hunter hunter : Hunters.in(world)) {
            if (!hunter.profile().hunts(mob.getType()) || mob.squaredDistanceTo(hunter.player()) > hunter.reach() * hunter.reach()) {
                continue;
            }
            double reach = hunter.reach() * (!mob.canSee(hunter.player()) ? UNSEEN : faces(hunter.player()) ? 1 : BEHIND);
            double c = 1 - mob.distanceTo(hunter.player()) / reach;
            if (c > closeness) {
                closeness = c;
                scariest = hunter;
            }
        }
        if (scariest == null || isTrusting()) {
            alarm = Math.max(0, alarm - SETTLE * ticks);
            if (alarm <= CALM) {
                threat = null;
            }
            return;
        }
        threat = scariest.player();
        alarm = Math.min(1, alarm + (RISE_FAR + RISE_NEAR * (float) closeness) * ticks);
    }

    private boolean faces(LivingEntity other) {
        Vec3d to = other.getPos().subtract(mob.getPos()).multiply(1, 0, 1).normalize();
        Vec3d head = Vec3d.fromPolar(0, mob.getHeadYaw());
        return head.dotProduct(to) > SEES_COS;
    }

    private boolean isTrusting() {
        return isTrusting(mob);
    }

    /** Someone's own animal: tamed, named, on a lead, ridden, carried or from a bucket. These never fear the player. */
    static boolean isTrusting(PathAwareEntity mob) {
        return mob.hasCustomName() || mob.isLeashed() || mob.hasVehicle() || mob.hasPassengers()
                || mob instanceof FishEntity fish && fish.isFromBucket()
                || mob instanceof TameableEntity pet && pet.isTamed()
                || mob instanceof AbstractHorseEntity horse && horse.isTame();
    }
}
