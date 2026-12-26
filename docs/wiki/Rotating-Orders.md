# Rotating Orders

Quests that change by themselves: daily orders, weekly jobs, limited offers. All it takes is one JSON file, **no scripts and no KubeJS**.

## Three steps

**1. Run this once**

```text
/contactquests admin setup
```

It writes an example with comments: `config/contactquests/orders/daily_orders.json`.

**2. Open that file**, change `"enabled": false` to `"enabled": true`, and put in your own items and recipient.

**3. Run `/reload` in game.** The quest book gets a chapter called “Daily orders” with three orders that change at sunrise.

## A complete example

Every file in `config/contactquests/orders/` is one group of orders. Add as many files as you like.

```json
{
  "chapter": "village_orders",
  "title": { "zh_cn": "村里的委托", "en_us": "Village orders" },
  "icon": "minecraft:clock",
  "hours": 24,
  "amount": 3,
  "pick": "random",
  "common": { "template": "send_item", "npc": "Shopkeeper", "rewardItem": "minecraft:emerald" },
  "orders": [
    { "item": "minecraft:wheat", "count": 32, "rewardCount": 2, "weight": 3 },
    { "item": "minecraft:cod", "count": 16, "rewardCount": 3 },
    { "item": "minecraft:coal", "count": 48, "rewardCount": 4 },
    { "template": "red_packet", "npc": "Old Hunter", "item": "minecraft:bread", "blessing": "Safe travels" },
    {
      "title": "Pies for the town",
      "tasks": [{ "type": "parcel", "npc": "Shopkeeper", "item": "minecraft:pumpkin_pie", "count": 8 }],
      "rewards": [{ "type": "parcel", "npc": "Shopkeeper", "item": "minecraft:diamond" }]
    }
  ]
}
```

## Settings

| Setting | If left out | Meaning |
| --- | --- | --- |
| `days` or `hours` | One is required | How often the orders change. `"days": 1` is every sunrise in the game. `"hours": 24` is every real midnight and `168` every Monday at midnight, in the time zone of the server |
| `orders` | Required | All possible orders, see the next section |
| `amount` | `1` | How many are shown at a time |
| `pick` | `"random"` | `"random"` draws them, avoiding the previous ones; `"in_order"` goes down the list |
| `common` | Nothing | Parameters shared by all orders that use a template. An order can overwrite them |
| `chapter` | Named for you | Key or 16-digit ID of the chapter. It is created if it does not exist |
| `title`, `icon` | File name, none | For a chapter that is created. An existing chapter keeps its own |
| `x`, `y` | The next free place | Position of the first order. The others follow to the right |
| `enabled` | `true` | `false` turns the group off |

## Writing orders

There are two ways, and one file can use both:

- **With a template**: write `template` and its parameters. Most orders differ only in item and amount, so put the template and the recipient in `common` and each order fits on one line. See [Templates and Import](./Templates-and-Import).
- **As a complete quest**: write `tasks` and `rewards` as in [a quest file](./Script-Reference#quest-settings). `common` is then ignored.

Also good to know:

- `weight` is the chance to be drawn, 1 if left out. An order with 3 shows up three times as often as one with 1.
- Each batch gets fresh keys for orders, tasks and rewards. Fixed `key` values in `tasks` or `rewards` are ignored so the next batch can open while older orders still have mail in transit.
- Rewards are **mailed automatically** when an order is complete. Write `"auto": "disabled"` in a reward to let players claim it. Choice rewards are always picked by the player.

## What happens when orders change

- **Mail sent before the deadline counts.** While it is on its way the old order stays, but takes no new mail. It is completed on arrival, the reward is mailed, and only then the order disappears.
- **Unfinished orders send everything back.** Once the deadline has passed and all mail has arrived, the items sent for an incomplete order go back to the mailbox of the team. A team without a mailbox gets them after it binds one. Players who sent nothing no longer see the old order.
- **Members who were away keep their rewards.** An old order stays for up to 14 more days and then leaves the quest book, but the server remembers who has not claimed what. When that player comes back, automatic rewards are mailed as usual, and for the others the old order appears again until they are claimed.
- Only mailed items come back. If an order also contains an item task of FTB Quests itself, items submitted there are not returned.
- **Players see how much time is left** in the quest book, on the mailing slip and on the task icon.
- After a restart the orders are still the same. After several days offline they change only once.
- With in-game days, sleeping through the night counts as a day; turning the clock back with `/time set` does not.

## Look at orders, or change them now

```text
/contactquests admin orders
/contactquests admin orders refresh <group>
```

The first lists the current orders of every group and when they change. The second replaces a group at once. The name of a group is its file name, and the next change still happens on time.

## Changes and mistakes in a file

- Run `/reload` after a change. Orders on display stay as they are, **the new content is used from the next change on**. Use `refresh` to see it at once.
- If a file has mistakes, its last working version keeps rotating. `/contactquests admin validate` lists all mistakes at once and says which order they are in.
- Delete the file or write `"enabled": false` to stop. Orders on display are closed in the same way as above.
- Do not edit these orders in the quest book editor. They go back to what the file says.

To decide yourself which orders appear, for example by reputation, use a script. See [Seven Examples](./Seven-Examples).
