# Tags and Branches

Two ways to control when a quest appears:

- **Tags**: a quest shows up or opens after a certain letter was read. Good for clues and stories.
- **Mutual exclusion**: finishing one quest locks the other. Good for either-or choices.

Both are settings of a quest and work together with the dependencies of FTB Quests.

## Unlock a quest with a letter

Example: the mayor mentions an abandoned mine, and the mine quest appears once the letter was read.

1. Add a **Postcard** reward to the first quest. Under “Tags unlocked when the mail is opened” choose “New tag…” and enter `Rumour of the mine`.
2. Open the settings of the mine quest and look under **ContactQuests Tags**:
   - Required tags: `Rumour of the mine`
   - Hide while tags are missing: on

The team gets the tag **when a player opens the letter**. A letter in the mailbox does not count.

| Setting | Meaning |
| --- | --- |
| Required tags | One or more |
| Tag requirement | All of them, or any one |
| Hide while tags are missing | When off, the quest is visible but locked, and says that a clue is missing |

### Naming tags

Players see tag names, so write them like clues:

- Words, such as `Rumour of the mine`, are shown as they are.
- Internal names, such as `mine_rumor`, only show “You found a new clue”.
- To name an internal tag in every language, add it to a language file of a resource pack:

```json
{ "contactquests.tag.mine_rumor": "Rumour of the mine" }
```

> A single English word such as `rumour` also counts as an internal name. Use several words, or a language file.

## Either-or

Example: the player gives the grain to the mayor or sells it to a stranger, but not both.

1. Create both quests.
2. Open the mayor quest. Under **ContactQuests Branches**, add the stranger quest to “Exclusive with”.
3. Do the same in the stranger quest. **Fill in both sides**, otherwise only one of them locks.

| Setting | Meaning |
| --- | --- |
| Exclusive with | Completing them locks this quest |
| Lock when | After any of them, all of them, or a number of them |
| Number completed to lock | Only for “A set number are completed” |
| Hide once locked | The path not taken disappears |

Together these make a branching story: two exclusive quests whose letters carry different tags, followed by quests that need one of the tags. “Story branch” in the [Seven Examples](./Seven-Examples) shows it.

> To let players choose between rewards only, use a [choice reward](./Tasks-and-Rewards#make-a-choice-reward).

## Common mistakes

- **The quest never appears**: the tag comes from a later quest, or is spelled differently. `/contactquests admin validate` finds it.
- **Completing the dependency locks the quest**: the exclusive quest is also a dependency.
- **Testing**: `/contactquests admin tags add <player> <tag>` gives a tag.
