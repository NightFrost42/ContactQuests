/// <reference path="../contactquests/contactquests.d.ts" />
//
// 随机委托：玩家给“委托板”寄一张明信片，就会收到回信和一个只有自己队伍看得到的随机委托。
// Random commissions: mail a postcard to the board and get a letter back, with a random quest only your team can see.
//
// 怎么用：把这个文件复制到 kubejs/server_scripts，改下面的“可以改的地方”，进游戏执行 /reload。
// How to use: copy this file to kubejs/server_scripts, edit the settings below, then run /reload in game.

// ---------- 可以改的地方 / Settings ----------
// 玩家要寄给谁。
// Who players write to.
const BOARD = '委托板'

// 回信多久送到，单位是刻，20 刻为 1 秒。
// How long the mail takes, in ticks. 20 ticks are one second.
const BOARD_DELAY = 100

// 可能抽到的委托：谁发的、要寄的物品、数量、报酬、信里怎么说。
// Possible commissions: who asks, item to mail, amount, reward and the words in the letter.
const COMMISSIONS = [
  { npc: '铁匠', item: 'minecraft:coal', count: 32, reward: 'minecraft:iron_ingot', pay: 8, text: '炉子快灭了，请寄 32 块煤给我。' },
  { npc: '面包师', item: 'minecraft:wheat', count: 48, reward: 'minecraft:cake', pay: 1, text: '面粉不够了，请寄 48 份小麦给我。' },
  { npc: '图书管理员', item: 'minecraft:leather', count: 12, reward: 'minecraft:experience_bottle', pay: 16, text: '旧书需要修补，请寄 12 张皮革给我。' }
]
// ---------------------------------------------

ServerEvents.loaded(event => {
  // 没有任务用到的收件人，要先登记才能收信。
  // A recipient that no quest uses must be registered before it can receive mail.
  ContactQuests.setNpcConfig(event.server.overworld(), BOARD, BOARD_DELAY, true)
})

ContactEvents.quests(b => {
  b.chapter('commissions', { title: { zh_cn: '随机委托', en_us: 'Random commissions' }, icon: 'minecraft:paper' })
})

function boardReply(player, text, tags) {
  ContactQuests.sendMail(player, BOARD, ContactQuests.createPostcard(BOARD, text, tags, '', false), false)
}

ContactEvents.mailReceived(event => {
  if (event.recipient != BOARD) return
  // 这封信由脚本处理，不再当作寄错的邮件。
  // The script handles this letter, so it does not count as misaddressed mail.
  event.intercept()

  const player = event.player
  const server = player.server
  const level = server.overworld()
  const team = ContactQuests.getData(player)
  const save = server.persistentData
  const counter = 'commissions_' + team.teamId
  const number = save.getInt(counter)
  const keyOf = n => 'commissions/' + team.teamId + '/' + n

  const current = ContactQuests.getQuest(level, keyOf(number))
  if (current != null && !team.isCompleted(current)) {
    boardReply(player, '你手上的委托还没有完成。', [])
    return
  }

  const job = COMMISSIONS[Math.floor(Math.random() * COMMISSIONS.length)]
  const tag = 'commission/' + team.teamId
  ContactQuests.batch(server, b => {
    if (current != null) b.remove(keyOf(number))
    b.quest('commissions', keyOf(number + 1), {
      title: { zh_cn: job.npc + '的委托', en_us: 'A commission from ' + job.npc },
      description: job.text,
      // 标签只给这个队伍，所以别的队伍看不到。
      // Only this team gets the tag, so other teams never see the quest.
      requiredTags: [tag],
      hideWithoutTags: true,
      tasks: [{ type: 'parcel', npc: job.npc, item: job.item, count: job.count }],
      rewards: [{ type: 'parcel', npc: job.npc, item: job.reward, count: job.pay, auto: 'enabled' }]
    })
  })
  save.putInt(counter, number + 1)
  boardReply(player, job.npc + '写道：\n' + job.text, [tag])
})
