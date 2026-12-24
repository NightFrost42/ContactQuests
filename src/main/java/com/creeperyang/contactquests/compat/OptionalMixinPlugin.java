package com.creeperyang.contactquests.compat;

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
 * 记录允许失败的注入是否真正接入。Contact 或 FTB Quests 更新后找不到目标时游戏照常启动，
 * 再由 {@link FeatureGuard} 停用对应的功能。
 */
public final class OptionalMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_EXTRAS = "Lcom/llamalad7/mixinextras/injector/";
    private static final Set<String> ACTIVE = ConcurrentHashMap.newKeySet();
    private static volatile boolean loaded;

    public static boolean isLoaded() { return loaded; }

    public static boolean isActive(String mixin) { return ACTIVE.contains(mixin); }

    @Override
    public void onLoad(String mixinPackage) { loaded = true; }

    /** 只有整组注入都完成后才会调用；目标类缺失或签名不符的注入不会走到这里。 */
    @Override
    public void postApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixin) {
        boolean installed;
        try {
            installed = mixin.getClassNode(ClassReader.SKIP_CODE).methods.stream().allMatch(handler -> isInstalled(target, handler));
        } catch (RuntimeException unreadable) {
            installed = true;
        }
        if (installed) ACTIVE.add(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
    }

    private static boolean isInstalled(ClassNode target, MethodNode handler) {
        if (handler.visibleAnnotations == null) return true;
        for (AnnotationNode annotation : handler.visibleAnnotations) {
            if (annotation.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/")) {
                if (callers(target, handler.name) < strings(annotation, "method").size()) return false;
            } else if (annotation.desc.startsWith(MIXIN_EXTRAS) && !hasTargets(target, annotation)) {
                return false;
            }
        }
        return true;
    }

    /** 注入点不存在时，处理方法仍会并入目标类，但没有任何地方调用它。并入后方法名带前缀，MixinExtras 还可能再加后缀。 */
    private static long callers(ClassNode target, String handler) {
        return target.methods.stream().filter(method -> calls(method, call ->
                call.owner.equals(target.name) && (call.name + "$").contains("$" + handler + "$"))).count();
    }

    /** MixinExtras 在所有注入完成之后才改写方法，此时只能核对它要找的方法和调用是否还在。 */
    private static boolean hasTargets(ClassNode target, AnnotationNode annotation) {
        Object at = value(annotation, "at");
        List<?> points = at instanceof List<?> list ? list : at == null ? List.of() : List.of(at);
        for (String name : strings(annotation, "method")) {
            String plain = name.contains("(") ? name.substring(0, name.indexOf('(')) : name;
            boolean found = target.methods.stream().filter(it -> it.name.equals(plain)).anyMatch(method -> points.stream().allMatch(point ->
                    !(value((AnnotationNode) point, "target") instanceof String wanted)
                            || calls(method, call -> wanted.equals("L" + call.owner + ";" + call.name + call.desc))));
            if (!found) return false;
        }
        return true;
    }

    private static boolean calls(MethodNode method, java.util.function.Predicate<MethodInsnNode> wanted) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && wanted.test(call)) return true;
        }
        return false;
    }

    private static Object value(AnnotationNode annotation, String key) {
        if (annotation.values == null) return null;
        for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            if (key.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        return null;
    }

    private static List<String> strings(AnnotationNode annotation, String key) {
        Object value = value(annotation, key);
        if (value instanceof List<?> list) return list.stream().map(String::valueOf).toList();
        return value == null ? List.of() : List.of(String.valueOf(value));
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
