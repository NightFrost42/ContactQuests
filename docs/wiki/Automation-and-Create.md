# Automation and Create

You do not have to mail everything your machines make by hand. The **Mail Dispatcher** wraps and sends goods for you, and the **Mail Collector** lets hoppers take goods straight out of your mailbox. Vanilla hoppers are enough. With Create 6 you can also mail its packages directly.

## The three items

| Name | Where it goes | What it does |
| --- | --- | --- |
| **Mail Collector** | Next to the **mailbox** of your team | Hoppers take the goods in your parcels and letters from it. It stores nothing itself |
| **Mail Dispatcher** | Next to any **postbox** | Wraps the goods it receives and mails them to the recipient |
| **Dispatch Upgrade** | Right-click a Mail Dispatcher with it | Chooses tasks of your team by itself, no recipient needed |

Look up the recipes in JEI.

![From left to right: postbox, Mail Dispatcher, Mail Collector, mailbox](images/en/machines.png)

A machine works for the team it is bound to:

- Place it, and it belongs to your team.
- To let someone else or a machine place it, hold it and **sneak while right-clicking** first. This stops counting once you leave that team.
- To place it against a hopper, sneak as well, or the hopper opens. The first sneaking right-click binds it, the second one places it.
- Breaking it removes the binding. What is inside a dispatcher drops if a team member breaks it by hand. If anyone else, a machine or an explosion breaks it, the goods are mailed to your mailbox.
- Only team members can open the screen. Hoppers work no matter who placed them, so keep the collector in a claimed area if you do not want others to put a hopper below it.
- A machine you placed while playing alone stops when you join a team. Right-click it, or let a teammate do it, and it belongs to the new team.

## Receiving

```
Mailbox → Mail Collector → hopper → chest
```

Put the hopper below the collector. A hopper below the mailbox itself does nothing.

Goods leave the mailbox only when a hopper takes them, and only as many as it takes. An empty parcel disappears. Without a hopper your mail stays as it is, and you can still take it yourself. Right-click the collector to see the goods. You cannot take them from that screen.

Postcards, red packets, reward choices and letters with a new clue stay in the mailbox until you open them yourself. If they fill the mailbox, further rewards wait on the way and are not lost. Take a few out and the rest arrives.

## Sending

```
Chest → hopper → Mail Dispatcher (next to a postbox)
```

1. Right-click the dispatcher and click the top line to choose a recipient. You can type a name that is not listed.
2. Add envelopes or wrapping paper. Hoppers can deliver them too.
3. Deliver the goods. The dispatcher only accepts what the tasks still need, the rest stays in the hopper.

| When it sends | How much |
| --- | --- |
| Everything a task needs is here | Right away |
| All four slots are used and nothing new came in for a second | Whatever is there |
| It receives a redstone signal | Whatever is there |

| Wrapping | Used for |
| --- | --- |
| Envelope | Goods in a single slot |
| Wrapping paper | Goods in two to four slots |
| Ender wrapping paper | When the other two are missing. Arrives at once |

Parcels, letters, red packets and postcards that are ready but were never sent go into the slot on the right. They are mailed to the chosen recipient without using more wrapping. Travel time, quest progress and wrong mail work exactly as if you had sent it by hand. The machines keep working while the whole team is offline.

## Dispatch Upgrade

With the upgrade, the dispatcher looks at the tasks your team can do and mails goods to whoever needs them. It also gets 12 slots for goods instead of 4.

![A Mail Dispatcher with the upgrade](images/en/dispatcher.png)

| Order | Meaning |
| --- | --- |
| Book order | Tasks that come first in the quest book |
| Nearly done | The task that needs the least |
| Take turns | Every shipment goes to the next task |
| Pinned only | Only tasks a member pinned by hand in the quest book. It waits if there are none |

Click the button for the next order, right-click for the previous one.

- With **Whole tasks** on, a task is mailed only after everything it needs is here, even if a redstone signal arrives. A task that is larger than one parcel is mailed parcel by parcel.
- Tasks where you can only take one side are skipped until you choose. Mail for AI NPCs is also left to you. The screen says how many were skipped.
- With the upgrade, the chosen recipient is only used for sealed mail.

## Together with Create

You need Create 6. Use the name of the NPC as the address of the package. Upper and lower case do not matter.

```
Storage → Packager (with the name of the NPC on a sign next to it) → belt or Frogport → Mail Dispatcher
```

- A Create package holds 9 slots, a Contact parcel only 4. The dispatcher splits it into several parcels, and each one uses its own wrapping.
- Without enough wrapping, the whole package waits. It never sends half of it.
- If anything inside is needed, the whole package is sent and the rest counts as wrong mail. If nothing is needed, it stays in the dispatcher.
- A package without an address goes to the chosen recipient. With a Dispatch Upgrade it is opened and shared among the tasks.

Goods you receive can travel on as well:

```
Mailbox → Mail Collector → funnel → belt
Mailbox → Mail Collector → Packager → Frogport → the other end of your base
```

## When a machine stops

Right-click it. The top of the screen says what it is waiting for. With Jade, looking at it is enough.

| You see | What to do |
| --- | --- |
| No postbox / no mailbox next to it | They must touch, above, below or on a side. Diagonal does not count |
| The mailbox does not belong to this team | Bind the mailbox to your team with a binding card first |
| More wrapping needed | Add envelopes or wrapping paper |
| Does not need this right now | The task is done, locked or past its deadline, or enough is already on the way. Take the goods out |
| Skipped tasks where you can only take one side | Mail one parcel by hand to choose a side. After that it works by itself |
| Its binding is no longer valid | The player who bound it or a teammate right-clicks it to bind it to their current team |

Servers can turn both machines off, or let the dispatcher work without wrapping. See [Configuration](./Configuration).
