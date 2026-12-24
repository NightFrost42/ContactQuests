/// <reference path="../contactquests/contactquests.d.ts" />
//
// 阵营声望：给阵营寄礼物增加声望，声望够了就解锁新任务。
// Faction reputation: gifts raise your reputation, and enough of it unlocks new quests.
//
// 怎么用：把这个文件复制到 kubejs/server_scripts，改下面的“可以改的地方”，进游戏执行 /reload。
// How to use: copy this file to kubejs/server_scripts, edit the settings below, then run /reload in game.

// ---------- 可以改的地方 / Settings ----------
// 收礼的人。
// Who receives the gifts.
const FACTION = '守卫队长'
const FACTION_DELAY = 100

// 每件礼物加多少声望。没写的物品会原样退回。
// Reputation for each gift. Items that are not listed are mailed back.
const FACTION_GIFTS = {
  'minecraft:iron_ingot': 1,
  'minecraft:gold_ingot': 2,
  'minecraft:diamond': 10
}

// 声望达到多少时给哪个标签。
// Which tag is unlocked at which reputation.
const FACTION_RANKS = [
  { points: 20, tag: '守卫队的朋友' },
  { points: 60, tag: '守卫队的英雄' }
]
// ---------------------------------------------

// 声望按队伍存在当前存档里。
// Reputation is stored per team in this world.
const factionKey = player => 'faction_' + ContactQuests.getData(player).teamId

function factionReply(player, text, tags) {
  ContactQuests.sendMail(player, FACTION, ContactQuests.createPostcard(FACTION, text, tags, '', false), false)
}

ServerEvents.loaded(event => {
  ContactQuests.setNpcConfig(event.server.overworld(), FACTION, FACTION_DELAY, true)
})

ContactEvents.quests(b => {
  b.chapter('faction', { title: { zh_cn: '守卫队', en_us: 'The Guard' }, icon: 'minecraft:shield' })
  b.quest('faction', 'faction/intro', {
    title: { zh_cn: '赢得信任', en_us: 'Earn their trust' },
    description: '给' + FACTION + '寄铁锭、金锭或钻石，让守卫队记住你。',
    x: 0,
    y: 0,
    tasks: [{ type: 'checkmark' }]
  })
  b.quest('faction', 'faction/friend', {
    title: { zh_cn: '巡逻补给', en_us: 'Patrol supplies' },
    x: 2,
    y: 0,
    dependencies: ['faction/intro'],
    requiredTags: [FACTION_RANKS[0].tag],
    tasks: [{ type: 'parcel', npc: FACTION, item: 'minecraft:torch', count: 64 }],
    rewards: [{ type: 'parcel', npc: FACTION, item: 'minecraft:shield' }]
  })
  b.quest('faction', 'faction/hero', {
    title: { zh_cn: '队长的谢礼', en_us: 'A gift from the captain' },
    x: 4,
    y: 0,
    dependencies: ['faction/friend'],
    requiredTags: [FACTION_RANKS[1].tag],
    tasks: [{ type: 'postcard', npc: FACTION, text: '愿为守卫队效力' }],
    rewards: [{ type: 'parcel', npc: FACTION, item: 'minecraft:diamond_chestplate' }]
  })
})

ContactEvents.mailReceived(event => {
  if (event.recipient != FACTION || event.isPostcard) return
  // 只有任务没有用掉的物品才会到这里，所以寄给任务的火把不会被当成礼物。
  // Only items that no quest needed arrive here, so torches for a quest are never counted as gifts.
  const player = event.player
  const refused = []
  let gained = 0
  event.items.forEach(stack => {
    const points = FACTION_GIFTS[stack.id]
    if (points) gained += points * stack.count
    else refused.push(stack.copy())
  })
  if (gained == 0) return
  event.intercept()

  const save = player.server.persistentData
  const before = save.getInt(factionKey(player))
  const now = before + gained
  save.putInt(factionKey(player), now)

  // 标签写在回信里，玩家拿在手里右键打开信时才会解锁。
  // The tag travels with the letter, so it unlocks when the player opens the letter.
  const reached = FACTION_RANKS.filter(rank => before < rank.points && now >= rank.points).map(rank => rank.tag)
  const text = reached.length > 0 ? '你的心意我们收到了。从今天起，你是' + reached[reached.length - 1] + '。'
    : '谢谢你的礼物。声望：' + now
  factionReply(player, text, reached)
  if (refused.length > 0) ContactQuests.sendParcel(player, FACTION, refused, false)
})
