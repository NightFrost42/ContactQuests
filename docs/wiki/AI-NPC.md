# AI NPCs

Players write to a character, an AI answers in its role and can hand out quests that fit the story. This is **off by default**. You need your own AI service, which charges you for its use.

## Set it up in ten minutes

### 1. Store the key

Get an API key from your AI provider and store it in an environment variable **on the computer that runs the server**. Choose any name, such as `CONTACTQUESTS_LLM_KEY`.

- Windows: add it under “Edit the system environment variables”, then restart the launcher or the server window.
- Linux: add `export CONTACTQUESTS_LLM_KEY=your-key` to the start script.

**Never write the key into the config file.** The file only holds the name of the variable and is never sent to players.

### 2. Write the config

Open `config/contactquests/npc_llm.json` and adapt this:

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
    "Old Hunter": {
      "enabled": true,
      "provider": "my_ai",
      "persona": "You are an old hunter living by the forest. You keep it short. Chat a little first, then offer a hunting or gathering job when it fits.",
      "scope": "team",
      "tools": ["publish_quest", "get_quest"],
      "chapterId": "ai_hunter"
    }
  }
}
```

- `endpoint` is the address from your provider. It has to support the OpenAI chat API and use `https`. Only services on the same computer may use `http`.
- `chapterId` is the key or 16-digit ID of the chapter for new quests. It has to exist. The AI example in [Seven Examples](./Seven-Examples) creates one.
- For conversation without quests, set both `tools` to `[]` and remove `chapterId`.

### 3. Try it

Run `/reload` and mail a postcard to “Old Hunter”. You first read that the hunter got your letter and is writing back. The answer arrives in your mailbox a little later.

If not, `/contactquests admin status` says what is wrong.

## Cost and privacy

- **A letter usually takes one request, or two when a quest is given out. It takes up to four when the AI looks up an earlier quest first or corrects a mistake. Retries come on top.** To save money, raise `cooldownTicks` and lower `historyTurns`.
- **Models that think before they answer charge for the thinking too.** A character like the old hunter does not need it. Set `reasoning` to `"none"` for faster and cheaper letters.
- **There is a daily limit, so nobody can run up the bill by sending letters all day.** By default players get 100 answers each, and the server sends 1000 requests. After that, letters and items are returned with a note to write again tomorrow. See [daily limit](#daily-limit) to change it.
- `/contactquests admin status` shows the requests sent and left today, and the tokens used. The server log also says when 80% and all of the requests are used.
- The provider receives the persona, the name of the player, the text and items of the letter, the recent conversation, and the quest data needed for new quests. Tell your players, or run a model on your own computer.
- Rewards given by the AI are limited, see [reward limits](#reward-limits). To be sure, list the items it may give in `allowedItems`.

## All settings

### Top level

| Field | Default | Meaning |
| --- | --- | --- |
| `enabled` | `false` | Main switch |
| `workerThreads` | `2` | Letters answered at the same time (1 to 16) |
| `allowCheckmarkTasks` | `true` | Whether quests may be completed with a single click |
| `dailyLimit`, `retry`, `rewardLimits` | see below | For all NPCs |

### `providers`: AI services

| Field | Default | Meaning |
| --- | --- | --- |
| `transport` | `"mock"` | `"openai_compatible"` is a real service. `"mock"` always gives the same answer, for testing |
| `endpoint` | empty | Address |
| `apiKeyEnv` | empty | Name of the environment variable with the key. Leave it empty for local models without a key |
| `model` | `"fixed-mock"` | Model name |
| `reasoning` | `"default"` | `none`, `minimal`, `low`, `medium`, `high`, `xhigh` or `max` |
| `timeoutSeconds` | `30` | Longest time for one request (1 to 180) |
| `maxTokens` | `4096` | Longest answer in tokens, including the thinking (64 to 8192). This is only a limit, you pay for what is used |
| `maxTokensField` | `"max_tokens"` | Some newer models need `"max_completion_tokens"` |
| `tools` | `[]` | Allowed tools: `publish_quest` creates quests, `get_quest` tells how far an earlier quest has come |
| `userAgent` | `"Magpie/0.1.3933"` | Client name sent with requests |

### `npcs`: the characters

| Field | Default | Meaning |
| --- | --- | --- |
| `enabled` | `false` | Switch for this character |
| `provider` | `"mock"` | Which service to use |
| `persona` | a short sentence | The role, up to 8192 characters |
| `scope` | `"player"` | `"player"`: one conversation for each player. `"team"`: one for the team. Teams that should get quests need `"team"` |
| `historyTurns` | `12` | Rounds of conversation to remember (1 to 64) |
| `tools` | `[]` | Tools of this character. They have to be listed in the service as well |
| `chapterId` | empty | Chapter for new quests |
| `questPrefix` | `"npc"` | Start of the keys of new quests |
| `maxPublishedQuests` | `16` | Most quests in one conversation (0 to 128) |
| `cooldownTicks` | `40` | Shortest time between answers (0 to 12000) |
| `autoFill` | `false` | Suggest this name at the postbox before players have met the character |
| `model`, `reasoning` | empty | Replaces the setting of the service |
| `dailyLimit`, `retry`, `rewardLimits`, `allowCheckmarkTasks` | top level | Write only what differs |

### Daily limit

Inside `dailyLimit`. Counting starts over at midnight, by the clock of the server. A restart does not reset it.

| Field | Default | Meaning |
| --- | --- | --- |
| `maxLettersPerPlayer` | `100` | Most AI answers for one player in a day. `0` means no limit |
| `maxRequests` | `1000` | Most requests to the provider in a day, including retries and quest publishing. `0` means no limit |
| `reply` | empty | What the character writes when it returns a letter. Leave it empty for the built-in text in Chinese or English, by the language of the player |

One character can have its own limit:

```json
{
  "dailyLimit": { "maxLettersPerPlayer": 30, "maxRequests": 500 },
  "npcs": {
    "Old Hunter": {
      "enabled": true,
      "dailyLimit": { "maxLettersPerPlayer": 5, "reply": "That is all for today. I have traps to check." }
    }
  }
}
```

- Letters to a character with its own `dailyLimit` are counted separately and do not use up the share of the others.
- `maxRequests` of a character limits only that character. All characters together still cannot exceed the top level number.
- Retries and follow-ups after tools count toward the limit. Once it is reached, accepted letters and tool results are saved until the next day. Published quests are not published again.

### After a failure

Inside `retry`:

| Field | Default | Meaning |
| --- | --- | --- |
| `maxRetries` | `5` | Attempts after the first failure |
| `delayTicks` | `200` | Wait before the first one, doubled each time |
| `maxDelayTicks` | `12000` | Longest wait |
| `onFailure` | `"wait"` | Afterwards `"wait"` keeps the letter and tries again every `maxDelayTicks`, so the answer comes once the service is back. `"return"` sends letter and items back |
| `pauseWhenOffline` | `true` | No requests while the player is offline |

### Reward limits

Inside `rewardLimits`, for **each quest** the AI creates:

| Field | Default | Meaning |
| --- | --- | --- |
| `maxRewards` | `4` | Number of rewards |
| `maxItemCount` | `64` | Items in one reward |
| `maxTotalItems` | `128` | Items altogether |
| `allowItemData` | `false` | Whether items may be enchanted, renamed and so on |
| `allowedItems` | `[]` | Only these item IDs or `#tags`. Empty means any |
| `deniedItems` | `[]` | Never these |

A quest over the limit is not created. The AI is told why and can correct it in the same letter, at most twice.

## Items sent by players

The AI decides whether to keep them, send them back, return them with the next reward or throw them away. To get back what it keeps:

```text
/contactquests admin returnkept "Old Hunter" <player>
```

This also works after the character was turned off or removed.

## Common mistakes

- **No answer**: look at `/contactquests admin status`, then at the server log. Usually the environment variable is missing, or the launcher was not restarted after setting it.
- **Letters come back with a note to write tomorrow**: the [daily limit](#daily-limit) is reached. `/contactquests admin status` names the character.
- **The log says `cut off at maxTokens`**: the answer was too long and stopped halfway. Raise `maxTokens`, or set `reasoning` to `"none"`.
- **It talks but gives no quests**: `publish_quest` has to be in `tools` of both the provider and the NPC, and `chapterId` has to exist.
- **Changes do nothing**: run `/reload`. After a mistake the last working content stays in use, and `/contactquests admin validate` says what is wrong.
