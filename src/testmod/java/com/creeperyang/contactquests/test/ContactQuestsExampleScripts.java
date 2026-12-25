package com.creeperyang.contactquests.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;

/**
 * 自带的示例脚本。测试准备脚本时把每个示例包进一个函数登记到这里，ContactEvents 和 ServerEvents 换成 [Events]，
 * 所以执行的是示例原文，又不会影响其他测试。
 */
public final class ContactQuestsExampleScripts {
    private ContactQuestsExampleScripts() {}

    public interface Example { void define(Events contact, Events server); }

    private static final Map<String, Example> examples = new TreeMap<>();

    public static void add(String name, Example example) { examples.put(name, example); }

    static List<String> names() { return examples.keySet().stream().filter(name -> !name.startsWith("docs_")).toList(); }

    /** 文档里可以直接复制的脚本，名字是“docs_页面_第几段”。 */
    static List<String> documented() { return examples.keySet().stream().filter(name -> name.startsWith("docs_")).toList(); }

    /** 重新执行一遍示例，返回它登记的处理函数。 */
    static Events run(String name) {
        var events = new Events();
        examples.get(name).define(events, events);
        return events;
    }

    public static final class Events {
        private final Map<String, List<Consumer<Object>>> handlers = new HashMap<>();

        private void on(String event, Consumer<Object> handler) { handlers.computeIfAbsent(event, key -> new ArrayList<>()).add(handler); }

        public void quests(Consumer<Object> handler) { on("quests", handler); }
        public void mailReceived(Consumer<Object> handler) { on("mailReceived", handler); }
        public void tagUnlocked(Consumer<Object> handler) { on("tagUnlocked", handler); }
        public void registerReplacers(Consumer<Object> handler) { on("registerReplacers", handler); }
        public void loaded(Consumer<Object> handler) { on("loaded", handler); }
        public void tick(Consumer<Object> handler) { on("tick", handler); }

        boolean has(String event) { return handlers.containsKey(event); }

        /** 测试类的方法签名里不能出现 KubeJS 的类型：没装 KubeJS 时，测试框架仍会扫描这些类。 */
        <T> java.util.function.Consumer<T> handler(String event) { return value -> post(event, value); }

        void post(String event, Object value) {
            if (!has(event)) throw new IllegalStateException("The example does not use " + event);
            handlers.get(event).forEach(handler -> handler.accept(value));
        }
    }

    public static final class ServerEvent {
        private final MinecraftServer server;

        ServerEvent(MinecraftServer server) { this.server = server; }

        public MinecraftServer getServer() { return server; }
    }
}
