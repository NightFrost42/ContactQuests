# Your First Mail Quest

No scripts needed. With the editor of the quest book you will build one quest: **mail 8 iron ingots to the Guildmaster and get a red packet with emeralds**. It takes about ten minutes.

## 1. Turn on editing

1. Create a test world with commands enabled.
2. Open the quest book and click the pencil at the bottom right. If there is none, run `/ftbquests editing_mode`.
3. Move the mouse to the left edge of the quest book and the chapter list opens. Click the green “+”, choose **Chapter**, type any name and click the check mark.

## 2. Create the quest

**Right-click** an empty spot of the chapter and choose **Send a Parcel**. First pick the item to send: search for “iron ingot”, click it, then click **Accept**.

The settings open next. Fill in two things and leave the rest:

| Setting | Value |
| --- | --- |
| Recipient | `Guildmaster`. Click it, just type the name and press Enter. Names you used before are listed |
| Amount to send | `8` |

![Task settings](images/en/editor_task.png)

Click **Accept** at the bottom. The recipient is only a name. **You do not need an NPC in the world.**

To change it later, open the quest, right-click the iron ingot and choose **Edit**.

## 3. Add a reward

Click the new quest, click “+” under rewards and choose **Red Packet**. Pick the emerald (the search may list the block of emerald first), click **Accept**, then fill in:

| Setting | Value |
| --- | --- |
| Sender | `Guildmaster` |
| Amount | `3` |
| Blessing | `Well done!` |

## 4. Play it

1. Turn off editing.
2. Get 8 iron ingots, an envelope, a postbox and a mailbox. Sneak and right-click the mailbox with an empty hand to claim it.
3. Open the quest, click the iron ingot, click **Pack parcel**, then **Seal**.
4. Right-click the postbox and put the sealed letter in the slot on the left. “Guildmaster” is filled in for you. Click the arrow to send it.
5. When it arrives the quest is complete. Claim the reward and pick up the red packet from the mailbox.

## 5. Check for mistakes

```text
/contactquests admin validate
```

It checks the whole quest book: missing recipients, unknown items, quests that require each other, and more. Every finding says how to fix it. Click a quest name to open it.

## Next

- [Tasks and Rewards](./Tasks-and-Rewards): what every task and reward can do
- [Tags and Branches](./Tags-and-Branches): quests that appear after reading a letter, and either-or choices
- [NPC Replies](./NPC-Replies): what the Guildmaster does with the wrong items
- [Templates and Import](./Templates-and-Import): ready-made patterns, and moving quests to another pack

## Common mistakes

- **Nothing happens after sending**: the name differs from the one in the task. Case and spaces matter.
- **No reward arrives**: there is no mailbox yet. The mail log tells the reason.
- **Players do not see the quest**: turn off editing and look again.
