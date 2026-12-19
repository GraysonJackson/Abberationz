package net.xansidev.mixin.mermod;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Version-gates Abberationz's Mermod adapter mixins to the exact verified Mermod build.
 */
public class MermodMixinPlugin implements IMixinConfigPlugin {
    public static final String EXPECTED_MERMOD_VERSION = "3.3.2";
    private static final String MERMOD_MOD_ID = "mermod";
    private static final Logger LOGGER = LoggerFactory.getLogger("abberationz/mermod");

    private boolean mermodCompatible;

    @Override
    public void onLoad(String mixinPackage) {
        Optional<ModContainer> container = FabricLoader.getInstance().getModContainer(MERMOD_MOD_ID);
        if (container.isEmpty()) {
            this.mermodCompatible = false;
            LOGGER.warn(
                    "Mermod adapter mixins disabled: mod '{}' is not loaded (expected version {}).",
                    MERMOD_MOD_ID,
                    EXPECTED_MERMOD_VERSION
            );
            return;
        }

        String actualVersion = container.get().getMetadata().getVersion().getFriendlyString();
        this.mermodCompatible = EXPECTED_MERMOD_VERSION.equals(actualVersion);
        if (this.mermodCompatible) {
            LOGGER.info(
                    "Mermod adapter mixins enabled for verified {} version {}.",
                    MERMOD_MOD_ID,
                    actualVersion
            );
        } else {
            LOGGER.warn(
                    "Mermod adapter mixins disabled: found {} version {}, expected exact version {}.",
                    MERMOD_MOD_ID,
                    actualVersion,
                    EXPECTED_MERMOD_VERSION
            );
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return this.mermodCompatible;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
