package dev.sscimmersive.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sscimmersive.sound.KeenHearing;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keen hearing: when a sound starts, its range and volume pass through KeenHearing. */
@Mixin(SoundSystem.class)
public abstract class SoundSystemMixin {
    /** The distance at which the sound fades to silence (Sound.getAttenuation, 16 for most sounds). */
    @ModifyExpressionValue(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/Sound;getAttenuation()I"))
    private int sscImmersive$keenHearingRange(int attenuation, @Local(argsOnly = true) SoundInstance sound) {
        return Math.round(attenuation * KeenHearing.rangeFactor(sound));
    }

    /** The volume the sound starts with (after the player's volume sliders). */
    @ModifyExpressionValue(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/SoundSystem;getAdjustedVolume(FLnet/minecraft/sound/SoundCategory;)F"))
    private float sscImmersive$keenHearingVolume(float volume, @Local(argsOnly = true) SoundInstance sound) {
        return KeenHearing.volume(sound, volume, true);
    }

    /** The volume of sounds that follow a moving source (bees, minecarts), updated every tick. */
    @ModifyReturnValue(method = "getAdjustedVolume(Lnet/minecraft/client/sound/SoundInstance;)F", at = @At("RETURN"))
    private float sscImmersive$keenHearingTickingVolume(float volume, @Local(argsOnly = true) SoundInstance sound) {
        return KeenHearing.volume(sound, volume, false);
    }
}
