package net.xansidev.ability.mermaid;

import io.github.thatpreston.mermod.Mermod;
import io.github.thatpreston.mermod.item.modifier.NecklaceModifier;
import io.github.thatpreston.mermod.item.modifier.NecklaceModifiers;
import io.github.thatpreston.mermod.registry.RegistryHandler;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.DyedColorComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;

public final class MermaidMermodBridge {
    private static final String MERMOD_MOD_ID = "mermod";
    private static final String EXPECTED_MERMOD_VERSION = "3.3.2";
    private static final int MAX_CACHE_SIZE = 128;

    private static final boolean MERMOD_COMPATIBLE = checkMermodCompatible();
    private static final ConcurrentHashMap<MermaidStyleConfig, ItemStack> SYNTHETIC_CACHE =
            new ConcurrentHashMap<>();

    private static volatile Function<PlayerEntity, MermaidPlayerState> clientStateLookup =
            player -> MermaidPlayerState.INACTIVE;

    private MermaidMermodBridge() {
    }

    public static void setClientStateLookup(Function<PlayerEntity, MermaidPlayerState> lookup) {
        clientStateLookup = lookup == null ? (player -> MermaidPlayerState.INACTIVE) : lookup;
    }

    public static void clearCache() {
        SYNTHETIC_CACHE.clear();
    }

    public static MermaidPlayerState stateFor(PlayerEntity player) {
        if (player == null) {
            return MermaidPlayerState.INACTIVE;
        }
        if (player.getWorld().isClient()) {
            MermaidPlayerState state = clientStateLookup.apply(player);
            return state == null ? MermaidPlayerState.INACTIVE : state;
        }
        return MermaidServerService.stateFor(player.getUuid());
    }

    public static boolean isEntitled(PlayerEntity player) {
        return stateFor(player).entitled();
    }

    public static boolean isEffectivelyWet(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (!(entity instanceof PlayerEntity player)) {
            return entity.isTouchingWater();
        }
        if (entity.getWorld().isClient()) {
            MermaidPlayerState state = stateFor(player);
            return state.entitled() && state.wet();
        }
        MermaidPlayerState state = MermaidServerService.stateFor(player.getUuid());
        return state.entitled() && (state.wet() || MermaidServerService.isWaterOrBubbleContact(entity));
    }

    public static ItemStack resolveNecklace(PlayerEntity player) {
        if (!MERMOD_COMPATIBLE || player == null) {
            return ItemStack.EMPTY;
        }
        MermaidPlayerState state = stateFor(player);
        if (!state.entitled()) {
            return ItemStack.EMPTY;
        }
        boolean active = state.wet()
                || state.style().permanent()
                || (!player.getWorld().isClient() && MermaidServerService.isWaterOrBubbleContact(player));
        if (!active) {
            return ItemStack.EMPTY;
        }
        return getOrCreateSyntheticNecklace(state.style()).copy();
    }

    public static void applyAquaticEffects(ServerPlayerEntity player) {
        if (!MERMOD_COMPATIBLE || player == null) {
            return;
        }
        Mermod.addEffects(player);
    }

    public static void applyWaterSpeedBoost(
            ServerPlayerEntity player,
            boolean entitled,
            boolean waterSpeedBoostEnabled,
            boolean waterOrBubbleContact
    ) {
        if (player == null) {
            return;
        }
        StatusEffectInstance active = player.getStatusEffect(StatusEffects.DOLPHINS_GRACE);
        boolean shouldApply = MermaidSpeedBoostPolicy.shouldApply(
                entitled,
                waterSpeedBoostEnabled,
                waterOrBubbleContact,
                active != null,
                active != null ? active.getAmplifier() : -1,
                active != null ? active.getDuration() : 0,
                active != null && active.isInfinite()
        );
        if (shouldApply) {
            player.addStatusEffect(new StatusEffectInstance(
                    StatusEffects.DOLPHINS_GRACE,
                    MermaidSpeedBoostPolicy.DURATION_TICKS,
                    MermaidSpeedBoostPolicy.AMPLIFIER,
                    true,
                    false,
                    true
            ));
        }
    }

    public static void clearAquaticEffects(ServerPlayerEntity player) {
        // Mermod applies 250-tick, level-one ambient effects without particles or icons.
        // Leave unrelated potion effects (including longer or stronger ones) alone.
        for (var effect : List.of(StatusEffects.WATER_BREATHING, StatusEffects.NIGHT_VISION)) {
            StatusEffectInstance active = player.getStatusEffect(effect);
            if (active != null && active.getAmplifier() == 0 && active.getDuration() <= 250
                    && active.getDuration() > 0 && active.isAmbient()
                    && !active.shouldShowParticles() && !active.shouldShowIcon()) {
                player.removeStatusEffect(effect);
            }
        }
    }

    private static ItemStack getOrCreateSyntheticNecklace(MermaidStyleConfig style) {
        MermaidStyleConfig resolved = style == null ? MermaidStyleConfig.DEFAULT : style;
        ItemStack cached = SYNTHETIC_CACHE.get(resolved);
        if (cached != null) {
            return cached;
        }
        ItemStack created = buildSyntheticNecklace(resolved);
        if (created.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (SYNTHETIC_CACHE.size() >= MAX_CACHE_SIZE) {
            SYNTHETIC_CACHE.clear();
        }
        SYNTHETIC_CACHE.put(resolved, created);
        return created;
    }

    private static ItemStack buildSyntheticNecklace(MermaidStyleConfig style) {
        Item seaNecklace = RegistryHandler.SEA_NECKLACE.get();
        ComponentType<NecklaceModifiers> modifiersType = RegistryHandler.NECKLACE_MODIFIERS.get();
        if (seaNecklace == null || modifiersType == null) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = new ItemStack(seaNecklace);
        if (style.tailColor() != MermaidStyleConfig.NO_COLOR) {
            stack.set(DataComponentTypes.DYED_COLOR, new DyedColorComponent(style.tailColor(), false));
        }

        Map<String, NecklaceModifier> modifiers = new LinkedHashMap<>();
        switch (style.tail()) {
            case "ariel" -> modifiers.put(
                    "tail",
                    new NecklaceModifier("ursula_shell", MermaidStyleConfig.NO_COLOR, "ariel", style.model())
            );
            case "h2o" -> modifiers.put(
                    "tail",
                    new NecklaceModifier("moon_rock", MermaidStyleConfig.NO_COLOR, "h2o", style.model())
            );
            case "siren" -> modifiers.put(
                    "tail",
                    new NecklaceModifier("deep_sea_crystal", MermaidStyleConfig.NO_COLOR, "siren", style.model())
            );
            default -> {
                if (style.model() != 0) {
                    modifiers.put(
                            "tail",
                            new NecklaceModifier("default", MermaidStyleConfig.NO_COLOR, "", style.model())
                    );
                }
            }
        }
        if (style.hasBra()) {
            int braColor = style.braColor() == MermaidStyleConfig.NO_COLOR
                    ? MermaidStyleConfig.NO_COLOR
                    : (0xFF000000 | style.braColor());
            modifiers.put("bra", new NecklaceModifier("mermaid_bra", braColor, "", 0));
        }
        if (style.hasGradient()) {
            int gradientColor = style.gradientColor() == MermaidStyleConfig.NO_COLOR
                    ? MermaidStyleConfig.NO_COLOR
                    : (0xFF000000 | style.gradientColor());
            modifiers.put("gradient", new NecklaceModifier("tail_gradient", gradientColor, "", 0));
        }
        if (style.glint()) {
            modifiers.put("glint", new NecklaceModifier("glowing_pearl", MermaidStyleConfig.NO_COLOR, "", 0));
        }
        if (style.permanent()) {
            modifiers.put("permanent", new NecklaceModifier("tail_moisturizer", MermaidStyleConfig.NO_COLOR, "", 0));
        }
        if (!modifiers.isEmpty()) {
            stack.set(modifiersType, new NecklaceModifiers(Map.copyOf(modifiers)));
        }
        return stack;
    }

    private static boolean checkMermodCompatible() {
        Optional<ModContainer> container = FabricLoader.getInstance().getModContainer(MERMOD_MOD_ID);
        return container.isPresent()
                && EXPECTED_MERMOD_VERSION.equals(container.get().getMetadata().getVersion().getFriendlyString());
    }
}
