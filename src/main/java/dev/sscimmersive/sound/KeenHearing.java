package dev.sscimmersive.sound;

import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Keen hearing: creature sounds (mobs and other players) carry farther and quiet ones get louder,
 * by the shown profile's hearing strength. Used by SoundSystemMixin when Minecraft starts a sound.
 *
 * <p>Minecraft fades a sound linearly to silence at its range (16 blocks for most). A strength of 1
 * doubles the range, so a mob 12 blocks away plays at about 60% instead of 25%, and doubles the
 * volume, capped at full volume, so footsteps (quiet) get louder but loud sounds don't. The server
 * only sends creature sounds within about 16 blocks, so this can't reach farther than that.
 */
public final class KeenHearing {
    /** Sounds this close are the player's own (their steps, voice, eating): never changed. */
    private static final double OWN_SOUND_DISTANCE = 1.5;

    /** What happened to the last sound started, for tests. */
    public record Adjustment(Identifier sound, SoundCategory category, double distance, float boost,
                             float volumeBefore, float volumeAfter) {
    }

    private static final int RECENT = 16;
    private static final Deque<Adjustment> recent = new ArrayDeque<>();

    private KeenHearing() {
    }

    /** How much farther this sound carries: 1 = unchanged, 2 = twice as far. */
    public static float rangeFactor(SoundInstance sound) {
        return 1 + boost(sound);
    }

    /** The sound's volume after keen hearing, never above 1. */
    public static float volume(SoundInstance sound, float volume, boolean record) {
        float boost = boost(sound);
        float result = boost > 0 ? MathHelper.clamp(volume * (1 + boost), 0, 1) : volume;
        if (record) {
            MinecraftClient client = MinecraftClient.getInstance();
            double distance = client.player == null ? -1 : Math.sqrt(client.player.squaredDistanceTo(sound.getX(), sound.getY(), sound.getZ()));
            recent.addFirst(new Adjustment(sound.getId(), sound.getCategory(), distance, boost, volume, result));
            while (recent.size() > RECENT) {
                recent.removeLast();
            }
        }
        return result;
    }

    /** For tests: the most recent start of this sound and how it was changed, or null. */
    public static @Nullable Adjustment lastOf(Identifier sound) {
        for (Adjustment a : recent) {
            if (a.sound().equals(sound)) {
                return a;
            }
        }
        return null;
    }

    /** For tests: the recent sounds, newest first. */
    public static java.util.List<Adjustment> recent() {
        return java.util.List.copyOf(recent);
    }

    /** For tests: forget the recent sounds. */
    public static void clearRecent() {
        recent.clear();
    }

    /** 0 (unchanged) to 1 (full keen hearing) for this sound. */
    private static float boost(SoundInstance sound) {
        SenseState senses = SenseState.INSTANCE;
        AnimalProfile.KeenHearing hearing = senses.keenHearing();
        float strength = senses.keenHearingStrength();
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        if (hearing == null || strength <= 0 || player == null) {
            return 0;
        }
        // Only sounds in the world (not music, menus or sounds tied to the listener).
        if (sound.isRelative() || sound.getAttenuationType() == SoundInstance.AttenuationType.NONE) {
            return 0;
        }
        SoundCategory category = sound.getCategory();
        if (category != SoundCategory.HOSTILE && category != SoundCategory.NEUTRAL && category != SoundCategory.PLAYERS) {
            return 0;
        }
        if (player.squaredDistanceTo(sound.getX(), sound.getY(), sound.getZ()) < OWN_SOUND_DISTANCE * OWN_SOUND_DISTANCE) {
            return 0;
        }
        // Footsteps: block step sounds a creature makes (block.grass.step) and its own (entity.zombie.step).
        if (hearing.footstepsOnly() && !sound.getId().getPath().contains(".step")) {
            return 0;
        }
        return MathHelper.clamp(hearing.strength() * strength, 0, 1);
    }
}
