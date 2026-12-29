package dev.sscimmersive.ssc;

import io.github.apace100.apoli.component.PowerHolderComponent;
import io.github.apace100.apoli.power.NightVisionPower;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.onixary.shapeShifterCurseFabric.data.StaticParams;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.IFormGroup;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The one place that reads SSC (and Apoli) internals. When SSC changes, fix it here.
 * The form ({@link #form}) can be read on both sides; everything else is for the local player, on the client.
 */
public final class SscBridge {
    private SscBridge() {
    }

    /**
     * The player's form. {@code stage} counts from 0 within the form's group and {@code stages} is
     * how many stages the group has: SSC numbers its own forms' tiers 1-4 (anubis_wolf_0 is tier 1),
     * so the stage is the tier's position among the group's tiers rather than the tier itself.
     */
    public record FormInfo(Identifier id, @Nullable Identifier group, int tier, int stage, int stages) {
    }

    public static @Nullable FormInfo form(PlayerEntity player) {
        IForm form = FormUtils.getPlayerForm(player);
        if (form == null) {
            return null;
        }
        IFormGroup group = form.getFormGroup();
        int tier = form.getFormTier();
        int stage = 0;
        int stages = 1;
        if (group != null) {
            List<Integer> tiers = group.getGroupData().keySet().stream().sorted().toList();
            int index = tiers.indexOf(tier);
            if (index >= 0) {
                stage = index;
                stages = tiers.size();
            }
        }
        return new FormInfo(form.getFormID(), group == null ? null : group.getGroupID(), tier, stage, stages);
    }

    /**
     * The local player's instinct, 0 to 1. SSC sends the value and its rate from the server and the
     * client counts forward between updates (the same number SSC's instinct bar shows).
     */
    public static float localInstinct() {
        return MathHelper.clamp(InstinctUtils.getNowInstinct() / StaticParams.INSTINCT_MAX, 0, 1);
    }

    /**
     * True when the local player's form has no instinct bar (final stages and some special forms):
     * SSC keeps instinct at 0 there.
     */
    public static boolean localHasNoInstinct(PlayerEntity player) {
        try {
            IForm form = FormUtils.getPlayerForm(player);
            return form != null && (FormUtils.NoInstinct.hasFlag(form) || FormUtils.LockInstinct.hasFlag(form));
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /**
     * True while SSC's transformation runs for the local player: from the start of its screen
     * effect, through the form change in the middle, to the end of the fade-out. SSC resets
     * instinct to 0 at the start, before the form changes.
     */
    public static boolean localTransforming() {
        return TransformManager.transformTimer >= 0;
    }

    /** True when an Apoli power (from the form or anything else) gives this player night vision, even if it is paused right now. */
    public static boolean hasOwnNightVision(PlayerEntity player) {
        return !PowerHolderComponent.KEY.get(player).getPowers(NightVisionPower.class, true).isEmpty();
    }
}
