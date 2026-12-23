package ir.smoothpersian.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Set;

/**
 * Version-safe Mixin guard so one single SmoothPersianUniversal.jar loads cleanly on:
 *  - Minecraft 26.1 / 26.2+ (unobfuscated): enables ArabicShapingMixin + EditBoxMixin26 + TrueTypeBoldMixin26
 *  - Minecraft 1.16.2 - 1.21.11 (Fabric/Forge/NeoForge/Quilt): enables ArabicShapingMixin only
 *  - Dedicated servers: skips client-only EditBoxMixin26 / TrueTypeBoldMixin26 safely
 */
public final class SmoothPersianMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith("ArabicShapingMixin")) {
            return hasMethod(targetClassName, "shape", "(Ljava/lang/String;)Ljava/lang/String;");
        }
        if (mixinClassName.endsWith("BidiMixin")) {
            return hasMethod(targetClassName, "setPara", "([CB[B)V");
        }
        if (mixinClassName.endsWith("EditBoxMixin26")) {
            return hasMethod(targetClassName, "applyFormat", "(Ljava/lang/String;I)Lnet/minecraft/util/FormattedCharSequence;")
                && hasField(targetClassName, "value", "Ljava/lang/String;");
        }
        if (mixinClassName.endsWith("TrueTypeBoldMixin26")) {
            return hasField(targetClassName, "info", "Lcom/mojang/blaze3d/font/GlyphInfo;");
        }
        if (mixinClassName.endsWith("ChatComponentMixin26")) {
            return hasMethod(targetClassName, "extractRenderState",
                "(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V")
                && hasMethod(targetClassName, "getLineHeight", "()I")
                && hasMethod(targetClassName, "getScale", "()D");
        }
        return true;
    }

    private static boolean hasMethod(String className, String name, String desc) {
        try {
            ClassNode cn = MixinService.getService().getBytecodeProvider().getClassNode(className, false);
            if (cn == null || cn.methods == null) return false;
            for (MethodNode m : cn.methods) {
                if (name.equals(m.name) && desc.equals(m.desc)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean hasField(String className, String name, String desc) {
        try {
            ClassNode cn = MixinService.getService().getBytecodeProvider().getClassNode(className, false);
            if (cn == null || cn.fields == null) return false;
            for (FieldNode f : cn.fields) {
                if (name.equals(f.name) && desc.equals(f.desc)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
