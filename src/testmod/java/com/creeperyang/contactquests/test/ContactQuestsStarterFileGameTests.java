package com.creeperyang.contactquests.test;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.player;
import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.quest;
import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.task;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin;
import com.creeperyang.contactquests.compat.kubejs.MailReceivedEventJS;
import com.creeperyang.contactquests.compat.kubejs.QuestBatchJS;
import com.creeperyang.contactquests.compat.kubejs.QuestStateEventJS;
import com.creeperyang.contactquests.config.StarterFiles;
import com.creeperyang.contactquests.data.CollectionSavedData;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.data.RewardDistributionManager;
import com.creeperyang.contactquests.quest.QuestFiles;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.QuestGraphSettings;
import com.creeperyang.contactquests.quest.QuestKeys;
import com.creeperyang.contactquests.quest.QuestObjectSettings;
import com.creeperyang.contactquests.quest.QuestTemplates;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.RewardTypes;
import dev.ftb.mods.ftbquests.quest.task.TaskTypes;
import java.nio.file.Files;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 写给整合包作者的类型声明和示例脚本：声明要和代码一致，示例要真的能用。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsStarterFileGameTests {
    private ContactQuestsStarterFileGameTests() {}

    /** 类型声明里的一个接口，[members] 是成员名和它的类型名。 */
    private record Shape(List<String> parents, Map<String, String> members, Set<String> required) {}

    /** 类型声明里的全部接口，以及各命名空间里的函数。 */
    private record Declarations(Map<String, Shape> shapes, Map<String, Set<String>> functions) {
        private static final Pattern NAMESPACE = Pattern.compile("declare namespace (\\w+) \\{");
        private static final Pattern INTERFACE = Pattern.compile("  interface (\\w+)(?:<\\w+>)?(?: extends ([\\w, <>]+?))? \\{(})?");
        private static final Pattern MEMBER = Pattern.compile("    (?:readonly )?(\\w+)(\\?)?(?:<.*?>)?(?:: (\\w+)|[:(]).*");
        private static final Pattern FUNCTION = Pattern.compile("  function (\\w+).*");

        static Declarations read() {
            var shapes = new HashMap<String, Shape>();
            var functions = new HashMap<String, Set<String>>();
            Shape shape = null;
            String namespace = "";
            for (String line : StarterFiles.INSTANCE.script("contactquests.d.ts").split("\r?\n")) {
                var matcher = NAMESPACE.matcher(line);
                if (matcher.matches()) {
                    namespace = matcher.group(1);
                } else if ((matcher = INTERFACE.matcher(line)).matches()) {
                    shape = new Shape(matcher.group(2) == null ? List.of() : List.of(matcher.group(2).split(", ")), new HashMap<>(), new HashSet<>());
                    if (shapes.put(matcher.group(1), shape) != null) throw new IllegalStateException(matcher.group(1) + " is declared twice");
                    if (matcher.group(3) != null) shape = null;
                } else if (line.equals("  }")) {
                    shape = null;
                } else if (shape != null && (matcher = MEMBER.matcher(line)).matches()) {
                    shape.members().put(matcher.group(1), String.valueOf(matcher.group(3)));
                    if (matcher.group(2) == null) shape.required().add(matcher.group(1));
                } else if ((matcher = FUNCTION.matcher(line)).matches()) {
                    functions.computeIfAbsent(namespace, key -> new TreeSet<>()).add(matcher.group(1));
                }
            }
            return new Declarations(shapes, functions);
        }

        /** 接口的全部成员，包括继承来的。 */
        Set<String> members(String name) {
            var shape = shapes.get(name);
            if (shape == null) throw new IllegalStateException("contactquests.d.ts has no " + name);
            var members = new TreeSet<>(shape.members().keySet());
            shape.parents().forEach(parent -> members.addAll(members(parent)));
            return members;
        }
    }

    /** Kotlin 的 internal 函数编译后名字里带有模块名。 */
    @SuppressWarnings("unchecked")
    private static <T> T call(Object target, String name, Object... arguments) throws Exception {
        for (var method : target.getClass().getDeclaredMethods()) {
            if (!method.getName().equals(name) && !method.getName().startsWith(name + "$") || method.getParameterCount() != arguments.length || method.isSynthetic()) continue;
            method.setAccessible(true);
            try {
                return (T) method.invoke(target, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause() instanceof Exception cause ? cause : e;
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static void same(GameTestHelper helper, String what, Set<String> code, Set<String> declared) {
        var missing = new TreeSet<>(code);
        missing.removeAll(declared);
        var extra = new TreeSet<>(declared);
        extra.removeAll(code);
        helper.assertTrue(missing.isEmpty() && extra.isEmpty(), what + ": contactquests.d.ts lacks " + missing + " and wrongly has " + extra);
    }

    /** 脚本能用的成员：`getName()` 写成 `name`，其余方法用原名。 */
    private static Set<String> scriptMembers(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).filter(method -> Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && !method.getName().contains("$"))
                .filter(method -> !Set.of("equals", "hashCode", "copy").contains(method.getName()) && !method.getName().matches("component\\d+"))
                .map(ContactQuestsStarterFileGameTests::scriptName).collect(Collectors.toCollection(TreeSet::new));
    }

    private static String scriptName(Method method) {
        String name = method.getName();
        return method.getParameterCount() == 0 && name.matches("get[A-Z].*") ? Character.toLowerCase(name.charAt(3)) + name.substring(4) : name;
    }

    /** 去掉这个版本的 FTB Quests 没有的设置。为了和 1.21.1 共用脚本，写了也不报错，但不起作用，所以不列进声明。 */
    private static Set<String> supported(Set<String> fields) {
        var result = new TreeSet<>(fields);
        result.removeAll(Set.of("preset", "defaultPreset", "dependencyControlPoints", "dependencyLineVisibility", "disableRecipeMod"));
        return result;
    }

    @GameTest(template = "contactquestsgametests.empty")
    public static void typeDeclarationsMatchTheCode(GameTestHelper helper) throws Exception {
        var types = Declarations.read();
        var level = helper.getLevel();
        same(helper, "Chapter settings", supported(QuestGraphSettings.INSTANCE.getChapterFields()), types.members("ChapterSettings"));
        same(helper, "Quest settings", supported(QuestGraphSettings.INSTANCE.getQuestFields()), types.members("QuestSettings"));

        String id = "cqtest:types/" + java.util.UUID.randomUUID();
        ContactQuestsQuestBatchGameTests.apply(helper, batch -> {
            batch.chapter(id);
            batch.quest(id, id + "/a");
        });
        Quest quest = quest(id + "/a");
        for (var kind : List.of(QuestKeys.Kind.TASK, QuestKeys.Kind.REWARD)) {
            var registered = kind == QuestKeys.Kind.TASK ? TaskTypes.TYPES.keySet() : RewardTypes.TYPES.keySet();
            var declared = types.shapes().get(kind == QuestKeys.Kind.TASK ? "TaskTypes" : "RewardTypes").members();
            var names = new TreeSet<String>();
            for (ResourceLocation type : registered) {
                if (!Set.of("contactquests", "ftbquests").contains(type.getNamespace())) continue;
                QuestObjectBase object = call(QuestObjectSettings.INSTANCE, "create", kind, 0x6123L, quest, type.toString());
                String name = call(QuestObjectSettings.INSTANCE, "typeName", kind, object);
                names.add(name);
                helper.assertTrue(declared.containsKey(name), "contactquests.d.ts has no " + kind.getId() + " type " + name);
                Set<String> fields = call(QuestObjectSettings.INSTANCE, "fields", level, object);
                var code = new TreeSet<>(Set.of("key"));
                for (String field : fields) code.add(call(QuestObjectSettings.INSTANCE, "shortName", field, object, fields));
                same(helper, "The " + name + " " + kind.getId(), code, types.members(declared.get(name)));
            }
            same(helper, "The " + kind.getId() + " types", names, declared.keySet());
        }
        QuestGraphService.INSTANCE.deleteChapter(level, id);

        var templates = types.shapes().get("Templates").members();
        same(helper, "The templates", Set.copyOf(QuestTemplates.INSTANCE.getBundled()), templates.keySet());
        for (var template : templates.entrySet()) {
            var parameters = QuestTemplates.INSTANCE.load(template.getKey()).getParameters();
            same(helper, "The template " + template.getKey(), parameters.keySet(), types.members(template.getValue()));
            same(helper, "What must be written for " + template.getKey(), parameters.entrySet().stream().filter(entry -> entry.getValue() == null)
                    .map(Map.Entry::getKey).collect(Collectors.toSet()), types.shapes().get(template.getValue()).required());
        }
        same(helper, "What every template takes", QuestTemplates.INSTANCE.getShared(), types.members("TemplateBasics"));

        // 供模组自己调用的几个方法不算脚本接口。
        var functions = Arrays.stream(ContactKubeJSPlugin.class.getDeclaredMethods()).filter(method -> Modifier.isPublic(method.getModifiers())
                        && Modifier.isStatic(method.getModifiers()) && !method.isSynthetic() && !method.getName().contains("$"))
                .map(Method::getName).filter(name -> !Set.of("init", "reload", "loadPersistentData").contains(name)).collect(Collectors.toSet());
        same(helper, "ContactQuests", functions, types.functions().get("ContactQuests"));
        same(helper, "ContactEvents", ContactKubeJSPlugin.INSTANCE.getGROUP().getHandlers().keySet(), types.functions().get("ContactEvents"));
        for (var entry : Map.of("QuestBatch", QuestBatchJS.class, "BatchResult", QuestGraphBatch.Result.class, "MailReceivedEvent", MailReceivedEventJS.class,
                "QuestStateEvent", QuestStateEventJS.class, "RegisterReplacersEvent", ContactKubeJSPlugin.RegisterReplacersEvent.class).entrySet()) {
            var members = scriptMembers(entry.getValue());
            // 旧写法继续有效，但只推荐 isPostcard。
            if (members.remove("postcard")) members.add("isPostcard");
            same(helper, entry.getKey(), members, types.members(entry.getKey()));
        }
        var context = scriptMembers(CollectionSavedData.ReplacerContext.class);
        context.remove("toString");
        same(helper, "ReplacerContext", context, types.members("ReplacerContext"));
        helper.succeed();
    }

    private static QuestGraphBatch.Result define(GameTestHelper helper, ContactQuestsExampleScripts.Events example) {
        return ContactKubeJSPlugin.batch(helper.getLevel().getServer(), example.handler("quests"));
    }

    private static List<Quest> quests(GameTestHelper helper, String chapter) {
        return QuestGraphService.INSTANCE.listQuests(helper.getLevel(), chapter);
    }

    /** 等到刻数是一百的倍数再执行，示例只在这时检查要不要更新。 */
    private static void onExampleTick(GameTestHelper helper, Runnable action) {
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0] || helper.getLevel().getServer().getTickCount() % 100 != 0) return;
            done[0] = true;
            action.run();
            helper.succeed();
        });
    }

    /** 到目前为止寄给 [player]、还没有送达的邮件，写成文字方便查找。 */
    private static String mail(ServerPlayer player) {
        var level = player.serverLevel();
        RewardDistributionManager.INSTANCE.flush(level);
        var saved = RewardDeliverySavedData.Companion.get(level).save(new CompoundTag());
        return saved.getList("PendingRewards", 10).stream().map(CompoundTag.class::cast).filter(entry -> entry.getUUID("uuid").equals(player.getUUID()))
                .map(CompoundTag::toString).collect(Collectors.joining("\n"));
    }

    @GameTest(template = "contactquestsgametests.empty")
    public static void bundledExamplesDefineQuests(GameTestHelper helper) {
        helper.assertTrue(ContactQuestsExampleScripts.names().equals(StarterFiles.INSTANCE.getExamples().stream().sorted().toList()),
                "Not every example was prepared: " + ContactQuestsExampleScripts.names());
        var chapters = Map.of("adventurer_guild", "guild", "story_branch", "story", "faction_reputation", "faction", "dynamic_trader", "trader",
                "random_commissions", "commissions", "ai_npc_commission", "ai_hunter");
        chapters.forEach((name, chapter) -> {
            var example = ContactQuestsExampleScripts.run(name);
            var result = define(helper, example);
            helper.assertTrue(result.getOk() && result.getCreated() > 0 && QuestGraphService.INSTANCE.getChapter(helper.getLevel(), chapter) != null, name + ": " + result);
            var again = define(helper, example);
            helper.assertTrue(again.getCreated() + again.getUpdated() + again.getRemoved() == 0, name + " changes its quests every time: " + again);
            for (Quest quest : quests(helper, chapter)) helper.assertTrue(!quest.getTasks().isEmpty() && !quest.getRawTitle().isBlank(), name + " has an unfinished quest");
        });

        var guild = quests(helper, "guild");
        helper.assertTrue(guild.size() == 5 && quest("guild/bread").streamDependencies().toList().equals(List.of(quest("guild/iron")))
                && task("guild/pearls", 0).getMaxProgress() == 8, "The guild is not complete");
        QuestGraphService.INSTANCE.deleteQuest(helper.getLevel(), "guild/member");

        // 两条路互斥，选了一条，另一条就锁住，后面的任务也只出现一边。
        var player = player(helper.getLevel());
        var team = ContactKubeJSPlugin.getData(player);
        complete(team, quest("story/start"));
        helper.assertTrue(team.canStartTasks(quest("story/help")) && team.canStartTasks(quest("story/sell")), "Both paths should be open");
        complete(team, quest("story/sell"));
        helper.assertTrue(!team.canStartTasks(quest("story/help")), "The other path is still open");
        helper.assertTrue(!team.canStartTasks(quest("story/sell_end")) && ContactKubeJSPlugin.addTag(team, "陌生人的暗号") && team.canStartTasks(quest("story/sell_end"))
                && !quest("story/help_end").isVisible(team), "The tag does not open the next quest");

        chapters.values().forEach(chapter -> QuestGraphService.INSTANCE.deleteChapter(helper.getLevel(), chapter));
        helper.succeed();
    }

    /** 文档里的每段脚本和每个导入文件都照原样执行一遍；同一页的例子前后相连，所以换页才清理。 */
    @GameTest(template = "contactquestsgametests.empty")
    public static void documentedExamplesWork(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String page = "";
        for (String name : ContactQuestsExampleScripts.documented()) {
            String next = name.substring(0, name.lastIndexOf('_'));
            if (!next.equals(page)) forgetDocuments(level);
            page = next;
            var example = ContactQuestsExampleScripts.run(name);
            if (example.has("quests")) {
                var result = define(helper, example);
                helper.assertTrue(result.getOk() && result.getCreated() + result.getUpdated() + result.getRemoved() > 0, name + ": " + result);
            }
            var event = new ContactQuestsExampleScripts.ServerEvent(level.getServer());
            for (String moment : List.of("loaded", "tick")) if (example.has(moment)) example.post(moment, event);
            if (example.has("tick")) helper.assertTrue(quest("guild/today") != null, name + " did not add its quest");
            if (example.has("registerReplacers")) example.post("registerReplacers", new ContactKubeJSPlugin.RegisterReplacersEvent());
            if (example.has("mailReceived")) for (String npc : List.of("老张", "Old John")) {
                int before = mail(player).length();
                var letter = new MailReceivedEventJS(player, npc, List.of(new ItemStack(Items.PAPER)), true);
                example.post("mailReceived", letter);
                helper.assertTrue(!letter.isIntercepted() || mail(player).length() > before, name + " takes the mail without an answer");
            }
        }
        forgetDocuments(level);
        try (var files = Files.list(QuestFiles.INSTANCE.getFolder())) {
            for (var file : files.filter(path -> path.getFileName().toString().startsWith("docs_")).sorted().toList()) {
                var result = QuestFiles.INSTANCE.load(level, file.getFileName().toString(), false);
                helper.assertTrue(result.getOk() && result.getCreated() > 1, file.getFileName() + ": " + result);
                forgetDocuments(level);
            }
        }
        helper.succeed();
    }

    private static void forgetDocuments(ServerLevel level) {
        for (String chapter : List.of("guild", "my_story")) {
            if (QuestGraphService.INSTANCE.getChapter(level, chapter) != null) QuestGraphService.INSTANCE.deleteChapter(level, chapter);
        }
    }

    private static String goods(List<Quest> quests) {
        return quests.stream().map(quest -> ((ParcelTask) quest.getTasks().iterator().next()).getItemStack().getItem().toString()).sorted().toList().toString();
    }

    private static void complete(TeamData team, Quest quest) { quest.getTasks().forEach(task -> team.setProgress(task, task.getMaxProgress())); }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void dailyOrdersExample(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld();
        onExampleTick(helper, () -> {
            long time = level.getDayTime();
            var example = ContactQuestsExampleScripts.run("daily_orders");
            var event = new ContactQuestsExampleScripts.ServerEvent(level.getServer());
            try {
                level.setDayTime(24_000 * 40 + 500);
                example.post("tick", event);
                var first = quests(helper, "daily");
                helper.assertTrue(first.size() == 3 && quest("daily/40/1") != null, "The orders of the day are missing: " + first);
                String items = goods(first);
                example.post("tick", event);
                helper.assertTrue(quests(helper, "daily").equals(first), "The orders changed during the day");
                level.setDayTime(24_000 * 41);
                example.post("tick", event);
                var second = quests(helper, "daily");
                helper.assertTrue(second.size() == 3 && quest("daily/40/1") == null && quest("daily/41/3") != null, "The old orders were not replaced: " + second);
                helper.assertTrue(!items.equals(goods(second)),
                        "The next day has the same orders: " + items);
            } finally {
                level.setDayTime(time);
                QuestGraphService.INSTANCE.deleteChapter(level, "daily");
            }
        });
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void dynamicTraderExample(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld();
        var clock = (ServerLevelData) level.getLevelData();
        onExampleTick(helper, () -> {
            long time = level.getGameTime();
            var example = ContactQuestsExampleScripts.run("dynamic_trader");
            var event = new ContactQuestsExampleScripts.ServerEvent(level.getServer());
            define(helper, example);
            var prices = new HashSet<Integer>();
            try {
                for (int round = 1; round <= 8; round++) {
                    clock.setGameTime(24_000L * round);
                    example.post("tick", event);
                    int price = ((ParcelReward) quest("trader/iron").getRewards().iterator().next()).getCount();
                    helper.assertTrue(price >= 2 && price <= 6, "The price is out of range: " + price);
                    prices.add(price);
                }
            } finally {
                clock.setGameTime(time);
                QuestGraphService.INSTANCE.deleteChapter(level, "trader");
            }
            helper.assertTrue(prices.size() > 2, "The price does not change: " + prices);
        });
    }

    @GameTest(template = "contactquestsgametests.empty")
    public static void randomCommissionsExample(GameTestHelper helper) {
        var level = helper.getLevel();
        var example = ContactQuestsExampleScripts.run("random_commissions");
        var player = player(level);
        var team = ContactKubeJSPlugin.getData(player);
        String key = "commissions/" + team.getTeamId() + "/";
        example.post("loaded", new ContactQuestsExampleScripts.ServerEvent(level.getServer()));
        define(helper, example);
        var other = new MailReceivedEventJS(player, "别人", List.of(new ItemStack(Items.PAPER)), true);
        example.post("mailReceived", other);
        helper.assertTrue(!other.isIntercepted() && quests(helper, "commissions").isEmpty(), "Mail to somebody else was taken");

        var letter = new MailReceivedEventJS(player, "委托板", List.of(new ItemStack(Items.PAPER)), true);
        example.post("mailReceived", letter);
        var first = quest(key + 1);
        String reply = mail(player);
        helper.assertTrue(letter.isIntercepted() && first != null && !first.isVisible(team), "The commission is missing or visible too early");
        helper.assertTrue(reply.contains("写道") && reply.contains("commission/" + team.getTeamId()), "The reply does not bring the tag: " + reply);
        ContactKubeJSPlugin.addTag(team, "commission/" + team.getTeamId());
        helper.assertTrue(first.isVisible(team) && !first.isVisible(ContactKubeJSPlugin.getData(player(level))), "The commission is not only for this team");

        example.post("mailReceived", new MailReceivedEventJS(player, "委托板", List.of(new ItemStack(Items.PAPER)), true));
        helper.assertTrue(quest(key + 2) == null && mail(player).contains("还没有完成"), "A second commission was handed out");
        complete(team, first);
        helper.assertTrue(team.isCompleted(first), "The commission cannot be completed");
        example.post("mailReceived", new MailReceivedEventJS(player, "委托板", List.of(new ItemStack(Items.PAPER)), true));
        helper.assertTrue(quest(key + 2) != null && quest(key + 1) == null, "There is no next commission");
        QuestGraphService.INSTANCE.deleteChapter(level, "commissions");
        ContactKubeJSPlugin.removeNpcConfig(level, "委托板");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty")
    public static void factionReputationExample(GameTestHelper helper) {
        var level = helper.getLevel();
        var example = ContactQuestsExampleScripts.run("faction_reputation");
        var player = player(level);
        String npc = "守卫队长";
        example.post("loaded", new ContactQuestsExampleScripts.ServerEvent(level.getServer()));
        define(helper, example);
        var postcard = new MailReceivedEventJS(player, npc, List.of(new ItemStack(Items.DIAMOND)), true);
        var dirt = new MailReceivedEventJS(player, npc, List.of(new ItemStack(Items.DIRT)), false);
        example.post("mailReceived", postcard);
        example.post("mailReceived", dirt);
        helper.assertTrue(!postcard.isIntercepted() && !dirt.isIntercepted() && mail(player).isEmpty(), "Mail without gifts was taken");

        var gifts = new MailReceivedEventJS(player, npc, List.of(new ItemStack(Items.DIAMOND), new ItemStack(Items.DIRT, 5)), false);
        example.post("mailReceived", gifts);
        String first = mail(player);
        helper.assertTrue(gifts.isIntercepted() && first.contains("声望：10") && !first.contains("守卫队的朋友") && first.contains("minecraft:dirt"), "Wrong answer to the first gift: " + first);
        example.post("mailReceived", new MailReceivedEventJS(player, npc, List.of(new ItemStack(Items.GOLD_INGOT, 5)), false));
        String second = mail(player);
        helper.assertTrue(second.contains("守卫队的朋友") && !second.contains("守卫队的英雄"), "The first rank is missing: " + second);
        example.post("mailReceived", new MailReceivedEventJS(player, npc, List.of(new ItemStack(Items.DIAMOND, 64)), false));
        helper.assertTrue(mail(player).contains("守卫队的英雄"), "The second rank is missing");

        var team = ContactKubeJSPlugin.getData(player);
        complete(team, quest("faction/intro"));
        helper.assertTrue(!team.canStartTasks(quest("faction/friend")) && ContactKubeJSPlugin.addTag(team, "守卫队的朋友") && team.canStartTasks(quest("faction/friend")),
                "The rank does not open the quest");
        QuestGraphService.INSTANCE.deleteChapter(level, "faction");
        ContactKubeJSPlugin.removeNpcConfig(level, npc);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty")
    public static void mailEventTellsPostcardsApart(GameTestHelper helper) {
        var player = player(helper.getLevel());
        for (boolean postcard : new boolean[]{true, false}) {
            ContactQuestsBatchScript.event = new MailReceivedEventJS(player, "somebody", postcard ? List.of(ItemStack.EMPTY) : List.of(), postcard);
            ContactQuestsBatchScript.run("mail event");
        }
        ContactQuestsBatchScript.event = null;
        helper.succeed();
    }
}
