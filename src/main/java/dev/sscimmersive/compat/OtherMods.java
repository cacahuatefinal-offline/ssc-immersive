package dev.sscimmersive.compat;

import dev.sscimmersive.SscImmersiveClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * What we ask other SSC addons, so our senses don't get in their way. None of them is needed: they
 * are looked up by name once, and if one is missing or has changed, our senses simply work as they
 * do without it.
 */
public final class OtherMods {
    /** SSC True Feral Addon (fuukushima). */
    private static final String TRUE_FERAL = "true-feral-addon";

    /** True Feral's {@code ScentVision.isSniffing()}: the player is holding the sniff key as a feral animal. */
    private static @Nullable MethodHandle sniffing = hasTrueFeral()
            ? find("com.fuukushima.trueferal.client.ScentVision", "isSniffing", boolean.class) : null;

    private static final String PRIMALSTINCT_STATE = "net.onixary.sscPrimalstinct.client.network.ClientPrimalstinctState";
    /** Primalstinct (onixary): whether it runs this form's instinct, its value now, and its full value. */
    private static @Nullable MethodHandle primalManaged = find(PRIMALSTINCT_STATE, "managed", boolean.class);
    private static final @Nullable MethodHandle PRIMAL_VALUE = find(PRIMALSTINCT_STATE, "displayValueTick", float.class, PlayerEntity.class);
    private static final @Nullable MethodHandle PRIMAL_MAX = find(PRIMALSTINCT_STATE, "maxValue", float.class);

    private OtherMods() {
    }

    public static boolean hasTrueFeral() {
        return FabricLoader.getInstance().isModLoaded(TRUE_FERAL);
    }

    /** True while the local player follows scents with True Feral. */
    public static boolean sniffing() {
        if (sniffing == null) {
            return false;
        }
        try {
            return (boolean) sniffing.invokeExact();
        } catch (Throwable e) {
            SscImmersiveClient.LOGGER.warn("Could not ask True Feral about sniffing; its scents keep the animal's colours", e);
            sniffing = null;
            return false;
        }
    }

    /**
     * The local player's primal instinct, 0 to 1, or -1 when Primalstinct isn't there or doesn't run
     * this form. SSC's own instinct stays at 0 for the forms it does run.
     */
    public static float primalInstinct(PlayerEntity player) {
        if (primalManaged == null || PRIMAL_VALUE == null || PRIMAL_MAX == null) {
            return -1;
        }
        try {
            if (!(boolean) primalManaged.invokeExact()) {
                return -1;
            }
            float value = (float) PRIMAL_VALUE.invokeExact(player);
            float max = (float) PRIMAL_MAX.invokeExact();
            return Float.isNaN(value) || max <= 0 ? -1 : MathHelper.clamp(value / max, 0, 1);
        } catch (Throwable e) {
            SscImmersiveClient.LOGGER.warn("Could not read Primalstinct's instinct; prey and predators don't follow it", e);
            primalManaged = null;
            return -1;
        }
    }

    private static @Nullable MethodHandle find(String className, String method, Class<?> result, Class<?>... arguments) {
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName(className), method, MethodType.methodType(result, arguments));
        } catch (ClassNotFoundException e) {
            return null;                                         // not installed
        } catch (ReflectiveOperationException | LinkageError e) {
            SscImmersiveClient.LOGGER.warn("{} has changed: working without {}", className, method, e);
            return null;
        }
    }
}
