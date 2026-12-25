# Script Reference

Everything scripts can write. New to scripts? Start with [Your First Script](./First-Script) and [Batch Quests](./Batch-Quests).

Put this on the first line of a script and VS Code completes and explains everything below, so you rarely need this page:

```js
/// <reference path="../contactquests/contactquests.d.ts" />
```

This page describes 1.21.1. A few things are missing on 1.20.1, see [Version Differences](./Version-Differences).

## Basics

| Name | How to write it |
| --- | --- |
| Key | A permanent name you choose, such as `'guild/job_1'`. The 16-digit IDs of FTB Quests work too |
| Item | `'minecraft:apple'`, `'16x minecraft:apple'`, [an item as in the `/give` command](./Version-Differences#item-data), or `Item.of(...)` |
| Text | `'Hello'`, or one for each language: `{ zh_cn: '你好', en_us: 'Hello' }` |
| Several lines | `['First line', 'Second line']`, also for each language |
| `'DEFAULT'` | Follows the chapter or the quest book |

## Inside a batch

`b` in `ContactEvents.quests(b => …)`:

<!-- methods QuestBatch -->

`ContactQuests.batch` and `check` return:

<!-- methods BatchResult -->

Template parameters are listed in [Templates and Import](./Templates-and-Import#the-six-templates).

## Chapter settings

For `b.chapter(key, { … })`, `createChapter` and `updateChapter`.

<!-- table ChapterSettings -->

## Quest settings

For `b.quest(chapter, key, { … })`, `createQuest` and `updateQuest`.

<!-- table QuestDefinition QuestSettings -->

### Shapes

`default`, `circle`, `square`, `rsquare`, `diamond`, `pentagon`, `hexagon`, `octagon`, `heart`, `gear`, `none`, or a shape added by a resource pack.

## Tasks

They go into `tasks`, each with a `type`:

```js
tasks: [
  { type: 'parcel', npc: 'Guildmaster', item: 'minecraft:iron_ingot', count: 16 },
  { type: 'postcard', npc: 'Guildmaster', text: 'It is on the way' }
]
```

Every task accepts:

<!-- table Entry TaskEntry -->

The three mail tasks (`parcel`, `red_packet`, `postcard`) also accept:

<!-- table MailTask -->

All types:

<!-- types TaskTypes -->

`matchComponents` decides whether enchanted or renamed items count:

<!-- table ItemMatching -->

For types of other mods write the full ID, such as `type: 'some_mod:some_task'`. That mod decides what else can be written.

## Rewards

They go into `rewards`, each with a `type`:

```js
rewards: [
  { type: 'red_packet', npc: 'Guildmaster', item: 'minecraft:emerald', count: 2, text: 'Well done' },
  { type: 'xp', xp: 50 }
]
```

Every reward accepts:

<!-- table Entry RewardEntry -->

The six rewards that arrive in the mailbox (`parcel`, `red_packet`, `postcard`, `parcel_random`, `parcel_all_table`, `parcel_choice`) also accept:

<!-- table MailReward -->

All types:

<!-- types RewardTypes -->

Types with a reward table need one of these:

<!-- table TableReward -->

### Reward tables in place

With `tableData` you can write a reward table right there instead of creating one in the editor:

```js
{
  type: 'parcel_choice', npc: 'Guildmaster',
  tableData: {
    title: 'Thank you',
    rewards: [
      { item: 'minecraft:diamond', count: 2 },
      { type: 'red_packet', npc: 'Guildmaster', item: 'minecraft:emerald', count: 8 }
    ]
  },
  optionLabels: ['Two diamonds', 'A big red packet']
}
```

Entries are written like any other reward. Without `type` they give plain items. A larger `weight` is drawn more often.

<!-- table RewardTable -->

## Functions

All of them are for `server_scripts`. `level` is any level, such as `event.server.overworld()` or `player.level`.

### Whole batches

<!-- functions ContactQuests 0 -->

### Single objects

These change one thing at a time. Use `b.quest` for more.

<!-- functions ContactQuests 1 -->

### Tags and quest states

Get `team` from `ContactQuests.getData(player)`. It also has `teamId`, `name`, `isCompleted(object)` and `isStarted(object)`, which take an object from `getQuest`.

<!-- functions ContactQuests 2 -->

### Mail to players

With `ender` set to `true` it arrives at once.

```js
const letter = ContactQuests.createPostcard('Guildmaster', 'See you tomorrow!', ['A promise to meet'], '', false)
ContactQuests.sendMail(player, 'Guildmaster', letter, false)
```

<!-- functions ContactQuests 3 -->

### NPCs that receive mail

Times are in ticks. 20 ticks are one second.

<!-- functions ContactQuests 4 -->

### Changing only the current world

- Changes belong to this world and survive a restart. **They are never written to the quest files of the pack.**
- `null` leaves a value as it is.
- They cannot be used inside a batch.
- Without `Saved` in the name and without the first parameter `level` you get the temporary version, which lasts until quests are loaded again.

<!-- functions ContactQuests 5 -->

### Rarely needed

<!-- functions ContactQuests 6 -->

## Events

```js
ContactEvents.mailReceived(event => {
  if (event.recipient != 'Old John') return
  event.intercept()
  ContactQuests.sendParcel(event.player, 'Old John', [Item.of('minecraft:bread')], false)
})
```

| Event | When |
| --- | --- |
| `ContactEvents.quests` | The world loads or `/reload` runs. Define quests here |
| `ContactEvents.mailReceived` | Mail no quest used has reached a recipient |
| `ContactEvents.tagUnlocked` | A team has unlocked a tag |
| `ContactEvents.mutexChanged` | A quest was locked or unlocked by exclusion |
| `ContactEvents.scriptBlockChanged` | A quest was locked or unlocked by a script |
| `ContactEvents.registerReplacers` | Placeholders for letters can be registered |

### Mail received

`event` in `mailReceived`:

<!-- methods MailReceivedEvent -->

If no quest uses a name, register it first. Otherwise the postbox does not know the recipient:

```js
ServerEvents.loaded(event => {
  ContactQuests.setNpcConfig(event.server.overworld(), 'Notice Board', 20, true)
})
```

### State changes

`event` in `tagUnlocked`, `mutexChanged` and `scriptBlockChanged`:

<!-- methods QuestStateEvent -->

### Your own placeholders

After this, postcard and red packet tasks can contain `<town>`:

```js
ContactEvents.registerReplacers(event => {
  event.registerPostcardTask('town', (player, team) => 'Fogport')
})
```

<!-- methods RegisterReplacersEvent -->

`context` for NPC replies has:

<!-- methods ReplacerContext -->

## Traps of the script engine

- Use `let` instead of `const` inside `for` loops.
- Lists are Java lists with `size()`, `get(i)` and `forEach`.
- The game time is `level.getTime()`.
- `const` at the top of different files does not clash.

## Common mistakes

- **`Unknown item` or `there is no such setting`**: a name is misspelled. The message suggests similar ones.
- **`editXxxSaved` cannot be used inside a batch**: move it outside.
- **A 16-digit ID is not found**: write it in quotes, such as `'1A2B3C4D5E6F7A8B'`.
