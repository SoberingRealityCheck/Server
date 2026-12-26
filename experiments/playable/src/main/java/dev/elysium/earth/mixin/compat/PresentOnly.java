package dev.elysium.earth.mixin.compat;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Applies a compat mixin only to classes that are really there, so any of the mods can be missing. */
public final class PresentOnly implements IMixinConfigPlugin {
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        // Limits.ON reads the same switch; asking it here would load game classes too early
        return !"false".equals(System.getProperty("elysium.compat")) && getClass().getClassLoader().getResource(target.replace('.', '/') + ".class") != null;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
