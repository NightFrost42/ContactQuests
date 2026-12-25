/// <reference path="../contactquests/contactquests.d.ts" />
//
// 每日订单：游戏里每过一天，自动换一批订单。
// Daily orders: a new set of orders every in-game day.
//
// 怎么用：把这个文件复制到 kubejs/server_scripts，改下面的“可以改的地方”，进游戏执行 /reload。
// How to use: copy this file to kubejs/server_scripts, edit the settings below, then run /reload in game.
//
// 不写脚本也能做每日订单：看 config/contactquests/orders/daily_orders.json。那种做法里，截止前寄出、
// 还在路上的邮件也算数；这个示例换天时会直接删掉旧订单，所以路上的邮件就白寄了。
// Daily orders also work without a script, see config/contactquests/orders/daily_orders.json. There, mail that was
// sent in time still counts. This example removes old orders at once, together with mail that is on its way.

// ---------- 可以改的地方 / Settings ----------
// 收件人。
// The recipient.
const DAILY_SHOP = '杂货店老板'

// 每天出现几个订单，不要超过下面的行数。
// Orders per day. Do not ask for more than the lines below.
const DAILY_AMOUNT = 3

// 订单按顺序轮换：要寄的物品、数量、报酬（绿宝石）。
// Orders take turns: item to mail, amount, pay in emeralds.
const DAILY_ORDERS = [
  { item: 'minecraft:wheat', count: 32, pay: 2 },
  { item: 'minecraft:cod', count: 16, pay: 3 },
  { item: 'minecraft:oak_log', count: 64, pay: 3 },
  { item: 'minecraft:white_wool', count: 16, pay: 2 },
  { item: 'minecraft:honey_bottle', count: 4, pay: 5 },
  { item: 'minecraft:coal', count: 48, pay: 4 },
  { item: 'minecraft:pumpkin_pie', count: 8, pay: 4 }
]
// ---------------------------------------------

let dailyShown = -1

ServerEvents.tick(event => {
  const server = event.server
  if (server.tickCount % 100 != 0) return
  const day = Math.floor(server.overworld().getDayTime() / 24000)
  if (day == dailyShown) return
  dailyShown = day

  ContactQuests.batch(server, b => {
    b.chapter('daily', { title: { zh_cn: '每日订单', en_us: 'Daily orders' }, icon: 'minecraft:clock' })

    // 键名里带着日期，所以每天都是新任务，进度从零开始。
    // The key contains the day, so every day starts with fresh quests and no progress.
    const today = []
    for (let i = 0; i < DAILY_AMOUNT; i++) {
      // 游戏的脚本引擎不允许在 for 循环里用 const，要写 let。
      // The script engine of the game does not allow const inside a for loop, so use let.
      let order = DAILY_ORDERS[(day * DAILY_AMOUNT + i) % DAILY_ORDERS.length]
      today.push(b.quest('daily', 'daily/' + day + '/' + (i + 1), {
        title: { zh_cn: '第 ' + (day + 1) + ' 天的订单 ' + (i + 1), en_us: 'Day ' + (day + 1) + ', order ' + (i + 1) },
        x: i * 1.5,
        y: 0,
        tasks: [{ type: 'parcel', npc: DAILY_SHOP, item: order.item, count: order.count }],
        // 换天时旧订单会删掉，所以报酬完成后自动寄出，不用玩家点领取。
        // Old orders are removed the next day, so the pay is mailed automatically instead of waiting to be claimed.
        rewards: [{ type: 'parcel', npc: DAILY_SHOP, item: 'minecraft:emerald', count: order.pay, auto: 'enabled' }]
      }))
    }

    // 删掉不是今天的订单。
    // Remove every order that is not from today.
    const level = server.overworld()
    const keep = today.map(key => ContactQuests.getQuest(level, key).codeString)
    ContactQuests.listQuests(level, 'daily').forEach(quest => {
      if (keep.indexOf(quest.codeString) < 0) b.remove(quest.codeString)
    })
  })
})
