// 批量接口在真实 Rhino 环境里的写法：拼接的字符串、展开、箭头函数、空值和 Item.of。
(function () {
  const Steps = Java.loadClass('com.creeperyang.contactquests.test.ContactQuestsBatchScript')
  const Boundaries = Java.loadClass('com.creeperyang.contactquests.test.ContactQuestsRhinoBoundaryAssertions')
  const Quests = Java.loadClass('dev.ftb.mods.ftbquests.quest.ServerQuestFile')
  function check(value, message) { if (!value) throw new Error(message) }

  ContactEvents.quests(event => {
    const phase = String(Steps.phase)
    if (phase === '') return
    event.chapter('cqtest:script/event', `Event ${phase === 'define' ? 'chapter' : phase}`)
    for (let i = 1; i <= 3; i++) {
      event.quest('cqtest:script/event', `cqtest:script/event_${i}`, {
        title: 'Event ' + i,
        dependencies: i > 1 ? [`cqtest:script/event_${i - 1}`] : [],
        tasks: [{ type: 'parcel', npc: `CQEvent${i}`, item: 'minecraft:apple', count: phase === 'define' ? i * 4 : 9 }]
      })
    }
    if (phase === 'invalid') event.quest('cqtest:script/event', 'cqtest:script/event_4', { tasks: [{ type: 'parcel', item: 'minecraft:nothing' }] })
    if (phase === 'throw') throw new Error('expected test failure')
  })

  Steps.step('mail event', () => {
    const event = Steps.event, expected = event.items.size() === 1
    check((event.isPostcard ? true : false) === expected && !event.isPostcard === !expected && event.isPostcard() === expected && event.isPostcard == expected
      && event.postcard === expected && String(event.isPostcard) === String(expected), 'isPostcard is wrong: ' + event.isPostcard)
  })

  Steps.step('batch', () => {
    const server = Quests.INSTANCE.server, level = server.overworld()
    const npc = 'CQ' + 'Script', shared = { npc: npc, note: undefined }
    delete shared.note
    const define = count => b => {
      b.chapter('cqtest:script/main', { title: `Main ${count}`, subtitle: ['A' + count, `B`] })
      b.quest('cqtest:script/main', 'cqtest:script/quest', {
        title: { en_us: 'English ' + count, zh_cn: '中文' + count },
        description: ['Line ' + 1, `Line ${1 + 1}`],
        subtitle: undefined,
        tags: null,
        tasks: [
          Object.assign({ type: 'parcel', item: Item.of('minecraft:emerald', 4) }, shared),
          { type: 'postcard', npc: npc, text: `Dear ${npc}`, style: 'contact:default' }
        ],
        rewards: [1, 2].map(i => ({ type: 'red_packet', npc: npc, item: '2x minecraft:diamond', text: 'No. ' + i }))
      })
    }
    const result = ContactQuests.batch(server, define(1))
    check(result.ok && Number(result.created) === 2 && Number(result.updated) === 0 && Number(result.errors.size()) === 0, 'Unexpected result ' + result)
    const quest = ContactQuests.getQuest(level, 'cqtest:script/quest')
    const tasks = ContactQuests.listTasks(level, 'cqtest:script/quest'), rewards = ContactQuests.listRewards(level, 'cqtest:script/quest')
    check(String(quest.rawTitle) === 'English 1' && quest.rawDescription.contains('Line 2'), 'Concatenated texts were lost')
    check(Number(tasks.get(0).count) === 4 && String(tasks.get(0).targetAddressee) === 'CQScript' && String(tasks.get(1).postcardText) === 'Dear CQScript', 'Task values were lost')
    check(Number(rewards.size()) === 2 && Number(rewards.get(1).count) === 2 && String(rewards.get(1).blessing) === 'No. 2', 'Mapped reward list was lost')
    check(Number(ContactQuests.batch(server, define(1)).updated) === 0, 'Repeating the script changed the quests')

    let before = Boundaries.snapshot(level), message = ''
    try {
      ContactQuests.batch(server, b => {
        define(2)(b)
        b.quest('cqtest:script/main', 'cqtest:script/quest_2', { tasks: [{ type: 'parcel', cuont: 3, item: 'minecraft:dimond' }] })
      })
    } catch (error) { message = String(error) }
    check(message.includes("did you mean 'count'") && message.includes("did you mean 'minecraft:diamond'"), 'Problems were not listed: ' + message)
    check(before.equals(Boundaries.snapshot(level)), 'A failed batch changed the quests')

    message = ''
    try { ContactQuests.batch(server, b => { define(2)(b); ContactQuests.editQuestTitle('cqtest:script/quest', 'No', 'en_us') }) } catch (error) { message = String(error) }
    check(message.includes('inside a batch') && before.equals(Boundaries.snapshot(level)), 'An edit that cannot be undone was accepted: ' + message)

    const checked = ContactQuests.check(server, define(3))
    check(checked.ok && Number(checked.updated) === 2 && before.equals(Boundaries.snapshot(level)), 'Checking changed the quests: ' + checked)
    check(ContactQuests.updateTask(level, 'cqtest:script/quest/task/0', { npc: 'CQ' + 'Later', count: 6, item: null })
      && Number(tasks.get(0).count) === 6 && String(tasks.get(0).targetAddressee) === 'CQLater', 'updateTask does not accept keys or shorthand')
    check(ContactQuests.updateQuest(level, 'cqtest:script/quest', { title: 'Again ' + 1 }) && String(quest.rawTitle) === 'Again 1', 'updateQuest lost a concatenated title')

    const made = []
    ContactQuests.batch(server, b => {
      b.template('send_item', { chapter: 'cqtest:script/main', key: 'cqtest:script/' + 'template', npc: npc, item: Item.of('minecraft:coal'), count: 3 + 2 }).forEach(key => made.push(String(key)))
    })
    check(made.join() === 'cqtest:script/template' && Number(ContactQuests.listTasks(level, made[0]).get(0).count) === 5
      && String(ContactQuests.listTasks(level, made[0]).get(0).targetAddressee) === 'CQScript' && !String(ContactQuests.getQuest(level, made[0]).rawTitle), 'The template was not filled in: ' + made)
  })
})()
