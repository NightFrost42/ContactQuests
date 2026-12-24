package com.creeperyang.contactquests.test;

import java.util.HashMap;
import java.util.Map;

/** 测试脚本把要执行的步骤登记在这里，再由游戏测试逐个调用。 */
public final class ContactQuestsBatchScript {
    private ContactQuestsBatchScript() {}

    /** `ContactEvents.quests` 脚本这次要做什么；空串表示什么都不定义。 */
    public static String phase = "";
    /** 正在测试的事件对象。 */
    public static Object event;
    private static final Map<String, Runnable> steps = new HashMap<>();

    public static void step(String name, Runnable action) { steps.put(name, action); }

    static void run(String name) {
        var action = steps.get(name);
        if (action == null) throw new IllegalStateException("The test script did not register '" + name + "': " + steps.keySet());
        action.run();
    }
}
