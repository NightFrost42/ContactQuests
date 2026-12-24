/// <reference path="../contactquests/contactquests.d.ts" />
//
// AI NPC 委托：玩家和 AI 角色通信，由它按剧情发布委托。
// AI NPC commissions: players write to an AI character, and it hands out quests that fit the story.
//
// 怎么用 / How to use:
// 1. 把这个文件复制到 kubejs/server_scripts，进游戏执行 /reload。它会建好 AI 发布委托用的章节。
//    Copy this file to kubejs/server_scripts and run /reload. It creates the chapter the AI publishes quests into.
// 2. 打开 config/contactquests/npc_llm.json，把 enabled 改成 true，填好 providers，再把下面这段加到 npcs 里：
//    Open config/contactquests/npc_llm.json, set enabled to true, fill in providers, and add this to npcs:
//
//    "老猎人": {
//      "enabled": true,
//      "provider": "你的服务名 / your provider name",
//      "persona": "你是住在森林边的老猎人，说话简短。玩家来信时先聊两句，合适时发布一个打猎或采集的委托。",
//      "scope": "team",
//      "tools": ["publish_quest", "get_quest"],
//      "chapterId": "ai_hunter"
//    }
//
//    对应的 provider 也要在 tools 里写上 publish_quest 和 get_quest。
//    The provider needs publish_quest and get_quest in its own tools as well.
// 3. 执行 /reload，然后给老猎人寄一张明信片。
//    Run /reload, then mail a postcard to the hunter.

// ---------- 可以改的地方 / Settings ----------
// 要和配置文件里的名字、chapterId 一致。
// Must match the name and chapterId in the config file.
const HUNTER = '老猎人'
const HUNTER_CHAPTER = 'ai_hunter'
// ---------------------------------------------

ContactEvents.quests(b => {
  b.chapter(HUNTER_CHAPTER, { title: { zh_cn: '林边小屋', en_us: 'The hut by the forest' }, icon: 'minecraft:bow' })

  // 只写了章节和这一个任务，AI 发布的任务不会受影响。
  // This script only defines the chapter and this quest. Quests published by the AI are left alone.
  b.quest(HUNTER_CHAPTER, HUNTER_CHAPTER + '/start', {
    title: { zh_cn: '林边的老猎人', en_us: 'The old hunter' },
    description: ['森林边住着一位老猎人。', '先送他一点吃的，再写信和他聊聊，他也许有事请你帮忙。'],
    x: 0,
    y: 0,
    tasks: [{ type: 'parcel', npc: HUNTER, item: 'minecraft:cooked_beef', count: 4 }],
    rewards: [{ type: 'postcard', npc: HUNTER, text: '谢谢你的肉。\n有空给我写信吧，林子里最近不太平。', unlockTags: ['老猎人的来信'] }]
  })
})
