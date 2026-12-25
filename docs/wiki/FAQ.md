# FAQ

Look for what you see.

## Sending

**I sent the mail and nothing happened**

1. Look at the mail log. “On the way” means it has not arrived yet.
2. The recipient has to match the quest exactly. If you open the postbox after packing, it is filled in for you.
3. The quest has to be unlocked. Mail sent before that does not count.

**The postbox does not know the recipient**

No quest uses that name. Pack authors can register names, see [Script Reference](./Script-Reference#mail-received).

**I sent too much**

The rest is handled as [wrong mail](./NPC-Replies), and returned by default.

**My red packet is never right**

If it needs a blessing, the text has to match exactly. Use the button in the quest to fill it in.

## Receiving

**I claimed a reward and nothing arrived**

1. The mail log says whether it is on the way, the mailbox is full, or there is no mailbox.
2. Playing alone: place a Contact mailbox, then sneak and right-click it with an empty hand.
3. In a team: hold a binding card and **sneak while right-clicking** the mailbox.

**There is no sound**

Turn on “New mail sound” in the settings of the mod and check the master volume.

**I picked a reward and nothing changed**

Mail the postcard you got. The reward is sent when it arrives.

## Making quests

**My script changes nothing**

1. It belongs in `kubejs/server_scripts/`.
2. Read `logs/kubejs/server.log`. One mistake keeps the whole batch from taking effect.
3. Do you use `createQuest`? It never changes existing quests. Use [`b.quest`](./Batch-Quests).
4. Does the log say `redeclaration of const`? All script files share their names, so two files cannot both contain `const NPC = …`. Rename one of them.

**Changes made in the editor are undone**

The quest is defined in a script, and the script decides. Change the script, or remove the quest from it.

**A tag is shown as “You found a new clue”**

It uses an internal name such as `guild_member`. Write it as words, or [name it](./Tags-and-Branches#naming-tags).

**Rewards have a different amount**

Check “Random bonus” and “Multiply by team size”.

**How do I find mistakes?**

Run `/contactquests admin validate`.

## Updating

**What do I have to do?**

Nothing. Progress, mail and mailboxes are kept, and old scripts still work. A backup is always a good idea.

**Do server and players need the same version?**

Yes, please use the same one.
