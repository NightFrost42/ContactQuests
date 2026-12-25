# 接口与事件速查

这一页列出脚本能写的全部内容。刚开始请先看[第一个脚本](./第一个脚本)和[批量任务](./批量任务)。

用 VS Code 写脚本时，第一行加上这句，就有自动补全和说明，不用回来查表：

```js
/// <reference path="../contactquests/contactquests.d.ts" />
```

本页对应 1.21.1。1.20.1 少几样，见[版本差别](./版本差别)。

## 基本写法

| 名称 | 怎么写 |
| --- | --- |
| 键名 | 你自己取的固定名字，例如 `'guild/job_1'`。也可以写 FTB Quests 显示的 16 位 ID |
| 物品 | `'minecraft:apple'`、`'16x minecraft:apple'`、[和 `/give` 命令一样的写法](./版本差别#物品数据)，或 `Item.of(...)` |
| 文字 | `'你好'`，或按语言分开写 `{ zh_cn: '你好', en_us: 'Hello' }` |
| 多行文字 | `['第一行', '第二行']`，也可以按语言分开写 |
| `'DEFAULT'` | 按章节或整本任务书的设置 |

## 批次里的方法

`ContactEvents.quests(b => …)` 里的 `b`：

<!-- methods QuestBatch -->

`ContactQuests.batch` 和 `check` 的返回值：

<!-- methods BatchResult -->

模板的参数见[模板与导入导出](./模板与导入导出#自带的六个模板)。

## 章节能写哪些设置

`b.chapter(键名, { … })`，也用于 `createChapter`、`updateChapter`。

<!-- table ChapterSettings -->

## 任务能写哪些设置

`b.quest(章节, 键名, { … })`，也用于 `createQuest`、`updateQuest`。

<!-- table QuestDefinition QuestSettings -->

### 形状

`default`、`circle`、`square`、`rsquare`、`diamond`、`pentagon`、`hexagon`、`octagon`、`heart`、`gear`、`none`，或资源包里添加的形状。

## 子任务

写在 `tasks` 里，每个都要有 `type`：

```js
tasks: [
  { type: 'parcel', npc: '会长', item: 'minecraft:iron_ingot', count: 16 },
  { type: 'postcard', npc: '会长', text: '已经寄出' }
]
```

所有子任务都能写：

<!-- table Entry TaskEntry -->

寄信的三种（`parcel`、`red_packet`、`postcard`）还能写：

<!-- table MailTask -->

全部类型：

<!-- types TaskTypes -->

`matchComponents` 决定带附魔、改过名的物品算不算：

<!-- table ItemMatching -->

其他模组的类型写完整的 ID，例如 `type: 'some_mod:some_task'`，能写什么由那个模组决定。

## 奖励

写在 `rewards` 里，每个都要有 `type`：

```js
rewards: [
  { type: 'red_packet', npc: '会长', item: 'minecraft:emerald', count: 2, text: '辛苦了' },
  { type: 'xp', xp: 50 }
]
```

所有奖励都能写：

<!-- table Entry RewardEntry -->

寄到邮箱的六种（`parcel`、`red_packet`、`postcard`、`parcel_random`、`parcel_all_table`、`parcel_choice`）还能写：

<!-- table MailReward -->

全部类型：

<!-- types RewardTypes -->

用奖励表的类型，下面两个写一个：

<!-- table TableReward -->

### 直接写奖励表

`tableData` 里可以当场写一张奖励表，不用先在编辑器里建：

```js
{
  type: 'parcel_choice', npc: '会长',
  tableData: {
    title: '谢礼',
    rewards: [
      { item: 'minecraft:diamond', count: 2 },
      { type: 'red_packet', npc: '会长', item: 'minecraft:emerald', count: 8 }
    ]
  },
  optionLabels: ['两颗钻石', '一个大红包']
}
```

表里每一项的写法和普通奖励相同，不写 `type` 就是直接给物品；`weight` 越大越容易抽到。

<!-- table RewardTable -->

## 接口

都在 `server_scripts` 里用。`level` 是任意一个世界，例如 `event.server.overworld()` 或 `player.level`。

### 一次定义一批

<!-- functions ContactQuests 0 -->

### 单个对象

这组接口一次改一个，适合临时加减。成批的内容请用 `b.quest`。

<!-- functions ContactQuests 1 -->

### 标签和任务状态

`team` 用 `ContactQuests.getData(player)` 取得。它还有 `teamId`、`name`、`isCompleted(任务)`、`isStarted(任务)`；要传给它们的任务对象用 `getQuest` 取得。

<!-- functions ContactQuests 2 -->

### 寄信给玩家

`ender` 为 `true` 时立刻送达。

```js
const letter = ContactQuests.createPostcard('会长', '明天见！', ['会长的约定'], '', false)
ContactQuests.sendMail(player, '会长', letter, false)
```

<!-- functions ContactQuests 3 -->

### 收信的 NPC

时间单位是刻，20 刻是 1 秒。

<!-- functions ContactQuests 4 -->

### 只改当前存档

- 改动只属于当前存档，重启后还在，**不会写进整合包的任务文件**。
- 写 `null` 表示不改这一项。
- 不能放进批次。
- 去掉名字里的 `Saved` 和第一个参数 `level`，就是临时的版本：只改内存，重新加载任务后就没了。

<!-- functions ContactQuests 5 -->

### 一般用不到

<!-- functions ContactQuests 6 -->

## 事件

```js
ContactEvents.mailReceived(event => {
  if (event.recipient != '老张') return
  event.intercept()
  ContactQuests.sendParcel(event.player, '老张', [Item.of('minecraft:bread')], false)
})
```

| 事件 | 什么时候发生 |
| --- | --- |
| `ContactEvents.quests` | 进入存档和 `/reload` 时，用来定义任务 |
| `ContactEvents.mailReceived` | 有任务没用掉的邮件寄到收件人 |
| `ContactEvents.tagUnlocked` | 队伍解锁了线索标签 |
| `ContactEvents.mutexChanged` | 任务因互斥而锁住或解开 |
| `ContactEvents.scriptBlockChanged` | 任务被脚本锁住或解开 |
| `ContactEvents.registerReplacers` | 登记明信片里的占位符 |

### 收到邮件

`mailReceived` 的 `event`：

<!-- methods MailReceivedEvent -->

想在有人寄信给某个名字时做点什么，但没有任务用到这个名字，要先登记，否则邮筒会说查无此人：

```js
ServerEvents.loaded(event => {
  ContactQuests.setNpcConfig(event.server.overworld(), '委托板', 20, true)
})
```

### 状态变化

`tagUnlocked`、`mutexChanged`、`scriptBlockChanged` 的 `event`：

<!-- methods QuestStateEvent -->

### 自己的占位符

登记后，明信片和红包任务的文字里可以写 `<town>`：

```js
ContactEvents.registerReplacers(event => {
  event.registerPostcardTask('town', (player, team) => '雾港')
})
```

<!-- methods RegisterReplacersEvent -->

NPC 回信的 `context` 有：

<!-- methods ReplacerContext -->

## 脚本引擎的几个坑

- `for` 循环里不能用 `const`，要写 `let`。
- 列表是 Java 的列表，用 `size()`、`get(i)` 或 `forEach`。
- 游戏时间用 `level.getTime()`。
- 不同文件顶层的 `const` 不会互相冲突。

## 常见错误

- **`Unknown item`、`there is no such setting`**：名字写错了，错误里会给出相近的写法。
- **`editXxxSaved` 报错说不能用在批次里**：把它移到批次外面。
- **按 16 位 ID 引用时找不到**：ID 要加引号写成文字，例如 `'1A2B3C4D5E6F7A8B'`。
