package dev.sscimmersive.render;

import dev.sscimmersive.profile.AnimalProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The creatures that catch the animal's eye this frame: the nearest {@link #MAX} within
 * {@link #RANGE} blocks, as boxes around them relative to the camera. The shader colours and
 * sharpens the pixels whose surface lies inside a box, so only what is actually in view counts
 * (a wall in front hides it) and no creature is drawn twice.
 */
public final class AttentionTargets {
    public static final int MAX = 8;
    private static final double RANGE = 24;
    /**
     * Each creature is an upright cylinder around its hitbox, wide enough for a head or tail that
     * sticks out whichever way it faces (radius = half width x 2 + 0.15: a pig's snout is almost a block from its middle), a little above it for
     * ears, and a little off the bottom so the ground stays out.
     */
    private static final double RADIUS_SCALE = 2.0;
    private static final double SIDE_MARGIN = 0.15;
    private static final double TOP_MARGIN = 0.15;
    private static final double BOTTOM_INSET = 0.03;

    private AttentionTargets() {
    }

    /** Each: centre x, y, z relative to the camera, radius, half height, unused. Empty when nothing is near. */
    public static List<float[]> find(MinecraftClient client, Camera camera, float tickDelta, AnimalProfile.Attention attention) {
        List<float[]> boxes = new ArrayList<>();
        if (client.world == null) {
            return boxes;
        }
        Vec3d eye = camera.getPos();
        List<Entity> near = new ArrayList<>();
        for (Entity entity : client.world.getEntities()) {
            if (entity == client.player || !(entity instanceof LivingEntity living) || !living.isAlive()
                    || entity.isInvisible() || !notices(attention, entity.getType())) {
                continue;
            }
            if (entity.getLerpedPos(tickDelta).squaredDistanceTo(eye) <= RANGE * RANGE) {
                near.add(entity);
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
                    (float) ((maxY - minY) / 2), 0});
        }
        return boxes;
    }

    private static boolean notices(AnimalProfile.Attention attention, EntityType<?> type) {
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
}
