# Commands and Troubleshooting

## Start with these two

```text
/contactquests admin validate
/contactquests admin status
```

- **`validate`** checks how quests are written: missing recipients, unknown items, empty reward tables, quests that require each other, tags nobody can get, mistakes in config files. Every finding says how to fix it. Click a quest name to open it.
- **`status`** checks where mail is: how much is waiting and why, whether mailboxes are bound correctly, whether AI NPCs work. Add a player name to see only that player.

Both only look. They change nothing and never show the content of letters.

## All commands

Put names with spaces or non-English letters in quotes, such as `"Old John"`. The Tab key does it for you. Parts in `[ ]` are optional.

Everything except `open` needs permission level 2. `open` is used by quest links that players click.

### Making quests

| Command | Purpose |
| --- | --- |
| `/contactquests admin setup` | Writes examples, type declarations and templates. Files you changed are kept |
| `/contactquests admin validate` | Checks all quests and config files |
| `/contactquests admin export <chapter> [file]` | Exports a chapter, or `all` |
| `/contactquests admin import <file> [check]` | Imports a file. `check` changes nothing |
| `/contactquests admin orders` | Lists [rotating orders](./Rotating-Orders) and when they change |
| `/contactquests admin orders refresh <group>` | Replaces a group at once. Its name is the file name |
| `/contactquests open <quest ID>` | Opens a quest, for click events in texts |

### Helping players

| Command | Purpose |
| --- | --- |
| `/contactquests admin status [player]` | Shows waiting mail and the AI usage of today |
| `/contactquests admin givebinder <player>` | Gives a mailbox binding card |
| `/contactquests admin tags view <player>` | Shows the tags of the team |
| `/contactquests admin tags add <player> <tag>` | Unlocks a tag |
| `/contactquests admin tags remove <player> <tag>` | Removes a tag |
| `/contactquests admin returnkept <NPC> <player>` | Returns items an AI NPC keeps for the player |

### Managing NPCs

| Command | Purpose |
| --- | --- |
| `/contactquests admin getcount <NPC> [player]` | Shows how often mail was wrong, for yourself by default |
| `/contactquests admin setcount <NPC> <count> [player]` | Changes it, which lets you test other replies |
| `/contactquests admin removedata <NPC> [player]` | Clears the count and the kept items of one or all players. **The items are not returned** |
| `/contactquests admin removedRedundantNPC` | Removes unused names from `npc_config.json` |

## Mail is stuck

`status` names the reason:

| Reason | What to do |
| --- | --- |
| On the way | Wait |
| Waiting for the player | It arrives once the player is online |
| No mailbox | The team places a mailbox, then sneaks and right-clicks it with a binding card. `givebinder` gives one |
| Mailbox full | It arrives once there is space |
| Waiting for the original team | It continues when the player returns to that team or the team is disbanded |
| Quest task deleted | It will not count. If that was a mistake, restore the task first |
| Recipient no longer exists | It is handled as ordinary mail. If you renamed the NPC, restore the name |

Mail never disappears. If it cannot be delivered it waits, and continues when it can.

## The server stopped suddenly

After a crash or power cut the world goes back to its last autosave. Mail, items and quest progress go back together, so nothing is lost on one side or given twice. A shorter autosave interval loses less.

## After an update of Contact or FTB Quests

If an update changes something this mod relies on, only the affected features are turned off. Everything else keeps working and the world is safe. Administrators are told which features are off when they join. Update this mod, or go back to the older version for a while.

## Report a problem

Open an issue on [GitHub](https://github.com/NightFrost42/ContactQuests/issues) with:

- `logs/latest.log`, and `logs/kubejs/server.log` if you use scripts
- the output of `/contactquests admin validate` and `status`
- the mod version and how to reproduce it
