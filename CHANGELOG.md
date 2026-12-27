# Changelog

All notable changes to **ContactQuests** are documented in this file.

## [2.4.1-1.20.1] - 2026-12-28

### 🇨🇳 中文更新日志

- **寄件台说明显示不全**　装了派件升级后，说明最后一行经常被切掉一半，看不出有几个任务在等你选边、有几个要你亲手寄。现在说明从三行加到四行，这两条提示也写短了，中英文界面都能一眼看完。文字实在太长时末尾会有省略号，把鼠标移到说明上可以看全文。

### 🇺🇸 English

- **Cut-off text on the Mail Dispatcher** With a Dispatch Upgrade installed, the last line of the notes was often cut in half, so you could not see how many tasks wait for you to pick a side or have to be mailed by hand. The notes now have four lines instead of three, and both messages are shorter. If a text is still too long, it ends with an ellipsis, and hovering over the notes shows all of it.

## [2.4.0-1.20.1] - 2026-12-27

### 🇨🇳 中文更新日志

使用说明见 [Wiki](https://github.com/NightFrost42/ContactQuests/wiki)。

**玩家**

- **通讯录**　“邮件记录”多了一页。每个 NPC 一行，写明他在等什么、还差多少、有几件邮件在路上，点一下跳到对应任务，也可以搜索。只列接触过的 NPC，还没解锁的任务不露出名字。
- **取件台**　贴着队伍邮箱放，漏斗从它这里直接取走包裹和信里的货物。它自己不存东西，漏斗要多少才从邮箱拿多少。明信片、红包、自选奖励和线索信留在邮箱里，等你亲手打开。
- **寄件台**　贴着邮筒放，把送进来的货物打包寄给收件人，和手动寄件一样消耗信封或包装纸。只收任务还缺的数量。
- **派件升级**　装进寄件台后，自动挑选队伍的包裹任务寄出。先寄哪个有四种选择：按任务书顺序、先完成快的、轮流推进、只寄置顶的。只能选一边的任务会等你决定。
- **谁的机器**　取件台和寄件台替绑定的队伍做事，只有队员能打开。直接放下就归你的队伍；想让别人或机器替你放，先拿在手里潜行右键绑定。拆掉就解除绑定，离队的人留下的绑定作废。寄件台被外人、机器或爆炸拆掉时，里面的东西寄回队伍邮箱。
- **机械动力联动**　寄件台直接收机械动力 6 的包裹，按包裹上的地址寄出，装不下时分成几封。取件台旁边也可以接打包机。不装机械动力时，用原版漏斗一样能用。

**整合包作者**

- **轮换订单**　在 `config/contactquests/orders/` 放一个 JSON 文件，就能让一组委托按游戏日或现实时间自动更换，不需要 KubeJS。截止前寄出的都算数，奖励自动寄到；没凑够的退回原物；没上线的人以后上线时照样能拿到奖励。任务书和寄件单会写还剩多久。`/contactquests admin setup` 会写出一份示例。

**服主**

- **AI 每日上限，升级后默认生效**　每名玩家每天最多收到 100 封 AI 回信，整个服务器每天最多发出 1000 次 AI 请求。到上限后，信和物品会原样退回，并附上说明。在 `npc_llm.json` 的 `dailyLimit` 里修改，写 0 表示不限，单个 NPC 可以单独设置。
- **AI 用量**　`/contactquests admin status` 显示今天的请求数、剩余次数和 token 用量，用到八成时提醒管理员。
- **订单命令**　`/contactquests admin orders` 查看各组订单，`refresh` 立刻更换一组。`admin validate` 会检查订单文件。
- **自动化开关**　模组配置新增 `mail_automation`（允许取件台和寄件台工作）和 `automation_needs_wrapping`（寄件台消耗包装材料），默认都开启。

**修复**

- **编辑器**　新建寄件任务或邮寄奖励时，选好物品会接着打开设置，直接填收件人和数量。选收件人的界面打开就能打字，输入后按回车或点“确认”就能用，不必先在名单里点一下。
- **重复提示**　单人玩家收到任务寄来的邮件时，不再连着弹两次提示。
- **AI 委托**　AI 填错委托时，现在能在同一封信里改正再发；以前信里说给了委托，任务书里却没有。它也知道自己发过哪些委托、完成得怎样，会用玩家写信的语言回信（信里没写字时，用玩家的游戏语言），新委托不再和旧的叠在同一个位置。它会说对收到了什么，也不再用点一下就完成的打勾任务代替要寄东西的委托。
- **AI 长信**　一张写不下时，在一句话结束的地方换下一张，不再把单词切成两半；英文信用的明信片也更少。
- **AI 回信被截断**　会先思考的模型容易超出长度上限，然后反复重试、反复花钱。默认上限从 1024 提高到 4096，仍然超出时日志会写明原因。配置里写过 `maxTokens` 的不受影响。
- **卡顿**　装了监听任务状态的脚本（`ContactEvents.mutexChanged` 等）时，大任务书里一次到很多信不再卡住服务器。任务和奖励邮件每刻各最多处理约 6 毫秒，没送完的下一刻接着送。
- **按顺序完成的任务**　还没轮到的那一项不再提前收件，寄来的东西照常退回。以前寄信能跳过前面的步骤。
- **AI 全队对话**　寄信的人在 AI 发布委托的途中离队，全队和这个 NPC 的对话不再一直卡住，那封信会退回给他。
- **自动填写**　服务器卡顿、寄件界面打开得慢时，不再提前放弃，最多等 10 秒。
- **任务书保存**　硬盘或文件暂时被占用、没写成功时，会自动再试。
- **设置界面**　一次改好几项再点完成时，不再偶尔有一项变回原样。
- **模板**　`send_item` 和 `red_packet` 没写标题时，任务名写明寄什么给谁，同一个 NPC 的几个任务不再同名。
- **ProbeJS**　和 ProbeJS Legacy 6 或 ProbeJS 7 一起安装时，本模组脚本的补全和检查照常可用。
- **用词**　界面里“信件”和“明信片”混用的地方已统一。
- **脚本**　只检查任务定义（`ContactQuests.check`）之后，收件人名单不再需要重新整理。

**升级说明**

- 新增了方块和物品，**客户端和服务端必须一起升级**到 2.4.0。
- 进度、邮件、绑定、配置和旧脚本都照常可用。

### 🇺🇸 English

The documentation is on the [wiki](https://github.com/NightFrost42/ContactQuests/wiki).

**Players**

- **Contact book** The mail log has a new page with one row per NPC: what they are waiting for, how much is missing and how much mail is on its way. Click a row to open its quest, or search. Only NPCs you have dealt with are listed, so locked quests stay secret.
- **Mail Collector** Place it next to your team's mailbox, and hoppers can take the goods in your parcels and letters from it. It stores nothing itself: goods leave the mailbox only when a hopper takes them. Postcards, red packets, choice rewards and letters with a clue stay in the mailbox for you to open.
- **Mail Dispatcher** Place it next to a postbox. It packs the goods you feed it and mails them to the recipient, using envelopes or wrapping paper as you would by hand. It only accepts what quests still need.
- **Dispatch Upgrade** Put it into a Mail Dispatcher to pick your team's parcel quests automatically. Choose what goes first: quest book order, closest to done, taking turns, or pinned quests only. Quests that close another path wait for your decision.
- **Whose machine** Both machines work for one team, and only its members can open them. Placing one binds it to your team. To have someone else or a machine place it, bind it first by sneaking and right-clicking with it in hand. Breaking it removes the binding, and a binding made by someone who has left the team no longer counts. If a stranger, a machine or an explosion breaks a Mail Dispatcher, its contents are mailed to your team's mailbox.
- **Create support** The Mail Dispatcher accepts Create 6 packages, mails them to the address on the package, and splits those that do not fit. A Packager can also take goods from a Mail Collector. Without Create, everything works with hoppers.

**Pack authors**

- **Rotating orders** One JSON file in `config/contactquests/orders/` makes a set of jobs change by in-game days or real time, without KubeJS. Everything mailed before the deadline counts, and rewards arrive on their own. Goods sent for an unfinished order come back, and members who were away still get their rewards when they return. The quest book and the mailing slip show the time left. `/contactquests admin setup` writes an example.

**Server owners**

- **Daily AI limits, on by default after updating** Each player receives at most 100 AI letters a day, and the server sends at most 1000 AI requests a day. Above that, letters and items are returned with a note. Change `dailyLimit` in `npc_llm.json`; 0 means no limit, and each NPC can have its own.
- **AI usage** `/contactquests admin status` shows today's requests, what is left and the tokens used. Operators are told at 80 percent.
- **Order commands** `/contactquests admin orders` lists the orders, and `refresh` changes a set at once. `admin validate` checks the order files.
- **Automation switches** The mod settings gain `mail_automation` (allow the Mail Collector and Mail Dispatcher to work) and `automation_needs_wrapping` (the Mail Dispatcher uses up wrapping). Both are on by default.

**Fixes**

- **Editor** After you pick the item for a new mail task or mail reward, its settings open, so you can fill in the recipient and amount right away. The recipient list takes your typing as soon as it opens. Press Enter or click Accept to use the name; there is no need to click it in the list first.
- **Double notice** Players on their own no longer see two pop-ups for every letter from a quest.
- **AI quests** When the AI makes a mistake in a quest, it can now correct it in the same letter. Before, the letter promised a quest that was not in the quest book. The AI also knows which quests it gave out and how far they are, answers in the language of the player's letter (or of their game, if the letter has no words), and no longer places new quests on top of old ones. It names the items it received correctly, and no longer uses a one-click checkmark task where you should mail something.
- **Long AI letters** A letter that needs several cards now continues after the end of a sentence instead of cutting words in two, and English letters need fewer cards.
- **Cut off AI letters** Models that think first often hit the length limit, then retried and cost money again and again. The default limit is now 4096 instead of 1024, and the log names the reason if that is still too little. A `maxTokens` you have set yourself stays as it is.
- **Lag** With a script listening to quest states, such as `ContactEvents.mutexChanged`, many letters arriving at once in a large quest book no longer freeze the server. Quest mail and reward mail each take about 6 ms per tick at most, and the rest follows on the next tick.
- **Tasks in order** A task whose turn has not come yet no longer accepts mail early; what you sent comes back as usual. Mail could skip steps before.
- **AI team conversations** When someone leaves the team while the AI is giving out a quest for their letter, the team's conversation with that NPC no longer hangs. The letter goes back to its sender.
- **Autofill** no longer gives up early when a slow server takes a while to open the mail screen. It waits up to 10 seconds.
- **Saving quests** When the disk or a file is busy, saving the quest book is tried again.
- **Settings screen** Changing several settings at once no longer turns one of them back now and then.
- **Templates** Without a title, `send_item` and `red_packet` name the quest after what goes to whom, so several quests for one NPC can be told apart.
- **ProbeJS** Completion and checks for this mod's scripts keep working next to ProbeJS Legacy 6 or ProbeJS 7.
- **Wording** Letters and postcards are no longer mixed up in the interface.
- **Scripts** Only checking quest definitions (`ContactQuests.check`) no longer makes the recipient list be rebuilt.

**Upgrading**

- There are new blocks and items, so **update the client and the server together** to 2.4.0.
- Progress, mail, mailboxes, settings and old scripts keep working.

## [2.3.0-1.20.1] - 2026-12-25

### 🇨🇳 中文更新日志

包含原定 2.2.2 的全部修复，2.2.2 没有单独发布。新的使用说明见 [Wiki](https://github.com/NightFrost42/ContactQuests/wiki)。

**玩家**

- **寄信少一步**　打包任务物品后，打开邮筒时收件人已经填好，仍可修改。带着几封寄给不同人的信时，点名字切换。不再占用剪贴板。
- **收信像收信**　来信使用 Contact 的新邮件弹窗，写明寄件人，配一声轻响。同时到达的合并成一条，隐藏内容的奖励不透露内容。上线时邮箱里有信会提示一次。
- **不再出戏**　界面不显示内部标签名和任务 ID。绑定卡图标只在手持绑定卡或看向邮箱时出现。AI NPC 收到信后会告诉你正在写回信。
- **新界面**　任务提交改成“寄件单”，写明寄给谁、已送达、在途和还差多少，不能寄出时直接说明原因。邮件记录有物品图标、邮戳和处理办法。自选奖励可以预览真实的明信片。界面颜色跟随任务书主题。
- **可以关掉**　自动填收件人、来信提示音和邮箱图标各有开关。“邮件记录”可以设快捷键。
- **NPC 的默认回信**　没有写过回信的 NPC 不再回复 `Hello World!`，而是按玩家的语言说明东西是退回了还是先收着。

**整合包作者**

- **批量定义任务**　`ContactEvents.quests` 和 `ContactQuests.batch` 可以一次定义整章任务：没有就新建，有就改成脚本里的样子，进度跟着键名保留。前置、互斥等可以直接写键名。有一处错误就全部不生效，并一次列出所有错误和拼写建议。`ContactQuests.check` 只检查不改动。
- **导入、导出和模板**　`/contactquests admin export` 和 `import` 用 JSON 搬运或批量修改任务，不需要 KubeJS。自带六个模板。
- **示例和代码补全**　`/contactquests admin setup` 写出七个带注释的示例脚本、类型声明和模板，不覆盖你改过的文件。
- **找问题**　`/contactquests admin validate` 检查任务和配置，每条附修改建议。`/contactquests admin status` 说明邮件为什么还没送到。
- **编辑器**　收件人可以从用过的名字里选，明信片多行编辑并实时预览，每个选项有说明。标签转换列表可以搜索。模组设置填错时直接标出。
- **物品写法**　物品可以带数量，例如 `16x minecraft:apple`，也可以和 `/give` 命令一样带附加数据。
- **标签**　可以用语言文件给标签起名：`contactquests.tag.标签名`。标签命令会补全标签，中文标签自动加引号。

**服主**

- **FTB Quests 和 Contact 更新**　不再限制 FTB 三个模组的小版本。它们改动接口时，只停用受影响的功能，存档不受影响，管理员登录时会收到提示。如果改动的是寄信、邮箱或领奖的核心接口，仍需更新本模组。
- **AI NPC 配置**　`npc_llm.json` 新增失败重试、奖励限制、并发数、客户端标识和 token 字段名，单个 NPC 可单独设置。旧文件会自动补上新字段，原文件备份为 `npc_llm.json.bak`。
- **AI 奖励默认受限，旧配置同样生效**　每个 AI 任务默认最多 4 项奖励，单项最多 64 件，合计最多 128 件，且不能带自定义物品数据。需要更高上限请修改 `rewardLimits`。
- **AI NPC 稳定性**　请求失败后按逐次加长的间隔重试，默认 5 次，之后保留信件继续等待，也可改为退回。玩家离线时默认暂停请求。`timeoutSeconds` 现在是整次请求的总时限。NPC 停用或删除后，管理员仍可用 `/contactquests admin returnkept <NPC> <玩家>` 退还它保管的物品。
- **性能**　脚本新建 1000 个任务，测试电脑上从约 35 秒降到约 1.6 秒。改动少量任务时只发送改动的部分，不再让所有人重收整份任务。

**修复**

- **丢失与崩溃**　强制关闭服务器后，信件、奖励和任务进度会一起回到上次存档的样子，不再缺失或重复。停服前一刻领取的奖励不再丢失。单条记录损坏时只跳过该条。团队奖励倍率很大时不再溢出，很小时至少发一件。
- **卡死**　单人游戏同步任务出错后不再卡死。任务状态变更中途出错后，该队伍仍会触发状态事件。
- **自动填充**　按物品实际的堆叠上限填充，末影珍珠每封红包装 16 个，工具每封 1 个。之前会反复点击，直到关闭界面。没有完成时会说明原因。
- **队伍变动**　队伍解散后，未送达的奖励改寄到收件人的当前队伍，在途邮件和 AI NPC 保管的物品退回寄件人。创建或加入队伍时，已解锁的标签和脚本设置的任务状态会一起带走。
- **自选奖励**　失效的领奖明信片会说明原因，并变回普通明信片。正文超过卡面上限时自动截断。
- **团队绑定卡**　背包里已有卡时不再重复发放。创造模式绑定不消耗卡片。绑定提示写明要潜行右键。
- **脚本**　`moveQuest` 不再让任务重复。`/ftbquests reload` 不再丢失当前存档的单独设置。`event.isPostcard` 不再总是为真。`editXxxSaved` 只影响当前存档。脚本修改任务后，管理员不再失去编辑权限。寄件数量小于 1 会被拒绝，互斥任务会忽略已删除的任务。
- **1.20.1 专有**　重新定义章节不再清掉章节图片。`createPostcard` 拼接标签不再报错。没有写标题的奖励不再显示语言键。
- **配置文件**　`npc_config.json` 等文件被杀毒软件等短暂占用时会自动重试，不再停止保存。

**升级说明**

- 网络协议与 2.2.1 相同，但新界面和提示需要更新客户端，建议客户端与服务端一起升级。
- 进度、邮件、绑定和旧脚本都照常可用。`createQuest` 的行为不变。

### 🇺🇸 English

Includes every fix planned for 2.2.2, which was not released on its own. The new documentation is on the [wiki](https://github.com/NightFrost42/ContactQuests/wiki).

**Players**

- **One step less** After packing a quest item, the recipient is already filled in when you open a postbox. You can still change it, and with letters for several people you pick the name. The clipboard is no longer used.
- **Mail that feels like mail** New mail uses Contact's own notice with the sender's name and a soft sound. Letters that arrive together share one notice, and hidden rewards stay hidden. You are told once when you join and mail is waiting.
- **No more internals** Tag names and quest IDs are no longer shown. The binding card icon only appears while you hold the card or look at a mailbox. AI NPCs tell you they have your letter and are writing back.
- **New screens** Submitting a quest item is now a mailing slip with the recipient and what is delivered, on its way and still needed. If you cannot send it, the reason is written there. The mail log has item icons, postmarks and advice. Choice rewards preview the real postcard. Colours follow your quest book theme.
- **Switches** Filling in recipients, the mail sound and the mailbox icon can be turned off, and the mail log can have a key.
- **Default NPC replies** NPCs without replies of their own no longer answer `Hello World!`. They say in the player's language whether the items were returned or kept for now.

**Pack authors**

- **Many quests at once** `ContactEvents.quests` and `ContactQuests.batch` define whole chapters: missing quests are created, existing ones become what the script says, and progress stays with the key. Dependencies and other references can use keys. One mistake keeps everything unchanged, and all mistakes are listed with spelling suggestions. `ContactQuests.check` only checks.
- **Import, export and templates** `/contactquests admin export` and `import` move or edit quests as JSON without KubeJS. Six templates are included.
- **Examples and completion** `/contactquests admin setup` writes seven commented example scripts, type declarations and the templates. Files you changed are not overwritten.
- **Finding problems** `/contactquests admin validate` checks quests and settings and suggests a fix for each problem. `/contactquests admin status` tells why mail is still waiting.
- **Editor** Pick recipients from names already in use, edit postcards on several lines with a live preview, and read an explanation of every option. The tag conversion list can be searched. The settings screen marks mistakes.
- **Writing items** Items can carry an amount, such as `16x minecraft:apple`, and extra data as in the `/give` command.
- **Tags** Name tags with a language file: `contactquests.tag.<tag>`. Tag commands suggest tags and add quotes where needed.

**Server owners**

- **FTB Quests and Contact updates** Minor versions of the three FTB mods are no longer limited. If an interface changes, only the affected feature turns off, the world is not harmed, and operators are told when they join. If the core interface for sending, mailboxes or claiming changes, ContactQuests still needs an update.
- **AI NPC settings** `npc_llm.json` gains retries, reward limits, concurrency, client name and token field name, which each NPC can override. Old files receive the new fields automatically, with the original kept as `npc_llm.json.bak`.
- **AI rewards are limited by default, including for existing configs** Each AI quest may give at most 4 rewards, 64 items per reward and 128 items in total, without custom item data. Edit `rewardLimits` to allow more.
- **AI NPC reliability** Failed requests are retried with growing intervals, 5 times by default. After that the letter waits for the provider, or is returned if you prefer. Requests pause while the player is offline by default. `timeoutSeconds` now covers the whole request. Operators can still return items held by a disabled or removed NPC with `/contactquests admin returnkept <npc> <player>`.
- **Performance** Creating 1000 quests from a script went from about 35 seconds to about 1.6 on the test computer. Small changes are sent on their own instead of the whole quest book.

**Fixes**

- **Lost items and crashes** After a killed server, letters, rewards and progress return to the last save together, so nothing is missing or doubled. Rewards claimed right before a server stop are kept. A damaged record is skipped on its own. Large team multipliers no longer overflow, and small ones give at least one item.
- **Freezes** Single-player worlds no longer freeze after a failed quest sync. Teams keep firing quest state events after an error during a progress change.
- **Autofill** follows each item's real stack limit, so a red packet takes 16 ender pearls or 1 tool. It used to keep clicking until you closed the screen. It now explains why it could not finish.
- **Team changes** After a team disbands, undelivered rewards go to the recipient's current team, and mail in transit and items held by AI NPCs return to the sender. Unlocked tags and quest states set by scripts carry over when you create or join a team.
- **Choice rewards** Expired claim postcards explain why and become ordinary postcards. Text longer than the card allows is cut.
- **Team Binding Card** You no longer receive another card while you have one. Binding in creative mode does not use it up. The instructions now say to sneak and right-click.
- **Scripts** `moveQuest` no longer duplicates quests. `/ftbquests reload` no longer loses per-world settings. `event.isPostcard` is no longer always true. `editXxxSaved` only affects the current world. Operators keep edit access after a script changes quests. Mail amounts below 1 are rejected, and mutually exclusive quests ignore deleted quests.
- **Only on 1.20.1** Redefining a chapter no longer removes its images. `createPostcard` no longer fails when joining tags. Rewards without a title no longer show a language key.
- **Settings files** such as `npc_config.json` are written again when another program, such as a virus scanner, briefly holds them, instead of no longer being saved.

**Upgrading**

- The network protocol is the same as in 2.2.1, but the new screens and notices need the updated client, so update both sides.
- Progress, mail, mailboxes and old scripts keep working. `createQuest` behaves as before.

## [2.2.1-1.20.1] - 2026-12-18

### 🇨🇳 中文更新日志

- **个人邮箱转为团队邮箱（#9）**　空手潜行右键认领的个人邮箱，现在可由本人手持团队绑定卡潜行右键，直接转给当前队伍。若队伍已有其他邮箱，会提示原位置。队友和其他玩家无法代为转绑。
- **个人邮件保留**　转绑后，个人邮件仍归原玩家，重新认领个人邮箱即可收取。团队邮件单独保留。转绑失败不扣卡。

### 🇺🇸 English

- **Convert a personal mailbox to a party mailbox (#9)** After claiming a mailbox by shift-right-clicking with an empty hand, its owner can shift-right-click it with a team binding card to bind it to their current party. If the party already has a mailbox elsewhere, the message shows its location. Other players cannot convert your mailbox.
- **Private mail stays private** Claim another personal mailbox to collect your original mail. Party mail stays separate. A failed conversion keeps your card.

## [2.2.0-1.20.1] - 2026-12-12

### 🇨🇳 中文更新日志

- **邮件记录**　在 FTB 任务界面顶部点击书本图标，可查看自己在当前队伍的待投递邮件和历史记录。任务提交显示物品和数量，奖励与回信只显示寄件人和配送状态，保留隐藏奖励的惊喜。已送达表示任务或收件方已接收，队伍邮箱里的附件仍需自行取出。
- **在途进度**　邮件任务的提示和提交界面分别列出已送达、在途和还需提交的数量。进度条中绿色代表已送达，金色代表在途。预计到达时间按每秒 20 个游戏刻计算，停服期间暂停。
- **自动填充**　包裹和红包会扣除整个队伍已在途的数量。例如任务要求 10 个钻石，已送达 3 个、在途 2 个时，只再准备 5 个。若在途邮件已满足需求，提交按钮会提示无需重复寄出。
- **奖励配送**　记录会区分运输中、队伍邮箱未绑定、邮箱已满和等待原队伍。未绑定时可直接在邮件记录中领取团队绑定卡。清理邮箱或绑定后，服务器会自动重试。自选奖励明信片另有等待确认、已确认和取消状态。
- **记录保留**　服务器通用配置中的 `general.mail_history_limit` 默认为 100，表示每名玩家跨队伍合计保留的最近记录数。调小会淘汰较早记录，设为 0 会清空并停用历史记录，不影响在途邮件。仅记录摘要，不保存信件正文、AI 对话或领奖凭证。旧存档中的未结邮件可继续投递，升级前完成的邮件不会补录。
- **性能与兼容性**　任务、奖励和延迟 NPC 邮件按到期顺序调度，每类每刻最多处理 128 条，积压时会分批送达。新增队伍在途数量索引，并减少收件人搜索时重复扫描的任务。适用于 Minecraft 1.20.1 和 Forge（Java 17），沿用 2.1.7 的依赖版本。网络协议有更新，客户端与服务端请一起升级。

### 🇺🇸 English

- **Mail log** Open the book in the quest sidebar to see your pending mail and delivery history for your current team. Task entries show items and quantities. Rewards and replies show their sender and delivery status without revealing hidden contents. Delivered rewards still need to be collected from the team mailbox.
- **Task progress** Mail task tooltips and submission screens show delivered, in transit and still needed amounts. Green marks delivered progress and gold marks items in transit. Estimates assume 20 game ticks per second. Timers pause when the server stops.
- **Autofill** Parcels and red packets deduct outstanding team submissions. For a ten-diamond task with three delivered and two in transit, autofill prepares five. The submit button warns when mail already on its way covers the task.
- **Delivery updates** See when a team mailbox is missing or full, get a team binding card from the log, and follow automatic retries. Choice postcards show pending confirmation, confirmed or cancelled states.
- **Retention** The server common setting `general.mail_history_limit` keeps up to 100 completed records per player across teams by default. Lowering it drops older entries. Zero clears and disables history while leaving deliveries intact. Summaries exclude letter text, AI dialogue and claim tokens. Existing pending deliveries carry over. Older completed mail is not backfilled.
- **Performance and compatibility** Task, reward and delayed NPC queues process up to 128 due entries per queue per tick. Large batches may arrive over several ticks. Team reservations are indexed and recipient searches reuse quest data within each request. For Minecraft 1.20.1 and Forge (Java 17) with the same dependencies as 2.1.7. Update both clients and servers for the new network protocol.

## [2.1.7-1.20.1] - 2026-12-12

### 🇨🇳 中文更新日志

- **适用版本**　Minecraft 1.20.1、Forge 47.4.29、Java 17。本次沿用 2.1.6 的依赖版本。
- **普通 NPC 寄存**　修复同类附件累积过多时超出 NBT 数量范围、读档后丢失物品的问题。`Save` 和 `WithReward` 按物品堆叠上限分组保存，保留自定义 NBT 标签。拆分后，回信中的物品序号、种类数和总数保持不变。
- **NPC 配置**　`npc_config.json` 读取失败时保留上次有效配置，暂停自动补全和清理。修复文件后执行 `/reload` 即可恢复。正常改写前会把上一版有效文件保存为同目录的 `npc_config.json.bak`。
- **延迟邮件**　新寄出的 NPC 邮件和任务剩余附件会记住寄出时的 FTB 队伍。寄件人换队后，邮件保留到本人上线并回到原队才继续处理。旧存档中缺少队伍信息的邮件仍按寄件人上线时的队伍处理。
- **AI NPC 满仓**　`keep` 满仓时先等待 20 刻。若重试时仍放不下且有后续来信，NPC 会整封保留已收下的信，让后续的 `return` 能退回物品。保留的信仍占用队列名额。管理员可用 `/contactquests admin returnkept "<NPC>" <玩家>` 将该会话已保留的物品寄给指定在线玩家。队伍会话共用寄存，请确认收件人。此命令需要权限等级 2，未处理的来信和 `withReward` 寄存不受影响。
- **自选奖励**　减少离线等待期间重复序列化奖励表的开销。任务编辑、重新加载后首次到期和实际发奖前都会重新核对。脚本直接修改奖励表且未通知 FTB 时，离线请求会在 100 至 199 刻的定期检查中发现变动。

### 🇺🇸 English

- **Compatibility** Built for Minecraft 1.20.1, Forge 47.4.29 and Java 17 with the same dependencies as 2.1.6.
- **NPC storage** now splits accumulated `Save` and `WithReward` attachments at the item's stack limit. Custom NBT tags, placeholder order and logical item totals are preserved.
- **NPC configuration** keeps the last valid settings in memory if `npc_config.json` fails to load. Automatic additions and pruning pause until the file is repaired and reloaded with `/reload`. Successful rewrites keep the previous file as `npc_config.json.bak`.
- **Delayed NPC mail** and leftover task attachments now wait for the sender to be online and back on the original FTB team. Older entries without a team ID still use the sender's current team.
- **AI NPC storage** retries a full `keep` after 20 ticks. If another letter is waiting and storage is still full, the accepted envelope is held intact so a later `return` can proceed. Held letters count against the inbox quota. Operators with permission level 2 can use `/contactquests admin returnkept "<NPC>" <player>` to send kept items to an online player. Team conversations share storage, so choose the recipient carefully. Pending mail and `withReward` escrow stay untouched.
- **Choice rewards** avoid repeated table serialization while players are offline. Checks run after edits, when a reloaded request first comes due and before delivery. Staggered audits every 100–199 ticks catch direct script changes that bypass FTB notifications.

## [2.1.6-1.20.1] - 2026-11-21

### 🇨🇳 中文更新日志

#### ✨ 新增功能
- **明信片选择奖励（`contactquests:parcel_choice`）**：新增第六类邮件奖励。玩家点击奖励后可在选择界面挑选关联奖励表中的条目，并进入回信引导界面查看预设信件内容（支持一键复制或一键填充到背包内空白明信片）。通过邮筒向对应 NPC 寄回该明信片后，即可收到所选奖励。
  - 支持在奖励编辑中设置模板分组（`template_group`）与自定义选项名称（`option_labels`），并默认排除在“一键全部领取”之外。
  - 服务端配置文件 `config/contactquests/choice_templates.json` 支持按玩家客户端语言自动选用英文（`en_us`）或默认中文信件模板，支持 `{recipient}`、`{player}`、`{quest}`、`{task_goal}`、`{reward}` 占位符，并随 `/reload` 热重载。
- **盲盒 / 神秘包裹隐藏内容（`hide_contents`）**：所有邮件奖励均支持勾选 `hide_contents`（隐藏奖励内容）。开启后，玩家在任务界面将看到密封包裹图标、“神秘包裹”标题与提示文案，领取并寄达后才揭晓具体内容（处于任务编辑权限下仍可直接预览完整奖励）。
- **可选 AI NPC 书信往来与动态发任务（`config/contactquests/npc_llm.json`）**：新增纯服务端 OpenAI 兼容大模型 NPC 交互配置（默认关闭，需管理员显式配置并启用）。
  - **密钥与传输安全**：`providers` 中仅填写服务端环境变量名 `apiKeyEnv`，凭证永不下发至客户端；支持 `mock`（测试）与 `openai_compatible`（HTTPS 远端或本机回环 HTTP）传输。
  - **沉浸式书信体验**：支持按玩家（`player`）或按 FTB 队伍（`team`）隔离对话记忆（`historyTurns`），超长回信按 Contact 明信片渲染区域与 1024 字符上限自动分卡连寄，支持来信附件保留（`keep`）、退回（`return`）、随下次领奖一并寄回（`withReward`）与丢弃（`discard`）四种处置策略。
  - **结构化任务工具与防剧透**：可通过工具白名单开放 `get_quest` 与 `publish_quest`（结合 `chapterId`、`questPrefix`、`maxPublishedQuests`），由 NPC 在当前对话上下文中发布带专属解锁标签的新任务；未解锁对应任务且无历史对话且 `autoFill: false` 时，邮筒地址补全不会提前剧透 NPC 名称；AI NPC 同样严格遵守 `deliveryTime` 邮寄延迟规则。
- **KubeJS 持久化任务图谱构建 API 与状态变更事件（可选联动）**：
  - `ContactQuests` 全局对象新增持久化章节、任务、子任务与奖励增删改查及原子发布接口：`createChapter`、`createQuest`、`publishQuest`、`getChapter`/`Quest`/`Task`/`Reward`、`listChapters`/`Quests`/`Tasks`/`Rewards`、`updateChapter`/`Quest`/`Task`/`Reward`、`moveQuest`、`deleteChapter`/`Quest`/`Task`/`Reward`，支持内联奖励表 `table_data` 跨存档重载保留与完整任务属性/依赖折线控制点设置。
  - `ContactEvents` 新增 `tagUnlocked`、`mutexChanged`、`scriptBlockChanged` 三个服务端状态事件（`QuestStateEventJS`），安全暴露 16 位十六进制对象 ID、`teamId`、`playerId`、`before`/`after` 状态、`cause` 与递增 `sequence`。

#### 🔧 优化与调整
- **同收件人多任务公平分配**：向同一 NPC 寄出可同时匹配多个进行中任务的物品时，按单次提交推进完成度百分比最大者优先分配（比值相同时按任务 ID 排序），剩余未消耗物品再交由 NPC 后续处理策略或 AI NPC。
- **NPC 错信配置与多堆叠奖品改进**：
  - `npc_config.json` 的 `styleType: "Same"` 现会优先沿用玩家来信明信片样式，来信无样式时再回退规则 `style`。
  - 包裹与红包奖励（包含团队人数倍率计算后）超过单组堆叠上限（64）时自动拆分并分包投递；随机奖励包裹支持单抽项 `only_one`（玩家背包已有相同物品时不再重复发放）。
  - 队伍任务缓存保留动态 `<player_name>`，改由实际交付或领奖玩家实时解析，防止多人同队互盖名字。
- **邮箱团队归属、UI 与兼容体验提升**：
  - 单人队伍玩家使用团队邮箱绑定器也会持久化个人队伍 UUID；邮箱顶部 3D 队伍悬浮标记仅对同队成员可见；已绑定坐标在邮箱被破坏、爆炸、脚本移除或区块卸载期间队伍解散时自动清理绑定。
  - 新增 Jade 邮箱队伍提示自动换行与未知队伍兼容；新增可选 JEI 任务提交页面配方查看桥接；修复窗口短暂占用系统剪贴板导致复制全文失败的问题，加入退避重试。
  - `/reload` 同步重载自选信件模板、AI NPC 配置、占位符注册与任务索引；保持无 KubeJS 与无 JEI 环境下的零依赖独立运行。

#### 🐛 问题修复
- 修复 **ContactQuests Tag 设置** 中 `mode = ANY` 判定反转导致无法正常按“任一标签”解锁的问题，并使 FTB Quests **灵活进度（`FLEXIBLE`）** 章节严格遵守标签锁、互斥锁与脚本锁定规则。
- 修复 `/contactquests admin getcount <npc> [player]` 因错误读取不存在的参数导致无法查询触发次数的问题。
- 修复玩家与队伍同名引起的可重复刷取/翻倍邮箱物品漏洞及历史双归属别名残留，并补充 `CollectionSavedData` 与 `RewardDeliverySavedData` 从早期按维度分存到全局主世界的惰性合并迁移。
- 修复 `npc_config.json` 中 `WithReward` 在暂存/返还阶段的触发次数与回复时机（改错信时静默托管、领奖时连同回信一并寄回并直接按当前计数匹配阈值）、修复 `Discard` 漏传当次物品导致回信占位符读取为空，并持久化记录来信样式供 `"Same"` 样式继承。
- 修复明信片样式需精准匹配规范化样式 ID、红包任务禁止空壳红包误推进度并修剪祝福语首尾空白，以及纯客户端 UI / Mixin 类在专用服务端错误加载的问题。

#### 📦 前置与兼容环境
- **Minecraft**：`1.20.1` · **Forge**：`47.4.29`
- **必需依赖**：Kotlin for Forge `4.13.0`（加载器及依赖最低 `[4.13,)`）· FTB Quests `2001.4.22` · Contact `1.2.3` · OELib `0.3.2` · FTB Library · FTB Teams · Architectury API
- **可选联动**：Jade `11.13.3` · JEI `15.75.0.239` · KubeJS `2001.6.5-build.26`
- **Forge 元数据与资源**：依赖使用 `mandatory = true/false`；资源包格式保持 `pack_format: 15`。

---

### 🇺🇸 English Changelog

#### ✨ New Features
- **Postcard Choice Reward (`contactquests:parcel_choice`)**: Added the sixth mail reward type. Clicking the reward opens a selection screen for the linked Reward Table, then displays a postcard preparation screen where players can copy the letter text or auto-fill a writable Contact postcard. Sending that postcard to the assigned NPC delivers the chosen reward.
  - Supports custom `template_group`, `option_labels`, and is excluded from "Claim All" by default.
  - Server-side `config/contactquests/choice_templates.json` automatically selects client-locale groups (`en_us` or `default`) with `{recipient}`, `{player}`, `{quest}`, `{task_goal}`, and `{reward}` placeholders, and hot-reloads on `/reload`.
- **Sealed / Mystery Rewards (`hide_contents`)**: All mail reward types can enable `hide_contents` to hide the reward icon, title (`Sealed parcel`), and tooltips behind a mystery parcel appearance until claimed (while quest editors still see the full preview).
- **Optional AI NPC Correspondence & Dynamic Quests (`config/contactquests/npc_llm.json`)**: Added a server-only OpenAI-compatible LLM integration for NPC mail (disabled by default).
  - **Security & Transport**: Stores only the server environment variable name (`apiKeyEnv`)—credentials are never sent to clients. Supports `mock` and `openai_compatible` (HTTPS or loopback HTTP) providers.
  - **Immersive Mail Flow**: Supports per-`player` or per-`team` conversation history (`historyTurns`), automatic multi-postcard splitting within Contact's rendering bounds and 1024-character limit, configurable item dispositions (`keep`, `return`, `withReward` escrow returned on next reward claim from that NPC, `discard`), delivery delay compliance, and anti-spoiler address autocomplete.
  - **Structured Tools**: Optionally grant `get_quest` and `publish_quest` per NPC/provider (`chapterId`, `questPrefix`, `maxPublishedQuests`) so an NPC can publish new tag-gated quests within the active conversation.
- **Persistent KubeJS Quest Graph CRUD & State Events (Optional)**:
  - Added server-persistent chapter, quest, task, reward, and atomic quest publishing APIs on `ContactQuests` (`createChapter`, `createQuest`, `publishQuest`, `get*`, `list*`, `update*`, `moveQuest`, `delete*`), preserving inline `table_data` and full dependency/display/rule options.
  - Added `ContactEvents.tagUnlocked`, `ContactEvents.mutexChanged`, and `ContactEvents.scriptBlockChanged` (`QuestStateEventJS` exposing full 64-bit hex IDs, `teamId`, `playerId`, `before`/`after` states, `cause`, and `sequence`).

#### 🔧 Improvements
- **Fair Multi-Task Mail Allocation**: Incoming mail matching multiple active tasks for the same NPC prioritizes the task with the largest single-submission completion percentage gain (breaking ties deterministically by task ID) and routes leftover items cleanly to NPC handling.
- **Reply Style Inheritance & Reward Delivery**: `npc_config.json` `styleType: "Same"` now inherits the incoming postcard's style before falling back to the rule's `style`. Multiplied item rewards exceeding max stack size (`64`) split cleanly across stacked parcels; `ParcelRandomReward` respects `only_one` item checks; dynamic `<player_name>` placeholders stay deferred per interacting player.
- **Team Mailbox Privacy, UI & Compatibility**: Single-player teams preserve personal team markers on bound mailboxes; 3D team indicators above mailboxes render only for teammates; loaded mailbox destruction/explosions/block changes and off-chunk team disbanding clean up stale bindings cleanly. Added wrapped Jade tooltips, optional JEI recipe lookup fallback, clipboard contention retries on copy, `/reload` support for choice templates & AI NPC config, and full decoupling when KubeJS or JEI is absent.

#### 🐛 Bug Fixes
- Fixed inverted `DependencyMode.ANY` evaluation in `ContactQuests Tag Settings` and enforced explicit tag locks, mutex locks, and script blocks inside `FLEXIBLE` progression chapters.
- Fixed `/contactquests admin getcount <npc> [player]` failing to read target counts.
- Fixed a mailbox item duplication bug when a player and team shared the same name, cleaned legacy dual-owner aliases, and added lazy cross-dimension migration for `CollectionSavedData` and `RewardDeliverySavedData` to overworld storage.
- Fixed `WithReward` trigger-count evaluation and reply timing (now escrows mismatched items silently on arrival, evaluates the actual trigger count on reward claim, and mails back escrowed items with a reply postcard, including when non-item rewards execute) and fixed `Discard` omitting current-batch items from reply placeholders.
- Enforced normalized exact style ID matching on Postcard tasks, prevented empty Red Packets from advancing progress, trimmed Red Packet blessing comparisons, and isolated client-only UI/Mixin classes from dedicated servers.

#### 📦 Dependencies & Compatibility
- **Minecraft**: `1.20.1` · **Forge**: `47.4.29`
- **Required**: Kotlin for Forge `4.13.0` (loader and dependency minimum `[4.13,)`) · FTB Quests `2001.4.22` · Contact `1.2.3` · OELib `0.3.2` · FTB Library · FTB Teams · Architectury API
- **Optional**: Jade `11.13.3` · JEI `15.75.0.239` · KubeJS `2001.6.5-build.26`
- **Forge metadata and resources**: Dependencies use `mandatory = true/false`; resource packs retain `pack_format: 15`.

## [2.1.6-1.21.1] - 2026-11-19

### 🇨🇳 中文更新日志

#### ✨ 新增功能
- **明信片选择奖励（`contactquests:parcel_choice`）**：新增第六类邮件奖励。玩家点击奖励后可在选择界面挑选关联奖励表中的条目，并进入回信引导界面查看预设信件内容（支持一键复制或一键填充到背包内空白明信片）。通过邮筒向对应 NPC 寄回该明信片后，即可收到所选奖励。
  - 支持在奖励编辑中设置模板分组（`template_group`）与自定义选项名称（`option_labels`），并默认排除在“一键全部领取”之外。
  - 服务端配置文件 `config/contactquests/choice_templates.json` 支持按玩家客户端语言自动选用英文（`en_us`）或默认中文信件模板，支持 `{recipient}`、`{player}`、`{quest}`、`{task_goal}`、`{reward}` 占位符，并随 `/reload` 热重载。
- **盲盒 / 神秘包裹隐藏内容（`hide_contents`）**：所有邮件奖励均支持勾选 `hide_contents`（隐藏奖励内容）。开启后，玩家在任务界面将看到密封包裹图标、“神秘包裹”标题与提示文案，领取并寄达后才揭晓具体内容（处于任务编辑权限下仍可直接预览完整奖励）。
- **可选 AI NPC 书信往来与动态发任务（`config/contactquests/npc_llm.json`）**：新增纯服务端 OpenAI 兼容大模型 NPC 交互配置（默认关闭，需管理员显式配置并启用）。
  - **密钥与传输安全**：`providers` 中仅填写服务端环境变量名 `apiKeyEnv`，凭证永不下发至客户端；支持 `mock`（测试）与 `openai_compatible`（HTTPS 远端或本机回环 HTTP）传输。
  - **沉浸式书信体验**：支持按玩家（`player`）或按 FTB 队伍（`team`）隔离对话记忆（`historyTurns`），超长回信按 Contact 明信片渲染区域与 1024 字符上限自动分卡连寄，支持来信附件保留（`keep`）、退回（`return`）、随下次领奖一并寄回（`withReward`）与丢弃（`discard`）四种处置策略。
  - **结构化任务工具与防剧透**：可通过工具白名单开放 `get_quest` 与 `publish_quest`（结合 `chapterId`、`questPrefix`、`maxPublishedQuests`），由 NPC 在当前对话上下文中发布带专属解锁标签的新任务；未解锁对应任务且无历史对话且 `autoFill: false` 时，邮筒地址补全不会提前剧透 NPC 名称；AI NPC 同样严格遵守 `deliveryTime` 邮寄延迟规则。
- **KubeJS 持久化任务图谱构建 API 与状态变更事件（可选联动）**：
  - `ContactQuests` 全局对象新增持久化章节、任务、子任务与奖励增删改查及原子发布接口：`createChapter`、`createQuest`、`publishQuest`、`getChapter`/`Quest`/`Task`/`Reward`、`listChapters`/`Quests`/`Tasks`/`Rewards`、`updateChapter`/`Quest`/`Task`/`Reward`、`moveQuest`、`deleteChapter`/`Quest`/`Task`/`Reward`，支持内联奖励表 `table_data` 跨存档重载保留与完整任务属性/依赖折线控制点设置。
  - `ContactEvents` 新增 `tagUnlocked`、`mutexChanged`、`scriptBlockChanged` 三个服务端状态事件（`QuestStateEventJS`），安全暴露 16 位十六进制对象 ID、`teamId`、`playerId`、`before`/`after` 状态、`cause` 与递增 `sequence`。

#### 🔧 优化与调整
- **同收件人多任务公平分配**：向同一 NPC 寄出可同时匹配多个进行中任务的物品时，按单次提交推进完成度百分比最大者优先分配（比值相同时按任务 ID 排序），剩余未消耗物品再交由 NPC 后续处理策略或 AI NPC。
- **NPC 错信配置与多堆叠奖品改进**：
  - `npc_config.json` 的 `styleType: "Same"` 现会优先沿用玩家来信明信片样式，来信无样式时再回退规则 `style`。
  - 包裹与红包奖励（包含团队人数倍率计算后）超过单组堆叠上限（64）时自动拆分并分包投递；随机奖励包裹支持单抽项 `only_one`（玩家背包已有相同物品时不再重复发放）。
  - 队伍任务缓存保留动态 `<player_name>`，改由实际交付或领奖玩家实时解析，防止多人同队互盖名字。
- **邮箱团队归属、UI 与兼容体验提升**：
  - 单人队伍玩家使用团队邮箱绑定器也会持久化个人队伍 UUID；邮箱顶部 3D 队伍悬浮标记仅对同队成员可见；已绑定坐标在邮箱被破坏、爆炸、脚本移除或区块卸载期间队伍解散时自动清理绑定。
  - 新增 Jade 邮箱队伍提示自动换行与未知队伍兼容；新增可选 JEI 任务提交页面配方查看桥接；修复窗口短暂占用系统剪贴板导致复制全文失败的问题，加入退避重试。
  - `/reload` 同步重载自选信件模板、AI NPC 配置、占位符注册与任务索引；保持无 KubeJS 与无 JEI 环境下的零依赖独立运行。

#### 🐛 问题修复
- 修复 **ContactQuests Tag 设置** 中 `mode = ANY` 判定反转导致无法正常按“任一标签”解锁的问题，并使 FTB Quests **灵活进度（`FLEXIBLE`）** 章节严格遵守标签锁、互斥锁与脚本锁定规则。
- 修复 `/contactquests admin getcount <npc> [player]` 因错误读取不存在的参数导致无法查询触发次数的问题。
- 修复玩家与队伍同名引起的可重复刷取/翻倍邮箱物品漏洞及历史双归属别名残留，并补充 `CollectionSavedData` 与 `RewardDeliverySavedData` 从早期按维度分存到全局主世界的惰性合并迁移。
- 修复 `npc_config.json` 中 `WithReward` 在暂存/返还阶段的触发次数与回复时机（改错信时静默托管、领奖时连同回信一并寄回并直接按当前计数匹配阈值）、修复 `Discard` 漏传当次物品导致回信占位符读取为空，并持久化记录来信样式供 `"Same"` 样式继承。
- 修复明信片样式需精准匹配规范化样式 ID、红包任务禁止空壳红包误推进度并修剪祝福语首尾空白，以及纯客户端 UI / Mixin 类在专用服务端错误加载的问题。

#### 📦 前置与兼容环境
- **Minecraft**：`1.21.1` · **NeoForge**：`[21.1.266, 21.2)`（基于 `21.1.267` 构建）
- **必需依赖**：Contact `[1.2.3,)` · FTB Quests `[2101.1.38, 2101.2)` · FTB Library `[2101.1.39, 2101.2)` · FTB Teams `2101.1.12+` · Kotlin for Forge `[5.12.0, 6)` · OELib · Architectury API
- **可选联动**：KubeJS · Jade `[15,)` · JEI

---

### 🇺🇸 English Changelog

#### ✨ New Features
- **Postcard Choice Reward (`contactquests:parcel_choice`)**: Added the sixth mail reward type. Clicking the reward opens a selection screen for the linked Reward Table, then displays a postcard preparation screen where players can copy the letter text or auto-fill a writable Contact postcard. Sending that postcard to the assigned NPC delivers the chosen reward.
  - Supports custom `template_group`, `option_labels`, and is excluded from "Claim All" by default.
  - Server-side `config/contactquests/choice_templates.json` automatically selects client-locale groups (`en_us` or `default`) with `{recipient}`, `{player}`, `{quest}`, `{task_goal}`, and `{reward}` placeholders, and hot-reloads on `/reload`.
- **Sealed / Mystery Rewards (`hide_contents`)**: All mail reward types can enable `hide_contents` to hide the reward icon, title (`Sealed parcel`), and tooltips behind a mystery parcel appearance until claimed (while quest editors still see the full preview).
- **Optional AI NPC Correspondence & Dynamic Quests (`config/contactquests/npc_llm.json`)**: Added a server-only OpenAI-compatible LLM integration for NPC mail (disabled by default).
  - **Security & Transport**: Stores only the server environment variable name (`apiKeyEnv`)—credentials are never sent to clients. Supports `mock` and `openai_compatible` (HTTPS or loopback HTTP) providers.
  - **Immersive Mail Flow**: Supports per-`player` or per-`team` conversation history (`historyTurns`), automatic multi-postcard splitting within Contact's rendering bounds and 1024-character limit, configurable item dispositions (`keep`, `return`, `withReward` escrow returned on next reward claim from that NPC, `discard`), delivery delay compliance, and anti-spoiler address autocomplete.
  - **Structured Tools**: Optionally grant `get_quest` and `publish_quest` per NPC/provider (`chapterId`, `questPrefix`, `maxPublishedQuests`) so an NPC can publish new tag-gated quests within the active conversation.
- **Persistent KubeJS Quest Graph CRUD & State Events (Optional)**:
  - Added server-persistent chapter, quest, task, reward, and atomic quest publishing APIs on `ContactQuests` (`createChapter`, `createQuest`, `publishQuest`, `get*`, `list*`, `update*`, `moveQuest`, `delete*`), preserving inline `table_data` and full dependency/display/rule options.
  - Added `ContactEvents.tagUnlocked`, `ContactEvents.mutexChanged`, and `ContactEvents.scriptBlockChanged` (`QuestStateEventJS` exposing full 64-bit hex IDs, `teamId`, `playerId`, `before`/`after` states, `cause`, and `sequence`).

#### 🔧 Improvements
- **Fair Multi-Task Mail Allocation**: Incoming mail matching multiple active tasks for the same NPC prioritizes the task with the largest single-submission completion percentage gain (breaking ties deterministically by task ID) and routes leftover items cleanly to NPC handling.
- **Reply Style Inheritance & Reward Delivery**: `npc_config.json` `styleType: "Same"` now inherits the incoming postcard's style before falling back to the rule's `style`. Multiplied item rewards exceeding max stack size (`64`) split cleanly across stacked parcels; `ParcelRandomReward` respects `only_one` item checks; dynamic `<player_name>` placeholders stay deferred per interacting player.
- **Team Mailbox Privacy, UI & Compatibility**: Single-player teams preserve personal team markers on bound mailboxes; 3D team indicators above mailboxes render only for teammates; loaded mailbox destruction/explosions/block changes and off-chunk team disbanding clean up stale bindings cleanly. Added wrapped Jade tooltips, optional JEI recipe lookup fallback, clipboard contention retries on copy, `/reload` support for choice templates & AI NPC config, and full decoupling when KubeJS or JEI is absent.

#### 🐛 Bug Fixes
- Fixed inverted `DependencyMode.ANY` evaluation in `ContactQuests Tag Settings` and enforced explicit tag locks, mutex locks, and script blocks inside `FLEXIBLE` progression chapters.
- Fixed `/contactquests admin getcount <npc> [player]` failing to read target counts.
- Fixed a mailbox item duplication bug when a player and team shared the same name, cleaned legacy dual-owner aliases, and added lazy cross-dimension migration for `CollectionSavedData` and `RewardDeliverySavedData` to overworld storage.
- Fixed `WithReward` trigger-count evaluation and reply timing (now escrows mismatched items silently on arrival, evaluates the actual trigger count on reward claim, and mails back escrowed items with a reply postcard, including when non-item rewards execute) and fixed `Discard` omitting current-batch items from reply placeholders.
- Enforced normalized exact style ID matching on Postcard tasks, prevented empty Red Packets from advancing progress, trimmed Red Packet blessing comparisons, and isolated client-only UI/Mixin classes from dedicated servers.

#### 📦 Dependencies & Compatibility
- **Minecraft**: `1.21.1` · **NeoForge**: `[21.1.266, 21.2)` (built on `21.1.267`)
- **Required**: Contact `[1.2.3,)` · FTB Quests `[2101.1.38, 2101.2)` · FTB Library `[2101.1.39, 2101.2)` · FTB Teams `2101.1.12+` · Kotlin for Forge `[5.12.0, 6)` · OELib · Architectury API
- **Optional**: KubeJS · Jade `[15,)` · JEI
