# Configuration

All files are in `config/contactquests/`.

| File | Content | Takes effect |
| --- | --- | --- |
| `contactquests-common.toml` | Rules of the server | By itself |
| `contactquests-client.toml` | Display settings of each player | By itself |
| `npc_config.json` | Travel times and wrong mail, see [NPC Replies](./NPC-Replies) | `/reload` |
| `choice_templates.json` | Letters for choice rewards | `/reload` |
| `npc_llm.json` | See [AI NPCs](./AI-NPC) | `/reload` |
| `quests/` | Quests to import or export, see [Templates and Import](./Templates-and-Import) | With a command |
| `orders/` | Quests that change by themselves, see [Rotating Orders](./Rotating-Orders) | `/reload` |

You can also change both `.toml` files in the game: mod list → ContactQuests → Config. Wrong values are marked right away.

If a JSON file has a mistake, the last working content stays in use and your text is kept. `/contactquests admin validate` names the file and the line.

## Server rules: `contactquests-common.toml`

| Setting | Default | Meaning |
| --- | --- | --- |
| `enable_delivery_time` | `true` | Mail takes time to arrive. When off, everything arrives at once |
| `retry_interval` | `10` | Ticks between attempts while a mailbox is full or missing (1 to 12000) |
| `mail_history_limit` | `100` | Entries kept in the mail log of each player (0 to 100) |
| `default_target_addressee` | `"QuestNPC"` | Name filled into new tasks and rewards. Existing ones stay the same |
| `auto_fill_speed` | `1` | Ticks between letters when a postcard is written, 0 for at once |
| `mail_automation` | `true` | Whether Mail Collectors and Mail Dispatchers work, see [Automation and Create](./Automation-and-Create) |
| `automation_needs_wrapping` | `true` | Whether Mail Dispatchers use up envelopes and wrapping paper |

20 ticks are one second.

## Player settings: `contactquests-client.toml`

| Setting | Default | Meaning |
| --- | --- | --- |
| `fill_recipient` | `true` | Fill in the recipient at the postbox |
| `mail_sound` | `true` | Sound for new mail |
| `mailbox_icon` | `true` | Icon while holding a binding card or looking at a mailbox |

Modpacks can ship their own defaults in `config`.

## Letters for choice rewards

To claim a choice reward, the player mails a postcard that names the choice. The text is picked at random from `choice_templates.json`:

```json
{
  "default": [
    {
      "id": "warm_greeting",
      "weight": 10,
      "text": "{recipient}，展信安好：\n托付的「{quest}」已顺利办妥。\n这回谢礼想要{reward}，多谢！\n—— {player}"
    }
  ],
  "en_us": [
    {
      "id": "friendly_card",
      "weight": 10,
      "text": "Dear {recipient},\n\"{quest}\" is all taken care of!\nI'd love to go with {reward}.\nThanks, {player}"
    }
  ]
}
```

- `default` is Chinese and `en_us` is English. The language of the player decides.
- For a special tone, add a group such as `"guild"` and enter `guild` as the postcard template group of the reward.
- Placeholders: `{recipient}`, `{player}`, `{quest}`, `{task_goal}` (what the quest asked for) and `{reward}` (the choice).
- Texts have at most 1500 characters. Every `id` is used once in a group. A larger `weight` appears more often.
