# Differences between 1.21.1 and 1.20.1

Both versions have the same features and are updated together. These differences remain because FTB Quests or the game itself lacks something on 1.20.1.

## Requirements

| | 1.21.1 | 1.20.1 |
| --- | --- | --- |
| Loader | NeoForge | Forge |
| Java | 21 | 17 |
| Required mods | Contact, FTB Quests, FTB Library, FTB Teams, Kotlin for Forge | the same |
| Optional mods | KubeJS, JEI, Jade, Create 6 (tested with 6.0.10) | KubeJS, JEI, Jade, Create 6 (tested with 6.0.8) |

## Quest texts

| | 1.21.1 | 1.20.1 |
| --- | --- | --- |
| `{ zh_cn: '…', en_us: '…' }` | Every player reads their own language | The quest book stores one language: the first one, or the one named by `locale` |

## Missing on 1.20.1

| Setting | Purpose |
| --- | --- |
| `preset`, `defaultPreset` | Visual presets |
| `dependencyControlPoints`, `dependencyLineVisibility` | Adjusting single dependency lines |
| `disableRecipeMod` | Hiding quests from recipe viewers |
| `interaction` tasks | Interacting with a block or mob |
| `currency` rewards | Currency |

If you use them on 1.20.1, you get an error that names the setting. Nothing is ignored silently.

## Only on 1.20.1

| Setting | Purpose |
| --- | --- |
| `matchNbt`, `weakNbtMatch` | The older way to compare item data. `matchComponents` works on both versions |
| `nbt` of fluid tasks | Data of the fluid |

## Item data

Items with extra data are written as in the `/give` command, in scripts and in imported files. Since 1.20.5 the game uses components instead of NBT, so the versions differ:

```js
// 1.21.1
'minecraft:potion[potion_contents={potion:"minecraft:swiftness"}]'
// 1.20.1
'minecraft:potion{Potion:"minecraft:swiftness"}'
```

## Changing the recipes with a data pack

A data pack can replace the recipes of the Mail Collector, the Mail Dispatcher and the Dispatch Upgrade. The folder names differ by one letter:

| 1.21.1 | 1.20.1 |
| --- | --- |
| `data/contactquests/recipe/` | `data/contactquests/recipes/` |

The files are `mail_collector.json`, `mail_dispatcher.json` and `dispatch_upgrade.json`. The item in `result` is named by `id` on 1.21.1 and by `item` on 1.20.1.

## Moving quests from 1.20.1 to 1.21.1

Exported JSON files have the same format. Items with special data have to be rewritten as shown above. Everything else can be imported as it is. Run `import <file> check` first.
