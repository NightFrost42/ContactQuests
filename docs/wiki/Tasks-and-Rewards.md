# Tasks and Rewards

ContactQuests adds three tasks and six rewards to FTB Quests. You find them in the type lists of the editor. Point at a setting to read what it does.

## Tasks

| Type | What the player does | Main settings |
| --- | --- | --- |
| **Send a Parcel** | Mails items to someone | Recipient, item, amount, match item data |
| **Send a Red Packet** | Puts items in a red packet and mails it | Recipient, item, amount, blessing |
| **Send a Postcard** | Writes a postcard and mails it | Recipient, style, text, number of postcards |

- **Recipient**: just a name. No NPC is needed. Spell it the same way every time.
- **Amount**: may be sent in several batches.
- **Item**: right-click the icon to accept any item with a certain item tag, such as any log.
- **Match item data**: `NONE` only looks at the kind of item. `FUZZY` needs the data you set. `STRICT` needs exactly the same data. `NONE` is right for ordinary items.
- **Blessing**: has to match exactly. **Postcard text**: the words of the player only have to contain it. Leave them empty to accept anything.
- **Style**: leave it empty to accept any style.

When several quests want the same mailed items, the quest that gains the largest share of its progress gets them first. What is left over is handled as [wrong mail](./NPC-Replies).

## Rewards

| Type | What the player gets |
| --- | --- |
| **Parcel** | The chosen items |
| **Red Packet** | Items in a red packet with a blessing |
| **Postcard** | A letter, good for stories and clues |
| **Parcel: Random from a Table** | One random entry of a reward table |
| **Parcel: Everything in a Table** | All entries of a reward table |
| **Pick a Reward (by Postcard)** | The player picks an entry and mails a postcard to get it |

Shared settings:

| Setting | Meaning |
| --- | --- |
| Sender | Written on the mail. Choice rewards are requested from this name |
| Ender style | Arrives at once |
| Hide contents from players | Shown as “Sealed parcel” until it arrives |
| Random bonus (up to) | Adds 0 to this many |
| Multiply by team size | Amount × members × “Multiplier per member” |
| Tags unlocked when the mail is opened | The team gets these tags when a player opens it. See [Tags and Branches](./Tags-and-Branches) |

![Reward settings](images/en/editor_reward.png)

- More than one stack is split into several parcels.
- Entries that cannot be mailed, such as experience or commands, are given directly. Choice rewards only accept items, parcels, red packets and postcards.
- “Multiply by team size” is not the “Team reward” of FTB Quests. The first decides **how much**, the second whether there is **one for the team or one for each player**.
- “Claim all” skips choice rewards.

### Make a choice reward

1. Create a reward table with 2 to 4 entries.
2. Add **Pick a Reward (by Postcard)**, select the table and enter the sender.
3. To describe the options better, list names under “Option names” in the same order, for example “A sharp sword” and “A sturdy shield”.

The postcard of the player is written from a template. To change its tone, edit `choice_templates.json`, see [Configuration](./Configuration#letters-for-choice-rewards).

## Placeholders

In postcards and blessings you can write:

| Write | Becomes |
| --- | --- |
| `<player_name>` | Name of the player |
| `<team_name>` | Name of the team |
| `<team_size>` | Number of members |

For example `Thank you, <player_name>.` The postcard editor has buttons for them and shows the finished card next to the text.

![Postcard editor](images/en/edit_text.png)

## Common mistakes

- **Players never get the blessing right**: it has to match exactly. A postcard is more forgiving.
- **A reward cannot be claimed**: its table is empty or the mod of the item is gone. `/contactquests admin validate` finds it.
- **Enchanted or renamed items do not count**: set the matching to `FUZZY` or `STRICT` and select an item with that data.
