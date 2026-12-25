# Seven Examples

After `/contactquests admin setup` they are in `kubejs/contactquests/`.

**They all work the same way**: copy the file to `kubejs/server_scripts/`, change the lines under “Settings” at the top, and run `/reload`.

| File | What it does | What it teaches |
| --- | --- | --- |
| `adventurer_guild.js` | Turns a table into a chapter of jobs | Creating quests in a loop |
| `daily_orders.js` | New orders every day of the world. For the way without scripts see [Rotating Orders](./Rotating-Orders) | Changing and removing quests over time |
| `random_commissions.js` | A postcard to the notice board brings a job only your team can see | Receiving and answering mail |
| `story_branch.js` | Two paths with different letters | Mutual exclusion and tags |
| `faction_reputation.js` | Gifts raise reputation, which unlocks quests | Storing numbers in the world |
| `dynamic_trader.js` | Repeatable trades with changing prices | Repeatable quests, changing only the current world |
| `ai_npc_commission.js` | An AI character hands out jobs | Connecting an AI, see [AI NPCs](./AI-NPC) |

## Adventurers' guild

Edit `GUILD_JOBS`. Every line is one job:

```js
{ key: 'iron', title: { zh_cn: '铁料告急', en_us: 'Out of iron' }, item: 'minecraft:iron_ingot', count: 16, pay: 3 }
```

Progress belongs to `key`, so do not change it later. After all jobs a letter arrives with the tag `协会正式成员`. Other quests can ask for it with `requiredTags`.

## Daily orders

Edit `DAILY_ORDERS` (possible orders) and `DAILY_AMOUNT` (orders per day). The keys contain the day, so progress starts over. Old orders are removed, which is why the pay is mailed automatically.

## Random commissions

Edit `COMMISSIONS`. `BOARD` is the name players write to. Names no quest uses have to be registered with `ContactQuests.setNpcConfig`, otherwise the postbox does not know them. The example does this.

## Story branch

Both quests name each other in `mutex`, so finishing one locks the other. Their letters carry different tags, and each following quest needs one of them. Players see tag names, so write them like clues.

## Faction reputation

Edit `FACTION_GIFTS` (value of each gift) and `FACTION_RANKS` (tag for each rank). Reputation is stored in `server.persistentData` for each team and belongs to the world.

## Dynamic trader

Edit `TRADER_GOODS` and `TRADER_MINUTES`. Prices change with `editParcelRewardSaved`, which **only affects the current world** and never the quest files of the pack.

## AI NPC commission

Follow the instructions at the top of the file to fill in `npc_llm.json`.

## Common mistakes

- **Changes in `kubejs/contactquests/` do nothing**: scripts there do not run. Copy them to `server_scripts`.
- **The examples are old after an update**: run `/contactquests admin setup` again. Files you changed are kept and listed.
