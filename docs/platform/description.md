<!-- Modrinth 与 CurseForge 通用（都支持 Markdown）。粘贴时删掉本行；图片请先传到各自平台的图库，再换成图库地址。 -->

# ContactQuests

**English** · [中文](#中文)

Quest items are **mailed out**, and rewards are **mailed back**. ContactQuests connects the postboxes, postcards and red packets of **Contact** to the quest book of **FTB Quests**.

*Instead of clicking "Submit", players pack a parcel, walk to a postbox and send it to the guild master. A while later, a letter with the reward arrives in their mailbox.*

## What you get

- **Tasks** that are finished by mail: send a parcel, a red packet or a handwritten postcard to an NPC.
- **Rewards** that arrive by mail: parcels, red packets, postcards, random rewards, whole reward tables, or a card on which players choose what they want.
- **Stories told in letters**: quests that only appear after a letter is read, choices that close other paths, and NPCs that answer when they get the wrong thing. NPCs can optionally be played by an AI service you set up yourself.
- **Comfort without breaking the mood**: the recipient is already filled in at the postbox, a notice tells who has written, and a mail record shows where every letter is. Sending and collecting still happen in the world.
- **A contact book** that shows what each NPC is waiting for and how much is on its way.
- **Automation** for players who build: a Mail Dispatcher next to a postbox packs and sends goods, and hoppers take what arrives through a Mail Collector next to your mailbox. Hoppers are enough, and packages from **Create** 6 work too.

## For pack authors

- Everything can be done in the FTB Quests editor. No scripts are needed.
- Orders that change every day or every week, from a single JSON file.
- Ready-made templates, and import and export of whole chapters as JSON.
- With KubeJS: define hundreds of quests in one go. Either all of them are applied or none, with every mistake listed. Seven documented examples and full editor completion are included.
- `/contactquests admin validate` finds broken quests, and `/contactquests admin status` explains why a letter is still waiting.

## Requirements

Contact, FTB Quests, FTB Library, FTB Teams and Kotlin for Forge, on both client and server. KubeJS is optional.
Available for **Minecraft 1.21.1 (NeoForge)** and **1.20.1 (Forge)**.

## Documentation

[Wiki](https://github.com/NightFrost42/ContactQuests/wiki) · [Your First Mail Quest](https://github.com/NightFrost42/ContactQuests/wiki/First-Mail-Quest) · [Player Guide](https://github.com/NightFrost42/ContactQuests/wiki/Player-Guide) · [Report a problem](https://github.com/NightFrost42/ContactQuests/issues)

---

## 中文

任务物品**寄出去**，奖励**寄回来**。ContactQuests 把 **Contact** 的邮筒、明信片和红包接到 **FTB Quests** 的任务书里。

*玩家不再点“提交”，而是把物品打包，走到邮筒前，寄给冒险者协会的会长。过一阵子，邮箱里会躺着一封带奖励的回信。*

### 有什么

- **用寄信完成的任务**：给 NPC 寄包裹、寄红包，或者亲手写一张明信片。
- **寄到邮箱的奖励**：包裹、红包、明信片、随机奖励、整张奖励表，还有让玩家自己填卡挑选的奖励。
- **用书信讲故事**：读了信才出现的任务，选了一边就关上另一边的剧情，寄错东西会回信的 NPC。也可以接入你自己的 AI 服务来扮演 NPC。
- **方便，但不出戏**：走到邮筒前，收件人已经填好；来信时会告诉你是谁寄的；邮件记录里能看到每封信走到了哪里。寄信和取信仍然发生在世界里。
- **通讯录**：每个 NPC 在等什么、有几件邮件在路上，一眼看清。
- **自动收寄**：寄件台贴着邮筒，替你打包寄出；取件台贴着邮箱，漏斗从它这里取走收到的货物。用漏斗就能搭，也能直接收**机械动力** 6 的包裹。

### 给整合包作者

- 全部可以在 FTB Quests 的编辑器里完成，不写脚本也行。
- 每天、每周自动更换的订单，一个 JSON 文件就够。
- 自带现成模板，整章任务可以导出、导入为 JSON。
- 装了 KubeJS，可以一次定义几百个任务：要么全部生效，要么一个都不改，并一次列出所有错误。附七个带注释的示例和完整的代码补全。
- `/contactquests admin validate` 找出写错的任务，`/contactquests admin status` 说明信为什么还没送到。

### 需要安装

客户端和服务器都要装：Contact、FTB Quests、FTB Library、FTB Teams、Kotlin for Forge。KubeJS 可选。
支持 **Minecraft 1.21.1（NeoForge）** 和 **1.20.1（Forge）**。

### 文档

[Wiki](https://github.com/NightFrost42/ContactQuests/wiki) · [第一个邮寄任务](https://github.com/NightFrost42/ContactQuests/wiki/%E7%AC%AC%E4%B8%80%E4%B8%AA%E9%82%AE%E5%AF%84%E4%BB%BB%E5%8A%A1) · [玩家指南](https://github.com/NightFrost42/ContactQuests/wiki/%E7%8E%A9%E5%AE%B6%E6%8C%87%E5%8D%97) · [反馈问题](https://github.com/NightFrost42/ContactQuests/issues)
