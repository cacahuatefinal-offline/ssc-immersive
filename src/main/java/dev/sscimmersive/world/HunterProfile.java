package dev.sscimmersive.world;

import net.minecraft.entity.EntityType;
import net.minecraft.registry.tag.TagKey;

import java.util.List;
import java.util.Set;

/**
 * A hunter: which animals fear players in its forms, and from how far (in blocks) they notice a
 * final-stage hunter walking toward them in plain view.
 */
public record HunterProfile(String name, Set<EntityType<?>> prey, List<TagKey<EntityType<?>>> preyTags, float noticeDistance) {
    public boolean hunts(EntityType<?> type) {
        if (prey.contains(type)) {
            return true;
        }
        for (TagKey<EntityType<?>> tag : preyTags) {
            if (type.isIn(tag)) {
                return true;
            }
        }
        return false;
    }
}
