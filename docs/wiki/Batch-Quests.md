# Batch Quests

```js
ContactEvents.quests(b => {
  b.chapter('guild', { title: "Adventurers' Guild" })
  for (let i = 1; i <= 30; i++) {
    b.quest('guild', `guild/job_${i}`, {
      title: `Job ${i}`,
      x: (i - 1) % 10,
      y: Math.floor((i - 1) / 10),
      dependencies: i > 1 ? [`guild/job_${i - 1}`] : [],
      tasks: [{ type: 'parcel', npc: 'Guildmaster', item: 'minecraft:iron_ingot', count: i * 4 }],
      rewards: [{ type: 'red_packet', npc: 'Guildmaster', item: 'minecraft:emerald', count: 2 }]
    })
  }
})
```

## Rules

- **Missing quests are created, existing ones are changed to match.** If nothing differs, nothing happens, so running it again is harmless.
- **Settings you leave out go back to their defaults**, except `tasks`, `rewards`, `x` and `y`, which stay as they are.
- **All or nothing.** One mistake undoes everything and lists all problems.
- You can refer to quests that are defined later.
- `ContactEvents.quests` in several files counts as one batch.

## When it runs

| Call | For |
| --- | --- |
| `ContactEvents.quests(b => …)` | Permanent quests. Runs when the world loads and on `/reload` |
| `ContactQuests.batch(server, b => …)` | Changes while playing, such as new orders every day |
| `ContactQuests.check(server, b => …)` | Checks only |

```js
ServerEvents.tick(event => {
  if (event.server.tickCount % 24000 != 0) return
  const result = ContactQuests.batch(event.server, b => {
    b.quest('guild', 'guild/today', { title: 'Job of the day', tasks: [{ type: 'parcel', npc: 'Guildmaster', item: 'minecraft:coal', count: 16 }] })
  })
  console.info(String(result))
})
```

`batch` throws an error that contains every problem. `check` does not; read `result.ok` and `result.errors`.

## Keys for tasks and rewards

Tasks and rewards are numbered by position. If the list may change, give each one a `key` so progress stays with the right one:

```js
tasks: [
  { type: 'parcel', key: 'guild/iron/first', npc: 'Guildmaster', item: 'minecraft:iron_ingot', count: 16 },
  { type: 'postcard', key: 'guild/iron/letter', npc: 'Guildmaster', text: 'It is on the way' }
]
```

## Templates

```js
b.template('either_or', {
  chapter: 'guild', key: 'guild/choice',
  firstNpc: 'Mayor', firstItem: 'minecraft:bread',
  secondNpc: 'Stranger', secondItem: 'minecraft:bread'
})
```

It returns the keys of the new quests. Names and parameters are listed in [Templates and Import](./Templates-and-Import#the-six-templates).

## Removing

```js
b.remove('guild/job_30')
```

This works for quests, chapters, tasks and rewards. Deleting code from a script does **not** delete its quests. Use `b.remove`.

## What cannot be undone

A failed batch restores quests, texts and changes saved in the world. **Mail you sent and tags you changed inside the batch stay**, so do that outside.

## How players get the changes

After a small change only the changed parts are sent, and the quest players are reading stays open. After a large one the whole quest book is sent. You do not have to do anything.

Use the functions on these pages. If you change the Java objects of FTB Quests directly, players only see it after the next full update. Call `ContactQuests.refreshQuests()` in that case.

## Common mistakes

- **I changed the amount and nothing happened**: `createQuest` returns an existing quest without changing it. Use `b.quest`.
- **Progress moved to the wrong task**: add `key` to tasks and rewards.
- **`editXxxSaved` fails inside a batch**: it only changes the current world. Call it outside.
