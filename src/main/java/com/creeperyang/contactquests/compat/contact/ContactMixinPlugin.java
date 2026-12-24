package com.creeperyang.contactquests.compat.contact;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记录 Contact 相关注入是否真正接入。这组注入都允许失败，Contact 更新后找不到目标时游戏照常启动，
 * 再由 {@link ContactCompat} 停用对应的功能。
 */
public final class ContactMixinPlugin implements IMixinConfigPlugin {
    private static final Set<String> ACTIVE = ConcurrentHashMap.newKeySet();
    private static volatile boolean loaded;

    static boolean isLoaded() { return loaded; }

    static boolean isActive(String mixin) { return ACTIVE.contains(mixin); }

    @Override
    public void onLoad(String mixinPackage) { loaded = true; }

    /** 只有整组注入都完成后才会调用；目标类缺失或签名不符的注入不会走到这里。 */
    @Override
    public void postApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixin) {
        boolean installed;
        try {
            installed = mixin.getClassNode(ClassReader.SKIP_CODE).methods.stream()
                    .filter(ContactMixinPlugin::isInjector).allMatch(handler -> isCalled(target, handler.name));
        } catch (RuntimeException unreadable) {
            installed = true;
        }
        if (installed) ACTIVE.add(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
    }

    private static boolean isInjector(MethodNode method) {
        List<AnnotationNode> annotations = method.visibleAnnotations;
        return annotations != null && annotations.stream()
                .anyMatch(it -> it.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/"));
    }

    /** 注入点不存在时，处理方法仍会并入目标类，但没有任何地方调用它。并入后方法名带前缀，原名在末尾。 */
    private static boolean isCalled(ClassNode target, String handler) {
        for (MethodNode method : target.methods) {
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(target.name) && call.name.endsWith("$" + handler)) return true;
            }
        }
        return false;
    }

    @Override
    public String getRefMapperConfig() { return null; }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() { return null; }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
