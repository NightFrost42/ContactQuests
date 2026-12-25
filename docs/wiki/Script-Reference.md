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

| Call | Meaning |
| --- | --- |
| `server` | The server |
| `chapter(key, settings?)` | Defines a chapter: created if missing, otherwise changed to match. Returns the key |
| `quest(chapter, key, definition?)` | Defines a quest: created if missing, otherwise changed to match. Settings that are left out go back to their defaults, except `tasks`, `rewards`, `x` and `y`, which stay as they are. Returns the key |
| `template(name, parameters)` | Fills in a template and returns the keys of the new quests. Your own templates go into `config/contactquests/quests/templates` |
| `remove(key)` | Removes a quest, chapter, task or reward. Returns `false` if there is none |

`ContactQuests.batch` and `check` return:

| Call | Meaning |
| --- | --- |
| `ok` | Whether there were no problems |
| `created` | How many were created |
| `updated` | How many were changed |
| `removed` | How many were removed |
| `errors` | All problems, each with its location |

Template parameters are listed in [Templates and Import](./Templates-and-Import#the-six-templates).

## Chapter settings

For `b.chapter(key, { … })`, `createChapter` and `updateChapter`.

| Field | Value | Meaning |
| --- | --- | --- |
| `title` | text | Title |
| `subtitle` | one or more lines | Text under the title |
| `locale` | language code | Language of texts that are not split by language |
| `icon` | item | Icon |
| `tags` | list of texts | Tags of FTB Quests, unrelated to the tags players unlock |
| `customId` | text | ID for other mods |
| `defaultQuestShape` | see [shapes](#shapes) | Default shape of quests in this chapter |
| `defaultQuestSize` | number | Default size, 0.0625 to 8 |
| `defaultMinWidth` | number | Default minimum width of the quest window, 0 to 3000 |
| `defaultPreset` | text | Visual preset of the quest book |
| `progressionMode` | `'default'` / `'linear'` / `'flexible'` | How quests progress |
| `consumeItems` | `true` / `false` / `'DEFAULT'` | Whether submitted items are taken |
| `autofocusId` | key | Quest to centre on, which must be in this chapter |
| `disableToast` | `true` / `false` | No popup on completion |
| `alwaysInvisible` | `true` / `false` | Players never see this chapter |
| `defaultHideDependencyLines` | `true` / `false` | Hide dependency lines by default |
| `hideQuestDetailsUntilStartable` | `true` / `false` | Hide quest details until the quest can be started |
| `hideQuestUntilDepsComplete` | `true` / `false` | Hide quests until their dependencies are complete |
| `hideQuestUntilDepsVisible` | `true` / `false` | Hide quests until their dependencies are visible |
| `hideTextUntilComplete` | `true` / `false` | Hide the description until completion |
| `defaultRepeatable` | `true` / `false` | Quests can be repeated by default |
| `requireSequentialTasks` | `true` / `false` | Tasks must be done in order |

## Quest settings

For `b.quest(chapter, key, { … })`, `createQuest` and `updateQuest`.

| Field | Value | Meaning |
| --- | --- | --- |
| `tasks` | list of tasks | What to do. Left as it is when not written |
| `rewards` | list of rewards | The rewards. Left as they are when not written |
| `title` | text | Title |
| `subtitle` | text | Text under the title |
| `description` | one or more lines | Description, one element for each line |
| `locale` | language code | Language of texts that are not split by language |
| `icon` | item | Icon |
| `tags` | list of texts | Tags of FTB Quests, unrelated to the tags players unlock |
| `customId` | text | ID for other mods |
| `x` | number | Position, growing to the right. Placed automatically when left out |
| `y` | number | Position, growing downwards |
| `shape` | see [shapes](#shapes) | Shape of the icon |
| `size` | number | Size from 0 to 8, where 0 uses the default of the chapter |
| `iconScale` | number | Icon size, 0.1 to 2 |
| `preset` | text | Visual preset of the quest book |
| `guidePage` | text | Guidebook page to open |
| `dependencies` | list of keys | Quests to finish first. Quests defined later work too |
| `dependencyRequirement` | `'all_completed'` / `'one_completed'` / `'all_started'` / `'one_started'` | Whether all, one, or only started dependencies are needed |
| `minRequiredDependencies` | number | How many dependencies are needed, where 0 means all |
| `dependencyControlPoints` | see description | Bends of the dependency lines |
| `dependencyLineVisibility` | see description | Show or hide single dependency lines |
| `requiredTags` | list of texts | Tags the team must have unlocked |
| `tagMode` | `'ANY'` / `'ALL'` | Whether one tag is enough |
| `hideWithoutTags` | `true` / `false` | Hidden without the tags |
| `mutex` | list of keys | Finishing these locks this quest |
| `mutexMode` | `'ANY'` / `'ALL'` / `'NUMBER'` | How many of them it takes |
| `mutexCount` | number | The number for `mutexMode: 'NUMBER'` |
| `hideIfLocked` | `true` / `false` | Hidden while locked |
| `canRepeat` | `true` / `false` / `'DEFAULT'` | Can be repeated |
| `repeatCooldown` | number | Seconds to wait before repeating |
| `optional` | `true` / `false` | Not needed to complete the chapter |
| `progressionMode` | `'default'` / `'linear'` / `'flexible'` | How quests progress |
| `requireSequentialTasks` | `true` / `false` / `'DEFAULT'` | Tasks must be done in order |
| `maxCompletableDependents` | number | How many follow-up quests may be completed, where 0 means any number |
| `ignoreRewardBlocking` | `true` / `false` | Rewards can be claimed even while rewards are blocked |
| `invisible` | `true` / `false` | Invisible until completed |
| `invisibleUntilTasks` | number | Number of finished tasks that reveal an invisible quest |
| `hideUntilDepsVisible` | `true` / `false` / `'DEFAULT'` | Hidden until its dependencies are visible |
| `hideUntilDepsComplete` | `true` / `false` / `'DEFAULT'` | Hidden until its dependencies are complete |
| `hideDetailsUntilStartable` | `true` / `false` / `'DEFAULT'` | Hide the details until the quest can be started |
| `hideTextUntilComplete` | `true` / `false` / `'DEFAULT'` | Hide the description until completion |
| `hideDependencyLines` | `true` / `false` / `'DEFAULT'` | Hide the lines to its dependencies |
| `hideDependentLines` | `true` / `false` | Hide the lines to quests that depend on it |
| `hideLockIcon` | `true` / `false` | Hide the lock icon |
| `disableRecipeMod` | `true` / `false` / `'DEFAULT'` | Not shown in JEI and similar mods |
| `minWidth` | number | Minimum width of the quest window, 0 to 3000 |
| `disableToast` | `true` / `false` | No popup on completion |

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

| Field | Value | Meaning |
| --- | --- | --- |
| `key` | key | Its own key. Recommended if the list may change later; otherwise its position counts |
| `title` | text | Title, generated when left out |
| `locale` | language code | Language of a title that is not split by language |
| `icon` | item | Icon |
| `tags` | list of texts | Tags of FTB Quests |
| `customId` | text | ID for other mods |
| `optionalTask` | `true` / `false` | The quest can be completed without it |
| `disableToast` | `true` / `false` | No popup on completion |

The three mail tasks (`parcel`, `red_packet`, `postcard`) also accept:

| Field | Value | Meaning |
| --- | --- | --- |
| `npc` | text | Name of the recipient, which players write on the mail |
| `count` | number | How many to mail, 1 by default |

All types:

| `type` | Purpose | Its own fields |
| --- | --- | --- |
| `parcel` | Mail items | `item` The item; `matchComponents` |
| `red_packet` | Mail a red packet | `item` The item inside the red packet; `text` The blessing to write. Anything goes when left out; `matchComponents` |
| `postcard` | Mail a postcard | `text` The words to write. Anything goes when left out; `style` Postcard style such as `contact:default`. Any style when left out |
| `item` | Have or submit items | `item` The item; `count` Amount; `consumeItems` Whether the items are taken; `onlyFromCrafting` Only crafted items count; `taskScreenOnly` Only accepted by a task screen block; `matchComponents` |
| `checkmark` | A box the player ticks | none |
| `custom` | Completed by other scripts | none |
| `xp` | Submit experience | `value` Amount needed; `points` `true` for points, `false` for levels |
| `dimension` | Visit a dimension | `dimension` For example `minecraft:the_nether` |
| `stat` | Reach a statistic | `stat` For example `minecraft:mob_kills`; `value` Amount needed |
| `kill` | Kill mobs | `entity` Entity ID such as `minecraft:zombie`; `entityTypeTag` Entity tag, used instead of `entity`; `value` How many; `customName` Only mobs with this name count; `nbtFilter` Only mobs with this data count, for example `{IsBaby:1b}` |
| `location` | Reach a place | `dimension` Dimension such as `minecraft:the_nether`; `ignoreDimension` Any dimension; `position` One corner of the area; `size` Size of the area |
| `advancement` | Earn an advancement | `advancement` For example `minecraft:story/root`; `criterion` Only this criterion is needed |
| `observation` | Look at a block or mob | `timer` How many ticks, 20 for one second; `observationType` Kind of the target; `observeType` Old name of `observationType`; `toObserve` The target, for example `minecraft:beacon` |
| `interaction` | Interact with a block or mob | `interactionType` Kind of the target; `toInteract` The target, for example `minecraft:bell` |
| `biome` | Visit a biome | `biome` Biome ID, or a tag starting with `#` |
| `structure` | Find a structure | `structure` Structure ID, or a tag starting with `#` |
| `gamestage` | Have a game stage | `stage` Name of the stage; `teamStage` Counted for the team |
| `fluid` | Submit a fluid | `fluid` Fluid ID such as `minecraft:lava`; `amount` Amount, 1000 for one bucket |
| `forge_energy` | Supply energy | `value` Amount needed; `maxInput` Most energy accepted per tick, where 0 means any amount |

`matchComponents` decides whether enchanted or renamed items count:

| Field | Value | Meaning |
| --- | --- | --- |
| `matchComponents` | `'none'` / `'fuzzy'` / `'strict'` | `'none'` only looks at the kind of item, `'fuzzy'` needs the given data, `'strict'` needs exactly the same data |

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

| Field | Value | Meaning |
| --- | --- | --- |
| `key` | key | Its own key. Recommended if the list may change later; otherwise its position counts |
| `title` | text | Title, generated when left out |
| `locale` | language code | Language of a title that is not split by language |
| `icon` | item | Icon |
| `tags` | list of texts | Tags of FTB Quests |
| `customId` | text | ID for other mods |
| `teamReward` | `true` / `false` / `'DEFAULT'` | One for each player, or one for the whole team |
| `auto` | `'default'` / `'disabled'` / `'enabled'` / `'no_toast'` / `'invisible'` | Claimed automatically without a click |
| `excludeFromClaimAll` | `true` / `false` | Skipped by “claim all” |
| `ignoreRewardBlocking` | `true` / `false` | Can be claimed even while rewards are blocked |
| `disableRewardScreenBlur` | `true` / `false` | No blurred background on the reward screen |

The six rewards that arrive in the mailbox (`parcel`, `red_packet`, `postcard`, `parcel_random`, `parcel_all_table`, `parcel_choice`) also accept:

| Field | Value | Meaning |
| --- | --- | --- |
| `npc` | text | Name of the sender |
| `ender` | `true` / `false` | Delivered to the ender mailbox |
| `isTeamReward` | `true` / `false` | Multiplies the amount by the size of the team |
| `teamRewardMultiplier` | number | Another multiplier for `isTeamReward`, 1 by default |
| `unlockTags` | list of texts | Tags unlocked when the player opens the mail. Tags written as words are shown to players; for internal names such as `guild_member` they only read "You found a new clue". To name one, add `contactquests.tag.guild_member` to a language file in a resource pack |
| `hideContents` | `true` / `false` | Keeps the contents secret until it is claimed |

All types:

| `type` | Purpose | Its own fields |
| --- | --- | --- |
| `parcel` | A parcel | `item` The item; `count` Amount; `randomBonus` Adds a random amount from 0 to this |
| `red_packet` | A red packet | `item` The item inside; `count` Amount; `randomBonus` Adds a random amount from 0 to this; `text` The blessing |
| `postcard` | A postcard | `text` The words, with `\n` for a new line; `style` Postcard style such as `contact:default` |
| `parcel_random` | One random entry of a reward table | `tableId`; `tableData` |
| `parcel_all_table` | Everything in a reward table | `tableId`; `tableData` |
| `parcel_choice` | The player picks one entry of a reward table | `templateGroup` Which group of letters from `config/contactquests/choice_templates.json` the player can write; `optionLabels` Names of the options, in order; `tableId`; `tableData` |
| `item` | Items without mail | `item` The item; `count` Amount; `randomBonus` Adds a random amount from 0 to this; `onlyOne` Not given to players who already have one |
| `command` | Run a command | `command` `{p}` stands for the player; `permissionLevel` Permission level, 0 to 4; `silent` Hide the output; `feedbackMessage` Message shown to the player |
| `custom` | Handled by other scripts | none |
| `xp` | Experience points | `xp` Experience points |
| `xp_levels` | Experience levels | `xpLevels` Levels |
| `advancement` | Grant an advancement | `advancement` ID of the advancement; `criterion` Only this criterion |
| `toast` | Show a popup | `description` Text of the popup |
| `gamestage` | Add or remove a game stage | `stage` Name of the stage; `remove` `true` removes it |
| `currency` | Currency, which needs another mod | `amount` Amount |
| `random` | Reward tables without mail | `tableId`; `tableData` |
| `loot` | Reward tables without mail | `tableId`; `tableData` |
| `choice` | Reward tables without mail | `tableId`; `tableData` |
| `all_table` | Reward tables without mail | `tableId`; `tableData` |

Types with a reward table need one of these:

| Field | Value | Meaning |
| --- | --- | --- |
| `tableId` | text | 16-digit ID of a reward table of the quest book |
| `tableData` | reward table | A reward table written right here |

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

| Field | Value | Meaning |
| --- | --- | --- |
| `title` | text | Title |
| `icon` | item | Icon |
| `tags` | list of texts | Tags of FTB Quests |
| `empty_weight` | number | Weight of getting nothing |
| `loot_size` | number | How many entries are drawn |
| `hide_tooltip` | `true` / `false` | Do not list the contents |
| `use_title` | `true` / `false` | Show the title of the table |
| `loot_table_id` | text | Loot table to use |
| `filename` | text | File name |
| `loot_crate` | object | Settings of the loot crate |
| `rewards` | list of rewards | The entries |

## Functions

All of them are for `server_scripts`. `level` is any level, such as `event.server.overworld()` or `player.level`.

### Whole batches

| Call | Meaning |
| --- | --- |
| `ContactQuests.batch(server, define)` | Defines many quests at once. Nothing changes unless everything is correct; otherwise it throws an error that lists every problem. `ContactEvents.quests` is simpler if quests only change on load and `/reload` |
| `ContactQuests.check(server, define)` | Same as `batch`, but only checks |

### Single objects

These change one thing at a time. Use `b.quest` for more.

| Call | Meaning |
| --- | --- |
| `ContactQuests.createChapter(level, key, titleOrSettings?)` | Creates a chapter. An existing one is returned unchanged |
| `ContactQuests.createQuest(level, chapter, key, titleOrSettings?)` | Creates a quest. An existing one is returned unchanged |
| `ContactQuests.publishQuest(level, chapter, key, settings, tasks, rewards)` | Creates a quest together with its tasks and rewards |
| `ContactQuests.addTask(level, quest, key, type, data?)` | Adds a task to a quest |
| `ContactQuests.addReward(level, quest, key, type, data?)` | Adds a reward to a quest |
| `ContactQuests.getChapter(level, key)` | Returns `null` if there is none |
| `ContactQuests.getQuest(level, key)` | Returns `null` if there is none |
| `ContactQuests.getTask(level, key)` | Returns `null` if there is none |
| `ContactQuests.getReward(level, key)` | Returns `null` if there is none |
| `ContactQuests.listChapters(level)` | All chapters |
| `ContactQuests.listQuests(level, chapter)` | All quests of a chapter |
| `ContactQuests.listTasks(level, quest)` | All tasks of a quest |
| `ContactQuests.listRewards(level, quest)` | All rewards of a quest |
| `ContactQuests.updateChapter(level, key, settings)` | Changes only the given settings. Returns whether anything changed |
| `ContactQuests.updateQuest(level, key, settings)` | Changes only the given settings. Returns whether anything changed |
| `ContactQuests.updateTask(level, key, changes)` | Changes only what is given, for example `{ count: 5 }` |
| `ContactQuests.updateReward(level, key, changes)` | Changes only what is given, for example `{ count: 5 }` |
| `ContactQuests.moveQuest(level, quest, chapter)` | Moves a quest to another chapter |
| `ContactQuests.deleteChapter(level, key)` | Deletes a chapter |
| `ContactQuests.deleteQuest(level, key)` | Deletes a quest |
| `ContactQuests.deleteTask(level, key)` | Deletes a task |
| `ContactQuests.deleteReward(level, key)` | Deletes a reward |

### Tags and quest states

Get `team` from `ContactQuests.getData(player)`. It also has `teamId`, `name`, `isCompleted(object)` and `isStarted(object)`, which take an object from `getQuest`.

| Call | Meaning |
| --- | --- |
| `ContactQuests.getData(player)` | Quest progress of the player's team |
| `ContactQuests.addTag(team, tag)` | Unlocks a tag. Returns `false` if the team already has it |
| `ContactQuests.removeTag(team, tag)` | Removes a tag |
| `ContactQuests.hasTag(team, tag)` | Whether the team has the tag |
| `ContactQuests.getTags(team)` | All tags of the team |
| `ContactQuests.forceQuest(team, quest)` | Opens a quest regardless of dependencies and tags |
| `ContactQuests.unforceQuest(team, quest)` | Undoes `forceQuest` |
| `ContactQuests.blockQuest(team, quest)` | Locks a quest until `unblockQuest` |
| `ContactQuests.unblockQuest(team, quest)` | Undoes `blockQuest` |
| `ContactQuests.resetQuestState(team, quest)` | Undoes both forcing and blocking |
| `ContactQuests.openQuest(player, quest)` | Opens a quest on the player's screen |

### Mail to players

With `ender` set to `true` it arrives at once.

```js
const letter = ContactQuests.createPostcard('Guildmaster', 'See you tomorrow!', ['A promise to meet'], '', false)
ContactQuests.sendMail(player, 'Guildmaster', letter, false)
```

| Call | Meaning |
| --- | --- |
| `ContactQuests.sendParcel(player, sender, items, ender)` | Mails a parcel, or several if there are many items |
| `ContactQuests.sendMail(player, sender, item, ender)` | Mails one item, such as a postcard from `createPostcard` |
| `ContactQuests.createRedPacket(sender, blessing, item)` | Makes a red packet |
| `ContactQuests.createPostcard(sender, text, unlockTags, style, ender)` | Makes a postcard. Opening it unlocks `unlockTags`. An empty `style` means the default one |

### NPCs that receive mail

Times are in ticks. 20 ticks are one second.

| Call | Meaning |
| --- | --- |
| `ContactQuests.setNpcConfig(level, name, deliveryTicks, autoFill)` | Registers a recipient, needed for names no quest uses. For `autoFill` see `updateNpcAutoFill` |
| `ContactQuests.removeNpcConfig(level, name)` | Removes a registered recipient |
| `ContactQuests.clearNpcConfigs(level)` | Removes all recipients registered by scripts |
| `ContactQuests.updateNpcDeliveryTime(level, name, deliveryTicks)` | Changes the delivery time |
| `ContactQuests.updateNpcAutoFill(level, name, autoFill)` | Whether players see this name as a suggestion before they have met the NPC |
| `ContactQuests.setTriggerCount(player, name, count)` | Sets how often mail was misaddressed, which decides the next reply |
| `ContactQuests.setTriggerCount(level, playerId, name, count)` | With a UUID, without a player |
| `ContactQuests.getNpcStash(player, name)` | Items the NPC still holds for the player |
| `ContactQuests.setNpcStash(player, name, items)` | Replaces them |
| `ContactQuests.addToNpcStash(player, name, items)` | Adds more |
| `ContactQuests.clearNpcStash(player, name)` | Removes them all |

### Changing only the current world

- Changes belong to this world and survive a restart. **They are never written to the quest files of the pack.**
- `null` leaves a value as it is.
- They cannot be used inside a batch.
- Without `Saved` in the name and without the first parameter `level` you get the temporary version, which lasts until quests are loaded again.

| Call | Meaning |
| --- | --- |
| `ContactQuests.editParcelTaskSaved(level, task, item, count, npc)` | Changes a parcel task |
| `ContactQuests.editRedPacketTaskSaved(level, task, item, count, text, npc)` | Changes a red packet task |
| `ContactQuests.editPostcardTaskSaved(level, task, style, text, npc)` | Changes a postcard task |
| `ContactQuests.editParcelRewardSaved(level, reward, item, count, randomBonus, npc)` | Changes a parcel reward |
| `ContactQuests.editRedPacketRewardSaved(level, reward, item, count, text, randomBonus, npc)` | Changes a red packet reward |
| `ContactQuests.editPostcardRewardSaved(level, reward, style, text, npc)` | Changes a postcard reward |
| `ContactQuests.editQuestTitleSaved(level, quest, title, locale?)` | Changes the title of a quest |
| `ContactQuests.editQuestSubtitleSaved(level, quest, subtitle, locale?)` | Changes the text under the title |
| `ContactQuests.editQuestDescriptionSaved(level, quest, description, locale?)` | Changes the description of a quest |
| `ContactQuests.resetQuestTextSaved(level, quest, locale?)` | Removes the text changes saved in this world |

### Rarely needed

| Call | Meaning |
| --- | --- |
| `ContactQuests.refreshQuests()` | Sends the quest data to all players again |
| `ContactQuests.syncAllOverridesToPlayer(player)` | Sends the changes saved in this world to one player again |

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

| Call | Meaning |
| --- | --- |
| `player` | The player who sent it |
| `recipient` | Name of the recipient |
| `items` | Items no quest used. A postcard or red packet is one item |
| `isPostcard` | Whether it is a postcard |
| `intercept()` | The script keeps the mail, so it is neither returned nor counted as a mistake |
| `isIntercepted()` | Whether a script already kept it |
| `getMailType(item)` | Kind of the mail |
| `getContainerContents(item)` | Items inside a parcel, envelope or red packet |
| `getRedPacketBlessing(item)` | Blessing on a red packet |
| `getPostcardText(item)` | Words on a postcard |
| `getPostcardStyle(item)` | Style of a postcard |

If no quest uses a name, register it first. Otherwise the postbox does not know the recipient:

```js
ServerEvents.loaded(event => {
  ContactQuests.setNpcConfig(event.server.overworld(), 'Notice Board', 20, true)
})
```

### State changes

`event` in `tagUnlocked`, `mutexChanged` and `scriptBlockChanged`:

| Call | Meaning |
| --- | --- |
| `kind` | Kind of the change |
| `questId` | 16-digit ID of the quest, or `null` |
| `tag` | The tag, or `null` |
| `teamId` | ID of the team |
| `playerId` | Who caused it, possibly `null` |
| `player` | The player, possibly `null` |
| `members` | UUIDs of all team members |
| `before` | State before the change |
| `after` | State after the change |
| `cause` | What caused it |
| `sequence` | Growing number that tells which change came first |

### Your own placeholders

After this, postcard and red packet tasks can contain `<town>`:

```js
ContactEvents.registerReplacers(event => {
  event.registerPostcardTask('town', (player, team) => 'Fogport')
})
```

| Call | Meaning |
| --- | --- |
| `registerPostcardTask(key, replace)` | Placeholder for postcard tasks |
| `registerRedPacketTask(key, replace)` | Placeholder for red packet tasks |
| `registerPostcardReward(replace)` | Changes the whole text of postcard rewards |
| `registerRedPacketReward(replace)` | Changes the whole text of red packet rewards |
| `registerNpcReply(replace)` | Changes the whole text of NPC replies |

`context` for NPC replies has:

| Call | Meaning |
| --- | --- |
| `player` | The player, possibly `null` |
| `name` | Name of the NPC |
| `triggerCount` | How often it was triggered |
| `itemStacks` | The mailed items |

## Traps of the script engine

- Use `let` instead of `const` inside `for` loops.
- Lists are Java lists with `size()`, `get(i)` and `forEach`.
- The game time is `level.getTime()`.
- `const` at the top of different files does not clash.

## Common mistakes

- **`Unknown item` or `there is no such setting`**: a name is misspelled. The message suggests similar ones.
- **`editXxxSaved` cannot be used inside a batch**: move it outside.
- **A 16-digit ID is not found**: write it in quotes, such as `'1A2B3C4D5E6F7A8B'`.
