/// <reference path="../contactquests/contactquests.d.ts" />
//
// 冒险者协会：填一张表，自动生成一整章委托。
// Adventurers' guild: fill in one table and get a whole chapter of jobs.
//
// 怎么用：把这个文件复制到 kubejs/server_scripts，按需要改下面的“可以改的地方”，进游戏执行 /reload。
// How to use: copy this file to kubejs/server_scripts, edit the settings below, then run /reload in game.

// ---------- 可以改的地方 / Settings ----------
// 收件人。玩家寄信时要写这个名字。
// The recipient. Players write this name on their mail.
const GUILD_MASTER = '会长'

// 每一行是一个委托：键名、标题、要寄的物品、数量、报酬（绿宝石）。
// 键名决定玩家的进度，写好后不要再改；其他内容可以随时改。
// Each line is one job: key, title, item to mail, amount, pay in emeralds.
// Progress belongs to the key, so never change a key. Everything else can be changed at any time.
const GUILD_JOBS = [
  { key: 'iron', title: { zh_cn: '铁料告急', en_us: 'Out of iron' }, item: 'minecraft:iron_ingot', count: 16, pay: 3 },
  { key: 'bread', title: { zh_cn: '远征口粮', en_us: 'Expedition rations' }, item: 'minecraft:bread', count: 32, pay: 4 },
  { key: 'arrows', title: { zh_cn: '补充箭矢', en_us: 'More arrows' }, item: 'minecraft:arrow', count: 64, pay: 6 },
  { key: 'pearls', title: { zh_cn: '末影珍珠', en_us: 'Ender pearls' }, item: 'minecraft:ender_pearl', count: 8, pay: 10 }
]
// ---------------------------------------------

ContactEvents.quests(b => {
  b.chapter('guild', {
    title: { zh_cn: '冒险者协会', en_us: 'Adventurers\' Guild' },
    icon: 'minecraft:iron_sword'
  })

  GUILD_JOBS.forEach((job, i) => {
    b.quest('guild', 'guild/' + job.key, {
      title: job.title,
      x: i * 1.5,
      y: 0,
      // 做完上一个才能做下一个。
      // Each job needs the one before it.
      dependencies: i > 0 ? ['guild/' + GUILD_JOBS[i - 1].key] : [],
      tasks: [{ type: 'parcel', npc: GUILD_MASTER, item: job.item, count: job.count }],
      rewards: [{ type: 'red_packet', npc: GUILD_MASTER, item: 'minecraft:emerald', count: job.pay, text: '辛苦了！' }]
    })
  })

  // 全部做完后，会长来信。信里带着标签“协会正式成员”，别的任务可以要求先有这个标签。
  // After the last job the guild master writes back. The letter carries a tag that other quests can require.
  b.quest('guild', 'guild/member', {
    title: { zh_cn: '正式成员', en_us: 'Full member' },
    shape: 'gear',
    size: 1.5,
    x: GUILD_JOBS.length * 1.5 + 0.5,
    y: 0,
    dependencies: ['guild/' + GUILD_JOBS[GUILD_JOBS.length - 1].key],
    tasks: [{ type: 'checkmark' }],
    rewards: [{
      type: 'postcard',
      npc: GUILD_MASTER,
      text: '从今天起，你就是协会的正式成员了。\n遇到困难，随时写信给我。',
      unlockTags: ['协会正式成员']
    }]
  })
})
