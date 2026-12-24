/// <reference path="../contactquests/contactquests.d.ts" />
//
// 动态商人：可以反复交易，收购价每隔一段时间自动变化。
// Dynamic trader: trade as often as you like while the prices change over time.
//
// 怎么用：把这个文件复制到 kubejs/server_scripts，改下面的“可以改的地方”，进游戏执行 /reload。
// How to use: copy this file to kubejs/server_scripts, edit the settings below, then run /reload in game.

// ---------- 可以改的地方 / Settings ----------
const TRADER = '行商'

// 多少分钟换一次价格。
// Minutes between price changes.
const TRADER_MINUTES = 20

// 收购的物品：键名、名字、物品、一次收多少、最低和最高价（绿宝石）。
// What the trader buys: key, name, item, amount per trade, lowest and highest price in emeralds.
const TRADER_GOODS = [
  { key: 'iron', name: { zh_cn: '收购铁锭', en_us: 'Buying iron' }, item: 'minecraft:iron_ingot', count: 16, low: 2, high: 6 },
  { key: 'redstone', name: { zh_cn: '收购红石', en_us: 'Buying redstone' }, item: 'minecraft:redstone', count: 64, low: 3, high: 9 },
  { key: 'slime', name: { zh_cn: '收购黏液球', en_us: 'Buying slimeballs' }, item: 'minecraft:slime_ball', count: 8, low: 4, high: 12 }
]
// ---------------------------------------------

ContactEvents.quests(b => {
  b.chapter('trader', { title: { zh_cn: '行商', en_us: 'The trader' }, icon: 'minecraft:emerald' })
  TRADER_GOODS.forEach((goods, i) => {
    b.quest('trader', 'trader/' + goods.key, {
      title: goods.name,
      x: i * 1.5,
      y: 0,
      // 领完奖就能再做一次。
      // Can be done again as soon as the reward is claimed.
      canRepeat: true,
      tasks: [{ type: 'parcel', npc: TRADER, item: goods.item, count: goods.count }],
      // 给奖励写上键名，后面改价时好找到它。
      // The reward gets its own key so the price can be changed later.
      rewards: [{ type: 'parcel', key: 'trader/' + goods.key + '/price', npc: TRADER, item: 'minecraft:emerald', count: goods.low }]
    })
  })
})

let traderRound = -1

ServerEvents.tick(event => {
  const server = event.server
  if (server.tickCount % 100 != 0) return
  const level = server.overworld()
  const round = Math.floor(level.getTime() / (TRADER_MINUTES * 60 * 20))
  if (round == traderRound) return
  traderRound = round

  TRADER_GOODS.forEach((goods, i) => {
    // 每种货物按自己的节奏涨跌，看起来随机，重启后也不会乱跳。
    // Every good rises and falls at its own pace. It looks random but does not jump after a restart.
    const swing = (Math.sin(round * 1.7 + i * 2.3) + 1) / 2
    const price = Math.round(goods.low + (goods.high - goods.low) * swing)
    // 名字带 Saved 的接口只改当前存档，不会动整合包的任务文件。
    // Functions ending in Saved only change this world, never the quest files of the pack.
    ContactQuests.editParcelRewardSaved(level, 'trader/' + goods.key + '/price', null, price, null, null)
  })
})
