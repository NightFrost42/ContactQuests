# NPC Replies and Wrong Mail

What does a recipient do with mail no quest needs? By default it is returned with a note. In `config/contactquests/npc_config.json` you can decide this for every NPC.

> NPCs run by AI ignore this file, see [AI NPCs](./AI-NPC).

## The file

Names used by quests are added on their own, so you only change the content. Run `/reload` afterwards.

```json
{
  "Guildmaster": {
    "deliveryTime": 600,
    "errorSolve": [
      {
        "count": 1,
        "returnType": "NOW",
        "message": [{ "text": "I did not ask for this. Here it is back." }]
      },
      {
        "count": 3,
        "returnType": "WithReward",
        "message": [{ "text": "Wrong again. I will keep it and return it with your next reward." }]
      }
    ]
  }
}
```

Mail takes 30 seconds. The first two mistakes are returned at once. From the third on, the items are kept and come back with the next reward from the Guildmaster.

## Settings of an NPC

| Field | Default | Meaning |
| --- | --- | --- |
| `deliveryTime` | `0` | Travel time in ticks, 20 ticks are one second |
| `errorSolve` | one rule that returns mail | Rules for wrong mail |

Each rule:

| Field | Default | Meaning |
| --- | --- | --- |
| `count` | `1` | Used from this mistake on |
| `returnType` | `"NOW"` | What happens to the items, see below |
| `message` | built-in replies | One of the entries is picked at random |
| `styleType` | `"Random"` | Postcard of the reply: `Random`, `Specific` for the `style` in `message`, or `Same` as the player's |
| `style` | `"default"` | Used by `Same` if the player did not send a postcard |
| `isAllEnder` | `false` | Uses ender mail, which arrives at once |

| `returnType` | Items |
| --- | --- |
| `"NOW"` | Returned at once with a reply |
| `"Save"` | Kept for the player, with a reply |
| `"WithReward"` | Kept without a reply, and returned with the next reward from this NPC |
| `"Discard"` | **Destroyed**, with a reply |

Upper and lower case matter.

Entries of `message` accept `text`, `style`, `isEnder` and `weight` (larger is picked more often). `\n` starts a new line. `<default>` as `text` is the built-in reply, which follows the language of the player and says whether the items were returned or kept.

## Placeholders

| Write | Becomes |
| --- | --- |
| `<trigger_count>` | How many mistakes there were |
| `<item_1_name>`, `<item_1_count>` | Name and amount of the first item, then `item_2`, `item_3` and so on |
| `<total_count>` | Number of items |
| `<total_types>` | Number of different items |

Scripts can add more, see [Script Reference](./Script-Reference#events).

## Commands

| Command | Purpose |
| --- | --- |
| `/contactquests admin getcount "Guildmaster" <player>` | Shows the number of mistakes |
| `/contactquests admin setcount "Guildmaster" 0 <player>` | Starts over |
| `/contactquests admin removedata "Guildmaster" <player>` | Clears mistakes and kept items. **The items are not returned** |
| `/contactquests admin removedRedundantNPC` | Removes names that are no longer used from the file |

## Common mistakes

- **Nothing changed**: run `/reload`. If that does not help, the file probably has a mistake.
- **The file has a mistake**: the last working content stays in use. The log and `/contactquests admin validate` say what is wrong. Your text is never deleted.
- **A script handles the mail**: after `intercept()` in `mailReceived` it does not count as wrong mail, and these rules are not used.
