# AI NPC

玩家给某个角色写信，由 AI 扮演它回信，还能按剧情发布委托。这个功能**默认关闭**，需要你自己准备 AI 服务，费用由服务商收取。

## 十分钟接入

### 1. 准备密钥

在 AI 服务商那里申请一个 API 密钥，存进**运行服务器的电脑**的环境变量，名字自己取，例如 `CONTACTQUESTS_LLM_KEY`。

- Windows：在“编辑系统环境变量”里添加，然后重新打开启动器或服务器窗口。
- Linux：在启动脚本里加一行 `export CONTACTQUESTS_LLM_KEY=你的密钥`。

**不要把密钥写进配置文件**。配置文件里只填环境变量的名字，它也不会发给玩家。

### 2. 填配置

打开 `config/contactquests/npc_llm.json`，把下面这份改成你自己的：

```json
{
  "enabled": true,
  "providers": {
    "my_ai": {
      "transport": "openai_compatible",
      "endpoint": "https://api.example.com/v1",
      "apiKeyEnv": "CONTACTQUESTS_LLM_KEY",
      "model": "gpt-4o-mini",
      "tools": ["publish_quest", "get_quest"]
    }
  },
  "npcs": {
    "老猎人": {
      "enabled": true,
      "provider": "my_ai",
      "persona": "你是住在森林边的老猎人，说话简短。玩家来信时先聊两句，合适时发布一个打猎或采集的委托。",
      "scope": "team",
      "tools": ["publish_quest", "get_quest"],
      "chapterId": "ai_hunter"
    }
  }
}
```

- `endpoint` 填服务商给的地址，要兼容 OpenAI 的聊天接口。必须是 `https`，只有本机的服务可以用 `http`。
- `chapterId` 是 AI 发布委托的章节，填键名或 16 位 ID。这一章要先存在，[七个示例](./七个示例)里的“AI NPC 委托”会帮你建好。
- 只想聊天，不发委托：两处 `tools` 都写成 `[]`，删掉 `chapterId`。

### 3. 试一试

执行 `/reload`，给“老猎人”寄一张明信片。你会先看到“老猎人收到了你的信，正在写回信”，过一会儿邮箱里就有回信。

没有回信时执行 `/contactquests admin status`，它会写明卡在哪里。

## 花费和安全

- **一封信通常请求一次，发布委托时两次；AI 先查旧委托，或者填错了要改时，最多四次。失败重试另算。** 想省钱，把 `cooldownTicks` 调大，把 `historyTurns` 调小。
- **会先“思考”再回答的模型，思考的内容也收费。** 老猎人这样的角色用不着，把 `reasoning` 写成 `"none"`，更快也更便宜。
- **每天有上限，刷信也不会一直花钱。** 默认每位玩家 100 封回信，全服 1000 次请求。超过后信和物品会退回，附一句“明天再寄来吧”。要改就看[每天的上限](#每天的上限)。
- `/contactquests admin status` 显示今天请求了几次、还剩几次、用了多少 token。用到八成和用完时，服务器日志也会提示。
- 会发给服务商的内容：角色设定、玩家的名字、来信的文字和物品、最近几轮对话，以及发布委托需要的任务信息。介意的服务器请告诉玩家，或使用本机的模型。
- AI 能给的奖励有上限，见[奖励限制](#奖励限制)。想完全放心，用 `allowedItems` 列出它可以给的物品。

## 全部设置

### 最外层

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 总开关 |
| `workerThreads` | `2` | 同时处理几封信（1 到 16） |
| `allowCheckmarkTasks` | `true` | 能不能发布“点一下就完成”的任务 |
| `dailyLimit`、`retry`、`rewardLimits` | 见下文 | 对全部 NPC 生效 |

### `providers`：AI 服务

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `transport` | `"mock"` | `"openai_compatible"` 是真实服务；`"mock"` 只会固定回一句话，用来测试 |
| `endpoint` | 空 | 接口地址 |
| `apiKeyEnv` | 空 | 存放密钥的环境变量名。本机模型不需要密钥时留空 |
| `model` | `"fixed-mock"` | 模型名 |
| `reasoning` | `"default"` | 思考强度，可以写 `none`、`minimal`、`low`、`medium`、`high`、`xhigh`、`max` |
| `timeoutSeconds` | `30` | 一次请求最多等多少秒（1 到 180） |
| `maxTokens` | `4096` | 一次最多生成多少 token，思考的内容也算（64 到 8192）。只是上限，用多少收多少 |
| `maxTokensField` | `"max_tokens"` | 部分新模型要改成 `"max_completion_tokens"` |
| `tools` | `[]` | 允许使用的工具：`publish_quest` 发布委托，`get_quest` 查看它发过的委托完成得怎样 |
| `userAgent` | `"Magpie/0.1.3933"` | 请求时使用的客户端标识 |

### `npcs`：每个角色

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `enabled` | `false` | 这个角色的开关 |
| `provider` | `"mock"` | 用哪个 AI 服务 |
| `persona` | 一句英文 | 角色设定，最多 8192 字 |
| `scope` | `"player"` | `"player"` 每个玩家单独聊；`"team"` 全队共用一段对话。多人队伍要发布委托时，用 `"team"` |
| `historyTurns` | `12` | 记住最近几轮对话（1 到 64） |
| `tools` | `[]` | 这个角色能用的工具。服务和角色两边都写了才有效 |
| `chapterId` | 空 | 委托发布到哪一章 |
| `questPrefix` | `"npc"` | 委托键名的开头 |
| `maxPublishedQuests` | `16` | 每段对话最多发布几个委托（0 到 128） |
| `cooldownTicks` | `40` | 两次回信至少隔多少刻（0 到 12000） |
| `autoFill` | `false` | 玩家还没接触过它时，写收件人是否也提示这个名字 |
| `model`、`reasoning` | 空 | 单独指定，不写就用服务里的 |
| `dailyLimit`、`retry`、`rewardLimits`、`allowCheckmarkTasks` | 沿用最外层 | 可以只写要改的那几项 |

### 每天的上限

写在 `dailyLimit` 里。按服务器电脑的时间，每天零点重新计数，重启不会清零。

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `maxLettersPerPlayer` | `100` | 每位玩家每天最多收到几封 AI 回信。`0` 表示不限 |
| `maxRequests` | `1000` | 每天最多请求服务商几次，重试和发布委托也算。`0` 表示不限 |
| `reply` | 空 | 超过后随信退回的话。空着就用自带的，中英文跟随玩家的语言 |

也可以给某个角色单独设置：

```json
{
  "dailyLimit": { "maxLettersPerPlayer": 30, "maxRequests": 500 },
  "npcs": {
    "老猎人": {
      "enabled": true,
      "dailyLimit": { "maxLettersPerPlayer": 5, "reply": "今天就聊到这儿，我得去查陷阱了。" }
    }
  }
}
```

- 写了 `dailyLimit` 的角色单独计算信件数，不占用其他角色的份额。
- 角色里的 `maxRequests` 只限制这个角色。全部角色加起来，仍不能超过最外层的次数。
- 每次请求都计入上限，包括工具调用后的回信和失败重试。次数用完时，已受理的信和已执行的工具结果会保存到次日继续，已发布的委托不会重复发布。

### 失败后怎么办

写在 `retry` 里。

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `maxRetries` | `5` | 失败后最多连续重试几次 |
| `delayTicks` | `200` | 第一次重试前等多久，之后每次翻倍 |
| `maxDelayTicks` | `12000` | 最长等多久 |
| `onFailure` | `"wait"` | 次数用完后：`"wait"` 保留邮件，每隔 `maxDelayTicks` 再试，服务恢复后会自动回信；`"return"` 把邮件和物品退回 |
| `pauseWhenOffline` | `true` | 玩家离线时不发请求 |

### 奖励限制

写在 `rewardLimits` 里，限制 AI 发布的**每个委托**。

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `maxRewards` | `4` | 最多几项奖励 |
| `maxItemCount` | `64` | 每项最多几件 |
| `maxTotalItems` | `128` | 合计最多几件 |
| `allowItemData` | `false` | 能不能带附魔、改名等数据 |
| `allowedItems` | `[]` | 只能给这些，写物品 ID 或 `#标签`。空着表示不限 |
| `deniedItems` | `[]` | 不能给这些 |

超出限制的委托不会发布，原因会告诉 AI，它可以在同一封信里改好再发，最多改两次。

## 玩家寄来的物品

AI 可以决定收下、退回、随下次报酬一起寄回，或者处理掉。想替玩家要回它收着的东西：

```text
/contactquests admin returnkept "老猎人" 玩家名
```

角色停用或从配置里删除后，这条命令也能用。

## 常见错误

- **一直没有回信**：先看 `/contactquests admin status`，再看服务器日志里的原因。最常见的是环境变量没设置，或设置后没有重启启动器。
- **信和物品被退回，说明天再寄**：到了[每天的上限](#每天的上限)，`/contactquests admin status` 会列出是哪个角色。
- **日志里写着 `cut off at maxTokens`**：回答太长，写到一半被截断了。把 `maxTokens` 调大，或者把 `reasoning` 写成 `"none"`。
- **会聊天，但不发委托**：`providers` 和 `npcs` 两处的 `tools` 都要写 `publish_quest`，`chapterId` 要对应存在的章节。
- **改了配置没反应**：执行 `/reload`。文件写错时会沿用上一次正确的内容，`/contactquests admin validate` 会写明错在哪里。
