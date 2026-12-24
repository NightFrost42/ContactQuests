/// <reference path="../contactquests/contactquests.d.ts" />
//
// 剧情分支：玩家在两条路里选一条，另一条随之关闭，之后收到不同的来信。
// Branching story: the player picks one of two paths, the other one closes, and different letters follow.
//
// 怎么用：把这个文件复制到 kubejs/server_scripts，改下面的“可以改的地方”，进游戏执行 /reload。
// How to use: copy this file to kubejs/server_scripts, edit the settings below, then run /reload in game.

// ---------- 可以改的地方 / Settings ----------
const STORY_ELDER = '村长'
const STORY_BANDIT = '陌生人'
// 两个标签的名字。玩家会在提示里看到它们，所以写成线索的样子。
// Names of the two tags. Players see them in messages, so make them read like clues.
const STORY_GOOD = '村民的信任'
const STORY_BAD = '陌生人的暗号'
// ---------------------------------------------

ContactEvents.quests(b => {
  b.chapter('story', { title: { zh_cn: '边境的来信', en_us: 'Letters from the border' }, icon: 'minecraft:writable_book' })

  b.quest('story', 'story/start', {
    title: { zh_cn: '两封信', en_us: 'Two letters' },
    description: ['村长请你送粮食过冬。', '同一天，一个陌生人出更高的价钱，想买走这些粮食。'],
    x: 0,
    y: 0,
    tasks: [{ type: 'checkmark' }]
  })

  // mutex 写上对方：完成其中一个，另一个就锁住。
  // Each path lists the other one in mutex, so finishing one locks the other.
  b.quest('story', 'story/help', {
    title: { zh_cn: '把粮食寄给村长', en_us: 'Mail the food to the elder' },
    x: 2,
    y: -1,
    dependencies: ['story/start'],
    mutex: ['story/sell'],
    tasks: [{ type: 'parcel', npc: STORY_ELDER, item: 'minecraft:bread', count: 16 }],
    rewards: [{ type: 'postcard', npc: STORY_ELDER, text: '孩子们有吃的了。这份恩情，我们记着。', unlockTags: [STORY_GOOD] }]
  })
  b.quest('story', 'story/sell', {
    title: { zh_cn: '把粮食卖给陌生人', en_us: 'Sell the food to the stranger' },
    x: 2,
    y: 1,
    dependencies: ['story/start'],
    mutex: ['story/help'],
    tasks: [{ type: 'parcel', npc: STORY_BANDIT, item: 'minecraft:bread', count: 16 }],
    rewards: [
      { type: 'parcel', npc: STORY_BANDIT, item: 'minecraft:gold_ingot', count: 12 },
      { type: 'postcard', npc: STORY_BANDIT, text: '合作愉快。下次见面，报上暗号。', unlockTags: [STORY_BAD] }
    ]
  })

  // 有对应的标签才会出现，所以玩家只看得到自己选的那条路。
  // These only appear with the matching tag, so players only see the path they chose.
  b.quest('story', 'story/help_end', {
    title: { zh_cn: '春天的种子', en_us: 'Seeds for spring' },
    x: 4,
    y: -1,
    dependencies: ['story/help'],
    requiredTags: [STORY_GOOD],
    hideWithoutTags: true,
    tasks: [{ type: 'parcel', npc: STORY_ELDER, item: 'minecraft:wheat_seeds', count: 32 }],
    rewards: [{ type: 'red_packet', npc: STORY_ELDER, item: 'minecraft:emerald', count: 8, text: '春天来看看我们吧。' }]
  })
  b.quest('story', 'story/sell_end', {
    title: { zh_cn: '更大的买卖', en_us: 'A bigger deal' },
    x: 4,
    y: 1,
    dependencies: ['story/sell'],
    requiredTags: [STORY_BAD],
    hideWithoutTags: true,
    tasks: [{ type: 'parcel', npc: STORY_BANDIT, item: 'minecraft:gunpowder', count: 16 }],
    rewards: [{ type: 'parcel', npc: STORY_BANDIT, item: 'minecraft:diamond', count: 2 }]
  })
})

// 拿到标签时再补一封信。每个队伍的每个标签只会触发一次。
// Send one more letter when a tag is unlocked. This happens once per tag and team.
ContactEvents.tagUnlocked(event => {
  if (event.tag != STORY_BAD || event.player == null) return
  const letter = ContactQuests.createPostcard(STORY_ELDER, '听说粮食被别人买走了。\n这个冬天会很难熬。', [], '', false)
  ContactQuests.sendMail(event.player, STORY_ELDER, letter, false)
})
