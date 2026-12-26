# Templates and Import

You can create many quests without scripts: write them in a JSON file and load it with a command. This also moves finished quests to another modpack.

All files live in `config/contactquests/quests/`. KubeJS is not needed.

## Three steps

**1. Run this once**

```text
/contactquests admin setup
```

It writes six templates to `config/contactquests/quests/templates/`. Files you have changed are never overwritten.

**2. Create** `config/contactquests/quests/guild.json`:

```json
{
  "chapters": [
    {
      "key": "guild",
      "title": "Adventurers' Guild",
      "quests": [
        { "template": "send_item", "key": "guild/iron", "npc": "Guildmaster", "item": "minecraft:iron_ingot", "count": 16, "x": 0, "y": 0 },
        { "template": "red_packet", "key": "guild/bread", "npc": "Guildmaster", "item": "minecraft:bread", "blessing": "Safe travels", "x": 1.5, "y": 0, "dependencies": ["guild/iron"] }
      ]
    }
  ]
}
```

**3. Check, then import**

```text
/contactquests admin import guild check
/contactquests admin import guild
```

`check` changes nothing. Problems are listed all at once, each with its quest and setting. **A single mistake keeps everything as it was.**

Edit the file and import it again to update the quests. Players keep their progress.

## The six templates

| Name | Content | Required |
| --- | --- | --- |
| `send_item` | Mail items, get something back | `npc`, `item` |
| `send_postcard` | Mail a postcard, get an answer | `npc`, `text`, `reply` |
| `red_packet` | Mail items, get a red packet | `npc`, `item`, `blessing` |
| `choice_reward` | Mail items, choose the reward | `npc`, `item` |
| `unlock_clue` | The answer brings a clue that unlocks the next quest | `npc`, `item`, `letter`, `clue` |
| `either_or` | Two quests, only one can be done | `firstNpc`, `firstItem`, `secondNpc`, `secondItem` |

Every template needs a `key` and accepts `x`, `y` and `dependencies`. Everything else that can be changed is listed with its default under `parameters` in the template file. Without a `title`, `send_item` and `red_packet` name the quest after what goes to whom, for example “To Guildmaster: Iron Ingot ×16”.

Edit the files in `templates` to change them, or copy one under a new name to make your own.

## Writing quests in full

```json
{
  "chapters": [
    {
      "key": "guild",
      "title": { "zh_cn": "冒险者协会", "en_us": "Adventurers' Guild" },
      "icon": "minecraft:iron_sword",
      "quests": [
        {
          "key": "guild/iron",
          "title": { "zh_cn": "铁料告急", "en_us": "Out of iron" },
          "description": ["The guild has run out of iron."],
          "x": 0,
          "y": 0,
          "tasks": [{ "type": "parcel", "npc": "Guildmaster", "item": "minecraft:iron_ingot", "count": 16 }],
          "rewards": [{ "type": "red_packet", "npc": "Guildmaster", "item": "minecraft:emerald", "count": 3, "text": "Well done!" }]
        }
      ]
    }
  ]
}
```

- `key` is a name you choose, using lowercase letters, digits and `_ . / : -`. **Progress belongs to it, so never change it.**
- Settings you leave out go back to their defaults, except `tasks`, `rewards`, `x` and `y`, which stay as they are.
- All settings are listed in the [Script Reference](./Script-Reference#quest-settings). They are the same as in scripts.

## Export

```text
/contactquests admin export <chapter> [file]
```

The chapter can be a key, its file name or its 16-digit ID. `all` exports everything.

- **Back into the same pack**: updates the original quests instead of adding copies. Build one in the editor, then change many in a text editor.
- **Into another pack**: copy the file into the same folder there and import it.
- An existing file is first renamed to `.json.bak`.

Read the message after exporting. These are not in the file and have to be moved by hand:

- Shared reward tables. Tables written inside a reward are included.
- Images and quest links of a chapter.
- Quests that are referred to but not part of the export.

## Common mistakes

- **File not found**: it belongs in `config/contactquests/quests/` and ends with `.json`. You may leave out the ending in the command.
- **Changes made in the editor are gone after importing**: the file decides. Export first to keep them.
- **The JSON cannot be read**: usually a missing comma or quote. The message names the line.
