# Your First Script

Scripts are best for many quests, quests that change often, or quests that change on their own. This page builds one working quest from scratch.

You need [KubeJS](https://modrinth.com/mod/kubejs).

## 1. Prepare

Run this once in a world:

```text
/contactquests admin setup
```

It puts seven examples and the type declarations into `kubejs/contactquests/`. Scripts in that folder never run, so they are safe to read.

## 2. Write the script

Create `kubejs/server_scripts/my_quests.js`:

```js
/// <reference path="../contactquests/contactquests.d.ts" />

ContactEvents.quests(b => {
  b.chapter('my_story', { title: 'My Story', icon: 'minecraft:writable_book' })

  b.quest('my_story', 'my_story/first', {
    title: 'Bread for Old John',
    description: ['Old John lives behind the hill and has not been out for days.', 'Mail him some bread.'],
    x: 0,
    y: 0,
    tasks: [{ type: 'parcel', npc: 'Old John', item: 'minecraft:bread', count: 8 }],
    rewards: [{ type: 'postcard', npc: 'Old John', text: 'Thank you for the bread!\nVisit me when the snow melts.' }]
  })
})
```

## 3. Load it

Run `/reload` and open the quest book. “My Story” is on the left.

After changing the script, run `/reload` again. The quest changes and progress is kept.

## Line by line

| Code | Meaning |
| --- | --- |
| `/// <reference …>` | Gives you completion in VS Code and marks wrong settings. The script also works without it. Completion keeps working next to ProbeJS |
| `ContactEvents.quests(b => { … })` | Defines quests. Runs when the world loads and on `/reload` |
| `b.chapter(key, settings)` | A chapter |
| `b.quest(chapter, key, settings)` | A quest |
| `x`, `y` | Position in the chapter, growing right and down. Placed automatically when left out |
| `npc` | Recipient or sender. Only a name |

A **key** (`my_story/first`) is a permanent name you give a quest, using lowercase letters, digits and `_ . / : -`. Progress belongs to the key, so **never change it**. Title, items and amounts can change at any time.

## When something is wrong

One mistake keeps **the whole batch** from taking effect, and the quest book stays as it was. `logs/kubejs/server.log` lists every problem:

```text
quest 'my_story/first' > task 1 > item: Unknown item 'minecraft:braed'; did you mean 'minecraft:bread'?
```

The first task of `my_story/first` has a wrong `item`, and you probably meant `minecraft:bread`.

## Next

- [Batch Quests](./Batch-Quests): dozens of quests at once, templates, removing
- [Seven Examples](./Seven-Examples): daily orders, branching stories, reputation. Copy one and change a few lines
- [Script Reference](./Script-Reference): everything you can write

## Common mistakes

- **Nothing changes**: the file belongs in `server_scripts`, not in `startup_scripts` or `kubejs/contactquests`.
- **Changes made in the editor are undone on reload**: quests defined in a script follow the script. Do not define quests you want to edit in the game.
- **A quest title turns red in edit mode**: FTB Quests points out that the title has no translation for your language. It does no harm. To get rid of it, write `title: { en_us: 'Bread for Old John', zh_cn: '给老约翰送面包' }`.
- **An error about `const`**: the script engine does not allow `const` inside `for` loops. Use `let`.
