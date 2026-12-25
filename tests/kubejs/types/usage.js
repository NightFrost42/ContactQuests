/// <reference path="../../../src/main/resources/contactquests/kubejs/contactquests/contactquests.d.ts" />
//
// 类型声明的检查。@ts-expect-error 的下一行必须报错，否则检查不通过。

ContactEvents.quests(b => {
  b.chapter('a', 'Title')
  b.chapter('a', { title: { zh_cn: '标题', en_us: 'Title' }, subtitle: ['1', '2'], defaultQuestShape: 'gear' })
  b.quest('a', 'a/1', 'Title')
  b.quest('a', 'a/1', {
    title: { zh_cn: '标题', de_de: 'Titel' },
    description: { zh_cn: ['一', '二'], en_us: 'One' },
    icon: Item.of('minecraft:apple'),
    mutexMode: 'NUMBER',
    canRepeat: 'DEFAULT',
    repeatCooldown: 60,
    tasks: [
      { type: 'parcel', npc: 'A', item: 'minecraft:apple', count: 4, matchNbt: true, weakNbtMatch: true },
      { type: 'red_packet', item: { id: 'minecraft:apple' }, text: 'Hi' },
      { type: 'postcard', key: 'a/1/letter', text: 'Hi', style: 'contact:default' },
      { type: 'kill', entity: 'minecraft:zombie', value: 3 },
      { type: 'location', position: [0, 64, 0], size: [16, 16, 16] },
      { type: 'othermod:thing', whatever: 1 }
    ],
    rewards: [
      { type: 'parcel', npc: 'A', item: Item.of('minecraft:apple', 3), randomBonus: 2, unlockTags: ['x'], teamReward: true },
      { type: 'parcel_choice', tableData: { rewards: [{ item: 'minecraft:apple', weight: 1 }, { type: 'parcel', npc: 'A', item: 'minecraft:stick' }] }, optionLabels: ['x'] },
      { type: 'command', command: 'say {p}', auto: 'enabled' },
      { type: 'othermod:thing', whatever: 1 }
    ]
  })

  // @ts-expect-error 章节没有 tasks。
  b.chapter('a', { tasks: [] })
  // @ts-expect-error 拼错的设置。
  b.quest('a', 'a/1', { tittle: 'x' })
  // @ts-expect-error 不存在的形状写法。
  b.quest('a', 'a/1', { shape: 5 })
  // @ts-expect-error 这个版本的 FTB Quests 没有外观预设。
  b.quest('a', 'a/1', { preset: 'x' })
  // @ts-expect-error 只能是 ANY、ALL 或 NUMBER。
  b.quest('a', 'a/1', { mutexMode: 'SOME' })
  // @ts-expect-error 拼错的字段。
  b.quest('a', 'a/1', { tasks: [{ type: 'parcel', item: 'minecraft:apple', cuont: 4 }] })
  // @ts-expect-error 没有这种类型。
  b.quest('a', 'a/1', { tasks: [{ type: 'parcle', item: 'minecraft:apple' }] })
  // @ts-expect-error 明信片没有 item。
  b.quest('a', 'a/1', { tasks: [{ type: 'postcard', item: 'minecraft:apple' }] })
  // @ts-expect-error 数量是数字。
  b.quest('a', 'a/1', { rewards: [{ type: 'parcel', count: '4' }] })
  // @ts-expect-error 奖励没有 matchComponents。
  b.quest('a', 'a/1', { rewards: [{ type: 'parcel', matchComponents: 'none' }] })
  // @ts-expect-error 奖励表里的包裹没有 amount。
  b.quest('a', 'a/1', { rewards: [{ type: 'parcel_random', tableData: { rewards: [{ type: 'parcel', amount: 2 }] } }] })
  // @ts-expect-error 缺少 type。
  b.quest('a', 'a/1', { tasks: [{ item: 'minecraft:apple' }] })

  b.template('send_item', { chapter: 'a', key: 'a/2', npc: 'A', item: 'minecraft:apple', dependencies: ['a/1'] }).forEach(key => b.remove(key))
  b.template('my_own', { chapter: 'a', key: 'a/3', anything: 1 })
})

ServerEvents.loaded(event => {
  const level = event.server.overworld()
  const result = ContactQuests.check(event.server, b => b.chapter('a'))
  if (!result.ok) result.errors.forEach(error => console.log(error.length))
  // @ts-expect-error 没有这个字段。
  console.log(result.failed)

  ContactQuests.createChapter(level, 'a', 'Title')
  ContactQuests.createQuest(level, 'a', 'a/1', { title: 'Title', x: 1 })
  ContactQuests.createQuest(level, 'a', 'a/1', 'Title', { x: 1 })
  ContactQuests.publishQuest(level, 'a', 'a/1', { title: 'x' }, [{ type: 'checkmark' }], [])
  ContactQuests.addTask(level, 'a/1', 'a/1/t', 'parcel', { item: 'minecraft:apple' })
  ContactQuests.addTask(level, 'a/1', 'a/1/t', 'contactquests:parcel_task', { TargetAddressee: 'A' })
  ContactQuests.updateTask(level, 'a/1/t', { count: 5 })
  // @ts-expect-error 没有这个接口。
  ContactQuests.createQuests(level, 'a')
  // @ts-expect-error 拼错的字段。
  ContactQuests.addReward(level, 'a/1', 'a/1/r', 'red_packet', { blessings: 'x' })
})

ContactEvents.mailReceived(event => {
  if (event.isPostcard) return
  event.items.forEach(stack => stack.shrink(1))
  event.intercept()
  // @ts-expect-error 没有这个字段。
  event.sender
})

ContactEvents.registerReplacers(event => {
  event.registerPostcardTask('name', (player, team) => team.name)
  event.registerNpcReply((text, context) => text.replace('{count}', String(context.triggerCount)))
})

// @ts-expect-error 没有这个事件。
ContactEvents.mailRecieved(event => {})
