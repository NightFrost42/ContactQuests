# NPC 回信与寄错处理

玩家寄来的东西任务用不上时，收件人会怎么做？默认是退回，并写一张便条。你可以在 `config/contactquests/npc_config.json` 里给每个 NPC 单独设定。

> 接入 AI 的 NPC 不看这个文件，见 [AI NPC](./AI-NPC设置)。

## 文件长什么样

任务里用到的名字会自动出现在文件里，你只要改内容。改完执行 `/reload` 生效。

```json
{
  "会长": {
    "deliveryTime": 600,
    "errorSolve": [
      {
        "count": 1,
        "returnType": "NOW",
        "message": [{ "text": "这不是我要的东西，给你寄回去了。" }]
      },
      {
        "count": 3,
        "returnType": "WithReward",
        "message": [{ "text": "你又寄错了。东西我先收着，下次随报酬一起寄回。" }]
      }
    ]
  }
}
```

上面的意思是：信件在路上走 30 秒；第 1、2 次寄错立刻退回；从第 3 次起先替玩家收着，等他领会长的奖励时一起寄回。

## 每个 NPC 的设置

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `deliveryTime` | `0` | 路上走多久，单位是刻，20 刻为 1 秒 |
| `errorSolve` | 一条退回规则 | 寄错时的规则，可以写几条 |

每条规则：

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| `count` | `1` | 从第几次寄错开始用这条 |
| `returnType` | `"NOW"` | 怎么处理物品，见下表 |
| `message` | 自带的回信 | 写几条就随机选一条 |
| `styleType` | `"Random"` | 回信用什么明信片：`Random` 随机，`Specific` 用 `message` 里写的 `style`，`Same` 和玩家来信相同 |
| `style` | `"default"` | `Same` 但玩家没寄明信片时用它 |
| `isAllEnder` | `false` | 用末影邮件，立刻送达 |

| `returnType` | 物品怎么处理 |
| --- | --- |
| `"NOW"` | 立刻退回，附一封回信 |
| `"Save"` | 替玩家收着，并回信 |
| `"WithReward"` | 替玩家收着，先不回信；等他领取这个 NPC 的奖励时一起寄回 |
| `"Discard"` | **丢弃**，并回信 |

大小写要和表里一致。

`message` 里的每一条可以写 `text`、`style`、`isEnder` 和 `weight`（越大越常被选中）。`\n` 表示换行。`text` 写 `<default>` 就是自带的回信：跟随玩家的语言，按上表的处理方式说明东西是退回了还是收着了。

## 回信里能用的变量

| 写法 | 会变成 |
| --- | --- |
| `<trigger_count>` | 这是第几次寄错 |
| `<item_1_name>`、`<item_1_count>` | 第 1 种物品的名字和数量，还有 `item_2`、`item_3`…… |
| `<total_count>` | 一共多少件 |
| `<total_types>` | 一共几种 |

想用别的变量，可以在脚本里登记，见[接口与事件速查](./接口与事件速查#事件)。

## 相关命令

| 命令 | 作用 |
| --- | --- |
| `/contactquests admin getcount "会长" <玩家>` | 看他寄错过几次 |
| `/contactquests admin setcount "会长" 0 <玩家>` | 重新计数 |
| `/contactquests admin removedata "会长" <玩家>` | 清掉次数和收着的物品。**物品不会退回** |
| `/contactquests admin removedRedundantNPC` | 删掉文件里已经用不到的名字 |

## 常见错误

- **改了没反应**：执行 `/reload`。还是没有的话，多半是文件写错了，看下一条。
- **文件写坏了**：会继续使用上一次正确的内容，日志和 `/contactquests admin validate` 会写明哪里错了。你写的内容不会被清空。
- **用脚本处理来信**：`mailReceived` 事件里调用 `intercept()` 后，就不算寄错，也不会走这里的规则。
