package dev.sscimmersive.render;

import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.profile.ProfileManager;
import dev.sscimmersive.sense.SenseState;
import dev.sscimmersive.ssc.SscBridge;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The creatures that catch the animal's eye this frame: the nearest {@link #MAX} within
 * {@link #RANGE} blocks, as areas around them relative to the camera. The shader colours and
 * sharpens the pixels whose surface lies inside one, so only what is actually in view counts (a
 * wall in front hides it) and no creature is drawn twice.
 *
 * <p>A creature catches the eye when its type or tag is listed, when it is another player in a
 * form whose animal profile is listed, or, for animals that notice movement (the spider), while it
 * moves: that fades in at once and out over a second after it stops.
 */
public final class AttentionTargets {
    public static final int MAX = 8;
    private static final double RANGE = 24;
    /**
     * Each creature is an upright cylinder around its hitbox, wide enough for a head or tail that
     * sticks out whichever way it faces (radius = half width x 2 + 0.15: a pig's snout is almost a
     * block from its middle), a little above it for ears, and a little off the bottom so the ground
     * stays out.
     */
    private static final double RADIUS_SCALE = 2.0;
    private static final double SIDE_MARGIN = 0.15;
    private static final double TOP_MARGIN = 0.15;
    private static final double BOTTOM_INSET = 0.03;
    /** Blocks per tick above which a creature counts as moving (walking is about 0.1-0.2). */
    private static final double MOVING = 0.03;
    private static final float MOVE_RISE = 0.5f;
    private static final float MOVE_FADE = 1f / 20;

    /** How much each nearby creature is moving right now, 0 to 1, by entity id (movement-noticing animals only). */
    private static final Map<Integer, Float> motion = new HashMap<>();

    private AttentionTargets() {
    }

    /** Every client tick: follows which nearby creatures move, for animals that notice movement. */
    public static void tick(MinecraftClient client) {
        AnimalProfile.Attention attention = SenseState.INSTANCE.attentionProfile();
        if (client.world == null || client.player == null || client.isPaused()) {
            if (client.world == null) {
                motion.clear();
            }
            return;
        }
        if (attention == null || !attention.moving()) {
            motion.clear();
            return;
        }
        Map<Integer, Float> next = new HashMap<>();
        for (Entity entity : client.world.getEntities()) {
            if (entity == client.player || !(entity instanceof LivingEntity living) || !living.isAlive()
                    || entity.squaredDistanceTo(client.player) > (RANGE + 4) * (RANGE + 4)) {
                continue;
            }
            double dx = entity.getX() - entity.prevX;
            double dy = entity.getY() - entity.prevY;
            double dz = entity.getZ() - entity.prevZ;
            boolean moving = dx * dx + dy * dy + dz * dz > MOVING * MOVING;
            float was = motion.getOrDefault(entity.getId(), 0f);
            float now = moving ? Math.min(1, was + MOVE_RISE) : Math.max(0, was - MOVE_FADE);
            if (now > 0) {
                next.put(entity.getId(), now);
            }
        }
        motion.clear();
        motion.putAll(next);
    }

    /**
     * Each: centre x, y, z relative to the camera, radius, half height, and how much it stands out
     * (0-1). Empty when nothing is near.
     */
    public static List<float[]> find(MinecraftClient client, Camera camera, float tickDelta, AnimalProfile.Attention attention) {
        List<float[]> boxes = new ArrayList<>();
        if (client.world == null) {
            return boxes;
        }
        Vec3d eye = camera.getPos();
        List<Entity> near = new ArrayList<>();
        Map<Entity, Float> weights = new HashMap<>();
        for (Entity entity : client.world.getEntities()) {
            if (entity == client.player || !(entity instanceof LivingEntity living) || !living.isAlive() || entity.isInvisible()
                    || entity.getLerpedPos(tickDelta).squaredDistanceTo(eye) > RANGE * RANGE) {
                continue;
            }
            float weight = notices(attention, entity) ? 1 : 0;
            if (attention.moving()) {
                weight = Math.max(weight, motion.getOrDefault(entity.getId(), 0f));
            }
            if (weight > 0.01f) {
                near.add(entity);
                weights.put(entity, weight);
            }
        }
        near.sort(Comparator.comparingDouble(e -> e.getLerpedPos(tickDelta).squaredDistanceTo(eye)));
        for (Entity entity : near.subList(0, Math.min(MAX, near.size()))) {
            Vec3d shift = entity.getLerpedPos(tickDelta).subtract(entity.getPos()).subtract(eye);
            Box box = entity.getBoundingBox().offset(shift);
            double minY = box.minY + BOTTOM_INSET;
            double maxY = box.maxY + TOP_MARGIN;
            boxes.add(new float[] {
                    (float) ((box.minX + box.maxX) / 2), (float) ((minY + maxY) / 2), (float) ((box.minZ + box.maxZ) / 2),
                    (float) (Math.max(box.maxX - box.minX, box.maxZ - box.minZ) / 2 * RADIUS_SCALE + SIDE_MARGIN),
                    (float) ((maxY - minY) / 2), weights.get(entity)});
        }
        return boxes;
    }

    private static boolean notices(AnimalProfile.Attention attention, Entity entity) {
        if (entity instanceof PlayerEntity player) {
            // Another player in an SSC form: noticed when its form's animal profile is listed.
            if (attention.profiles().isEmpty()) {
                return false;
            }
            SscBridge.FormInfo form = SscBridge.form(player);
            AnimalProfile profile = form == null ? null : ProfileManager.INSTANCE.find(form);
            return profile != null && attention.profiles().contains(profile.name());
        }
        EntityType<?> type = entity.getType();
        if (attention.entities().contains(Registries.ENTITY_TYPE.getId(type))) {
            return true;
        }
        for (Identifier tag : attention.tags()) {
            if (type.isIn(TagKey.of(RegistryKeys.ENTITY_TYPE, tag))) {
                return true;
            }
        }
        return false;
    }

    /** For tests: how much a creature is moving, 0-1. */
    public static float motion(Entity entity) {
        return motion.getOrDefault(entity.getId(), 0f);
    }
}
