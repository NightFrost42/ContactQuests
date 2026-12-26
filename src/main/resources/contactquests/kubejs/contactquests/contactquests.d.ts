// ContactQuests 脚本的类型声明，对应 Minecraft 1.20.1。
// Type declarations for ContactQuests scripts on Minecraft 1.20.1.
//
// 用 VS Code 写脚本时，它提供自动补全和说明。在脚本第一行写上：
// With this file VS Code completes and explains everything below. Put this on the first line of a script:
//
//   /// <reference path="../contactquests/contactquests.d.ts" />
//
// 这个文件由 /contactquests admin setup 写出，更新模组后再执行一次即可更新。游戏不会读取它。
// It is written by /contactquests admin setup; run that again after updating the mod. The game never reads it.

/** 类型的名字，只在编辑器里有用，不能当作值使用。 / Names of types. They only exist in the editor, not in the game. */
declare namespace ContactQuestsTypes {
  // ---------- 基本写法 / Basics ----------

  /**
   * 固定的键名，例如 `guild/job_1`，由你自己取。只能用小写字母、数字和 `_ . / : -`。
   * 玩家的进度跟着键名走，所以取好后不要再改。FTB Quests 显示的 16 位 ID 也可以写在这里。
   *
   * A name you choose, such as `guild/job_1`. Use lowercase letters, digits and `_ . / : -`.
   * Progress belongs to the key, so never change it. The 16-digit IDs of FTB Quests work as well.
   */
  type Key = string

  /**
   * 物品：物品 ID、`'16x minecraft:apple'`、和 `/give` 命令一样的写法，或 `Item.of(...)`。
   * An item ID, `'16x minecraft:apple'`, an item as in the `/give` command, or `Item.of(...)`.
   */
  type ItemValue = string | object

  /** 语言代码，例如 `zh_cn`、`en_us`。 / A language code such as `zh_cn` or `en_us`. */
  type Locale = 'zh_cn' | 'en_us' | (string & {})

  /**
   * 按语言分开写。这个版本的 FTB Quests 只能存一种语言，所以只使用写在最前面的一种，或者 `locale` 指定的那种。
   * One entry for each language. FTB Quests can only store one language on this version, so the first entry is
   * used, or the one named by `locale`.
   */
  interface ByLocale<T> {
    zh_cn?: T
    en_us?: T
    [locale: string]: T | undefined
  }

  /** 一句话，或者按语言分开写：`{ zh_cn: '你好', en_us: 'Hello' }`。 / Plain text, or one text for each language. */
  type Text = string | ByLocale<string>

  /** 一行或多行文字，也可以按语言分开写。 / One or more lines, or one entry for each language. */
  type Lines = string | string[] | ByLocale<string | string[]>

  /** `true`、`false`，或者 `'DEFAULT'`：按章节或整本任务书的设置。 / `'DEFAULT'` follows the chapter or the quest book. */
  type OrDefault = boolean | 'DEFAULT' | 'TRUE' | 'FALSE'

  /** 任务图标的形状。 / Shape of a quest. */
  type Shape = 'default' | 'circle' | 'square' | 'rsquare' | 'diamond' | 'pentagon' | 'hexagon' | 'octagon' | 'heart' | 'gear' | 'none' | (string & {})

  /** 任务的推进方式。 / How quests progress. */
  type ProgressionMode = 'default' | 'linear' | 'flexible'

  // ---------- 章节和任务 / Chapters and quests ----------

  /** 章节的设置。 / Settings of a chapter. */
  interface ChapterSettings {
    /** 标题。 / Title. */
    title?: Text
    /** 标题下面的小字。 / Text under the title. */
    subtitle?: Lines
    /** 按语言分开写的文字使用哪一种，不写就用最前面的。 / Which language to use, the first one when left out. */
    locale?: Locale
    icon?: ItemValue
    /** FTB Quests 的任务标签，和玩家的线索标签无关。 / Tags of FTB Quests, unrelated to the tags players unlock. */
    tags?: string[]
    /** 给其他模组使用的 ID。 / ID for other mods. */
    customId?: string
    /** 章节里任务的默认形状。 / Default shape of quests in this chapter. */
    defaultQuestShape?: Shape
    /** 默认大小，0.0625 到 8。 / Default size, 0.0625 to 8. */
    defaultQuestSize?: number
    /** 任务窗口的默认最小宽度，0 到 3000。 / Default minimum width of the quest window, 0 to 3000. */
    defaultMinWidth?: number
    progressionMode?: ProgressionMode
    /** 提交物品时是否收走。 / Whether submitted items are taken. */
    consumeItems?: OrDefault
    /** 打开章节时对准的任务，必须在本章里。 / Quest to centre on, which must be in this chapter. */
    autofocusId?: Key
    /** 完成时不弹提示。 / No popup on completion. */
    disableToast?: boolean
    /** 玩家看不到这一章。 / Players never see this chapter. */
    alwaysInvisible?: boolean
    /** 默认不画前置连线。 / Hide dependency lines by default. */
    defaultHideDependencyLines?: boolean
    /** 能开始之前不显示任务内容。 / Hide quest details until the quest can be started. */
    hideQuestDetailsUntilStartable?: boolean
    /** 前置完成前隐藏任务。 / Hide quests until their dependencies are complete. */
    hideQuestUntilDepsComplete?: boolean
    /** 前置出现前隐藏任务。 / Hide quests until their dependencies are visible. */
    hideQuestUntilDepsVisible?: boolean
    /** 完成前不显示说明文字。 / Hide the description until completion. */
    hideTextUntilComplete?: boolean
    /** 任务默认可以重复做。 / Quests can be repeated by default. */
    defaultRepeatable?: boolean
    /** 子任务要按顺序完成。 / Tasks must be done in order. */
    requireSequentialTasks?: boolean
  }

  /** 任务的设置，不含子任务和奖励。 / Settings of a quest without its tasks and rewards. */
  interface QuestSettings {
    /** 标题。 / Title. */
    title?: Text
    /** 标题下面的小字。 / Text under the title. */
    subtitle?: Text
    /** 说明，每行一个元素。 / Description, one element for each line. */
    description?: Lines
    /** 按语言分开写的文字使用哪一种，不写就用最前面的。 / Which language to use, the first one when left out. */
    locale?: Locale
    icon?: ItemValue
    /** FTB Quests 的任务标签，和玩家的线索标签无关。 / Tags of FTB Quests, unrelated to the tags players unlock. */
    tags?: string[]
    /** 给其他模组使用的 ID。 / ID for other mods. */
    customId?: string
    /** 在章节里的位置，向右为正。不写时自动排在后面。 / Position, growing to the right. Placed automatically when left out. */
    x?: number
    /** 在章节里的位置，向下为正。 / Position, growing downwards. */
    y?: number
    shape?: Shape
    /** 大小，0 到 8，0 表示用章节的默认值。 / Size from 0 to 8, where 0 uses the default of the chapter. */
    size?: number
    /** 图标大小，0.1 到 2。 / Icon size, 0.1 to 2. */
    iconScale?: number
    /** 点击后打开的指南书页面。 / Guidebook page to open. */
    guidePage?: string

    /** 前置：要先完成的任务。可以写排在后面的任务。 / Quests to finish first. Quests defined later work too. */
    dependencies?: Key[]
    /** 前置要全部完成，还是一个就够，或者只要开始。 / Whether all, one, or only started dependencies are needed. */
    dependencyRequirement?: 'all_completed' | 'one_completed' | 'all_started' | 'one_started'
    /** 至少完成几个前置，0 表示全部。 / How many dependencies are needed, where 0 means all. */
    minRequiredDependencies?: number

    /** 队伍要先解锁这些线索标签。 / Tags the team must have unlocked. */
    requiredTags?: string[]
    /** 有一个标签就行，还是要全部。 / Whether one tag is enough. */
    tagMode?: 'ANY' | 'ALL'
    /** 没有标签时隐藏。 / Hidden without the tags. */
    hideWithoutTags?: boolean
    /** 互斥：这些任务完成后，本任务就锁住。 / Finishing these locks this quest. */
    mutex?: Key[]
    /** 完成几个互斥任务才锁住。 / How many of them it takes. */
    mutexMode?: 'ANY' | 'ALL' | 'NUMBER'
    /** `mutexMode` 为 `'NUMBER'` 时的个数。 / The number for `mutexMode: 'NUMBER'`. */
    mutexCount?: number
    /** 锁住时隐藏。 / Hidden while locked. */
    hideIfLocked?: boolean

    /** 可以重复做。 / Can be repeated. */
    canRepeat?: OrDefault
    /** 重复做之前要等多少秒。 / Seconds to wait before repeating. */
    repeatCooldown?: number
    /** 不计入章节的完成度。 / Not needed to complete the chapter. */
    optional?: boolean
    progressionMode?: ProgressionMode
    /** 子任务要按顺序完成。 / Tasks must be done in order. */
    requireSequentialTasks?: OrDefault
    /** 最多允许完成几个后续任务，0 表示不限。 / How many follow-up quests may be completed, where 0 means any number. */
    maxCompletableDependents?: number
    /** 这个任务的奖励不受“禁止领奖”影响。 / Rewards can be claimed even while rewards are blocked. */
    ignoreRewardBlocking?: boolean

    /** 玩家看不到，完成后才出现。 / Invisible until completed. */
    invisible?: boolean
    /** 隐藏的任务完成几个子任务后出现。 / Number of finished tasks that reveal an invisible quest. */
    invisibleUntilTasks?: number
    /** 前置出现前隐藏。 / Hidden until its dependencies are visible. */
    hideUntilDepsVisible?: OrDefault
    /** 前置完成前隐藏。 / Hidden until its dependencies are complete. */
    hideUntilDepsComplete?: OrDefault
    /** 能开始之前不显示内容。 / Hide the details until the quest can be started. */
    hideDetailsUntilStartable?: OrDefault
    /** 完成前不显示说明文字。 / Hide the description until completion. */
    hideTextUntilComplete?: OrDefault
    /** 不画通向前置的连线。 / Hide the lines to its dependencies. */
    hideDependencyLines?: OrDefault
    /** 不画通向后续任务的连线。 / Hide the lines to quests that depend on it. */
    hideDependentLines?: boolean
    /** 不显示小锁图标。 / Hide the lock icon. */
    hideLockIcon?: boolean
    /** 任务窗口的最小宽度，0 到 3000。 / Minimum width of the quest window, 0 to 3000. */
    minWidth?: number
    /** 完成时不弹提示。 / No popup on completion. */
    disableToast?: boolean
  }

  /** 一个完整的任务。 / A complete quest. */
  interface QuestDefinition extends QuestSettings {
    /** 要做的事。不写时保留原来的。 / What to do. Left as it is when not written. */
    tasks?: Task[]
    /** 奖励。不写时保留原来的。 / The rewards. Left as they are when not written. */
    rewards?: Reward[]
  }

  // ---------- 子任务 / Tasks ----------

  /** 子任务和奖励都有的设置。 / Settings shared by tasks and rewards. */
  interface Entry {
    /**
     * 单独的键名。以后可能增减或调换顺序时建议写上，不写就按所在的位置编号。
     * Its own key. Recommended if the list may change later; otherwise its position counts.
     */
    key?: Key
    /** 标题，不写时自动生成。 / Title, generated when left out. */
    title?: Text
    /** 按语言分开写的标题使用哪一种，不写就用最前面的。 / Which language to use, the first one when left out. */
    locale?: Locale
    icon?: ItemValue
    /** FTB Quests 的任务标签。 / Tags of FTB Quests. */
    tags?: string[]
    /** 给其他模组使用的 ID。 / ID for other mods. */
    customId?: string
  }

  interface TaskEntry extends Entry {
    /** 不做也能完成任务。 / The quest can be completed without it. */
    optionalTask?: boolean
    /** 完成时不弹提示。 / No popup on completion. */
    disableToast?: boolean
  }

  /** 要用 Contact 邮筒寄出的子任务。 / Tasks that are mailed through a Contact postbox. */
  interface MailTask extends TaskEntry {
    /** 收件人的名字，玩家要照着写。 / Name of the recipient, which players write on the mail. */
    npc?: string
    /** 要寄多少，默认 1。 / How many to mail, 1 by default. */
    count?: number
  }

  /** 物品怎样才算符合要求。 / Which items are accepted. */
  interface ItemMatching {
    /** 是否比较 NBT。 / Whether NBT is compared. */
    matchNbt?: OrDefault
    /** 比较 NBT 时，包含指定的内容即可。 / With NBT, only the given part has to match. */
    weakNbtMatch?: boolean
    /**
     * 上面两项的另一种写法，与 1.21.1 相同。
     * `'none'` 只看物品种类，`'fuzzy'` 包含指定的数据即可，`'strict'` 必须完全相同。
     * Another way to write the two settings above, the same as on 1.21.1.
     * `'none'` only looks at the kind of item, `'fuzzy'` needs the given data, `'strict'` needs exactly the same data.
     */
    matchComponents?: 'none' | 'fuzzy' | 'strict'
  }

  /** 寄物品。 / Mail items. */
  interface ParcelTask extends MailTask, ItemMatching {
    item?: ItemValue
  }

  /** 寄红包。 / Mail a red packet. */
  interface RedPacketTask extends MailTask, ItemMatching {
    /** 红包里要装的物品。 / The item inside the red packet. */
    item?: ItemValue
    /** 要写的祝福语，不写则不限。 / The blessing to write. Anything goes when left out. */
    text?: string
  }

  /** 寄明信片。 / Mail a postcard. */
  interface PostcardTask extends MailTask {
    /** 要写的内容，不写则不限。 / The words to write. Anything goes when left out. */
    text?: string
    /** 明信片样式，例如 `contact:default`，不写则不限。 / Postcard style such as `contact:default`. Any style when left out. */
    style?: string
  }

  /** 持有或上交物品。 / Have or submit items. */
  interface ItemTask extends TaskEntry, ItemMatching {
    item?: ItemValue
    count?: number
    /** 是否收走物品。 / Whether the items are taken. */
    consumeItems?: OrDefault
    /** 只认合成得到的。 / Only crafted items count. */
    onlyFromCrafting?: OrDefault
    /** 只能在任务屏幕方块上提交。 / Only accepted by a task screen block. */
    taskScreenOnly?: boolean
  }

  /** 玩家自己打勾。 / A box the player ticks. */
  interface CheckmarkTask extends TaskEntry {}

  /** 由其他脚本完成。 / Completed by other scripts. */
  interface CustomTask extends TaskEntry {}

  /** 上交经验。 / Submit experience. */
  interface XpTask extends TaskEntry {
    value?: number
    /** `true` 按经验点，`false` 按等级。 / `true` for points, `false` for levels. */
    points?: boolean
  }

  /** 前往某个维度。 / Visit a dimension. */
  interface DimensionTask extends TaskEntry {
    /** 例如 `minecraft:the_nether`。 / For example `minecraft:the_nether`. */
    dimension?: string
  }

  /** 统计数据达到数值。 / Reach a statistic. */
  interface StatTask extends TaskEntry {
    /** 例如 `minecraft:mob_kills`。 / For example `minecraft:mob_kills`. */
    stat?: string
    value?: number
  }

  /** 击杀生物。 / Kill mobs. */
  interface KillTask extends TaskEntry {
    /** 生物 ID，例如 `minecraft:zombie`。 / Entity ID such as `minecraft:zombie`. */
    entity?: string
    /** 生物标签，写了就不看 `entity`。 / Entity tag, used instead of `entity`. */
    entityTypeTag?: string
    /** 要击杀多少。 / How many. */
    value?: number
    /** 只认这个名字的生物。 / Only mobs with this name count. */
    customName?: string
    /** 只认带有这些数据的生物，例如 `{IsBaby:1b}`。 / Only mobs with this data count, for example `{IsBaby:1b}`. */
    nbtFilter?: string
  }

  /** 到达某个位置。 / Reach a place. */
  interface LocationTask extends TaskEntry {
    dimension?: string
    /** 不限维度。 / Any dimension. */
    ignoreDimension?: boolean
    /** 范围的一角：`[x, y, z]`。 / One corner of the area. */
    position?: [number, number, number]
    /** 范围的大小：`[x, y, z]`。 / Size of the area. */
    size?: [number, number, number]
  }

  /** 达成进度。 / Earn an advancement. */
  interface AdvancementTask extends TaskEntry {
    /** 例如 `minecraft:story/root`。 / For example `minecraft:story/root`. */
    advancement?: string
    /** 只要求其中一个条件。 / Only this criterion is needed. */
    criterion?: string
  }

  /** 盯着方块或生物看。 / Look at a block or mob. */
  interface ObservationTask extends TaskEntry {
    /** 要看多少刻，20 刻为 1 秒。 / How many ticks, 20 for one second. */
    timer?: number
    observationType?: 'block' | 'block_tag' | 'block_state' | 'block_entity' | 'block_entity_type' | 'entity_type' | 'entity_type_tag'
    /** 旧写法，请用 `observationType`。 / Old name of `observationType`. */
    observeType?: number
    /** 目标，例如 `minecraft:beacon`。 / The target, for example `minecraft:beacon`. */
    toObserve?: string
  }

  /** 前往某种生物群系。 / Visit a biome. */
  interface BiomeTask extends TaskEntry {
    /** 群系 ID，或以 `#` 开头的标签。 / Biome ID, or a tag starting with `#`. */
    biome?: string
  }

  /** 找到某种建筑。 / Find a structure. */
  interface StructureTask extends TaskEntry {
    /** 建筑 ID，或以 `#` 开头的标签。 / Structure ID, or a tag starting with `#`. */
    structure?: string
  }

  /** 拥有游戏阶段。 / Have a game stage. */
  interface StageTask extends TaskEntry {
    stage?: string
    /** 按队伍计算。 / Counted for the team. */
    teamStage?: boolean
  }

  /** 上交流体。 / Submit a fluid. */
  interface FluidTask extends TaskEntry {
    /** 流体 ID，例如 `minecraft:lava`。 / Fluid ID such as `minecraft:lava`. */
    fluid?: string | object
    /** 数量，1000 为一桶。 / Amount, 1000 for one bucket. */
    amount?: number
    /** 流体附带的 NBT。 / NBT of the fluid. */
    nbt?: object
  }

  /** 输入能量。 / Supply energy. */
  interface EnergyTask extends TaskEntry {
    value?: number
    /** 每刻最多输入多少，0 表示不限。 / Most energy accepted per tick, where 0 means any amount. */
    maxInput?: number
  }

  /** 自带的子任务类型。 / The built-in task types. */
  interface TaskTypes {
    parcel: ParcelTask
    red_packet: RedPacketTask
    postcard: PostcardTask
    item: ItemTask
    checkmark: CheckmarkTask
    custom: CustomTask
    xp: XpTask
    dimension: DimensionTask
    stat: StatTask
    kill: KillTask
    location: LocationTask
    advancement: AdvancementTask
    observation: ObservationTask
    biome: BiomeTask
    structure: StructureTask
    gamestage: StageTask
    fluid: FluidTask
    forge_energy: EnergyTask
  }

  // ---------- 奖励 / Rewards ----------

  interface RewardEntry extends Entry {
    /** 每人一份，还是全队一份。 / One for each player, or one for the whole team. */
    teamReward?: OrDefault
    /** 完成后自动领取，不用点。 / Claimed automatically without a click. */
    auto?: 'default' | 'disabled' | 'enabled' | 'no_toast' | 'invisible'
    /** “全部领取”时跳过。 / Skipped by “claim all”. */
    excludeFromClaimAll?: boolean
    /** 不受“禁止领奖”影响。 / Can be claimed even while rewards are blocked. */
    ignoreRewardBlocking?: boolean
    /** 领奖界面不模糊背景。 / No blurred background on the reward screen. */
    disableRewardScreenBlur?: boolean
  }

  /** 寄到玩家邮箱的奖励。 / Rewards that arrive in the mailbox. */
  interface MailReward extends RewardEntry {
    /** 寄件人的名字。 / Name of the sender. */
    npc?: string
    /** 送到末影邮箱。 / Delivered to the ender mailbox. */
    ender?: boolean
    /** 数量乘以队伍人数。 / Multiplies the amount by the size of the team. */
    isTeamReward?: boolean
    /** `isTeamReward` 时再乘以这个倍数，默认 1。 / Another multiplier for `isTeamReward`, 1 by default. */
    teamRewardMultiplier?: number
    /**
     * 玩家打开信时解锁的线索标签。标签写成一句话（例如中文）会直接显示给玩家；
     * 写成 `guild_member` 这样的内部名时，玩家只看到“发现了一条新线索”。
     * 想给内部名另起名字，在资源包的语言文件里加 `contactquests.tag.guild_member`。
     *
     * Tags unlocked when the player opens the mail. Tags written as words are shown to players;
     * for internal names such as `guild_member` they only read "You found a new clue".
     * To name one, add `contactquests.tag.guild_member` to a language file in a resource pack.
     */
    unlockTags?: string[]
    /** 领取前不透露里面是什么。 / Keeps the contents secret until it is claimed. */
    hideContents?: boolean
  }

  /** 物品包裹。 / A parcel. */
  interface ParcelReward extends MailReward {
    item?: ItemValue
    count?: number
    /** 再随机多给 0 到这么多。 / Adds a random amount from 0 to this. */
    randomBonus?: number
  }

  /** 红包。 / A red packet. */
  interface RedPacketReward extends MailReward {
    /** 红包里的物品。 / The item inside. */
    item?: ItemValue
    count?: number
    /** 再随机多给 0 到这么多。 / Adds a random amount from 0 to this. */
    randomBonus?: number
    /** 祝福语。 / The blessing. */
    text?: string
  }

  /** 明信片。 / A postcard. */
  interface PostcardReward extends MailReward {
    /** 内容，换行写 `\n`。 / The words, with `\n` for a new line. */
    text?: string
    /** 明信片样式，例如 `contact:default`。 / Postcard style such as `contact:default`. */
    style?: string
  }

  /** 从奖励表里随机给一样。 / One random entry of a reward table. */
  interface RandomParcelReward extends MailReward, TableReward {}

  /** 奖励表里的全部寄出。 / Everything in a reward table. */
  interface AllTableParcelReward extends MailReward, TableReward {}

  /** 从奖励表里自己选一样。 / The player picks one entry of a reward table. */
  interface ChoiceParcelReward extends MailReward, TableReward {
    /** 玩家的回信用哪一组句式，在 `config/contactquests/choice_templates.json` 里定义。 / Which group of letters from `config/contactquests/choice_templates.json` the player can write. */
    templateGroup?: string
    /** 各选项显示的名字，按顺序写。 / Names of the options, in order. */
    optionLabels?: string[]
  }

  /** 使用奖励表的奖励。 / Rewards that use a reward table. */
  interface TableReward {
    /** 任务书里公共奖励表的 16 位 ID。 / 16-digit ID of a reward table of the quest book. */
    tableId?: string
    /** 直接写在这里的奖励表，不用先在编辑器里建。 / A reward table written right here. */
    tableData?: RewardTable
  }

  interface RewardTable {
    title?: string
    icon?: ItemValue
    tags?: string[]
    /** 什么都抽不到的权重。 / Weight of getting nothing. */
    empty_weight?: number
    /** 一次抽几样。 / How many entries are drawn. */
    loot_size?: number
    hide_tooltip?: boolean
    use_title?: boolean
    loot_table_id?: string
    filename?: string
    loot_crate?: object
    /** 奖励表的每一项。 / The entries. */
    rewards?: TableEntry[]
  }

  /**
   * 奖励表里的一项。写法与普通奖励相同，不写 `type` 就是直接给物品；`weight` 越大越容易抽到，默认 1。
   * An entry of a reward table, written like any other reward. Without `type` it is a plain item.
   * A larger `weight` is drawn more often; the default is 1.
   */
  type TableEntry = (Reward | ({ type?: undefined } & ItemReward)) & { weight?: number }

  /** 直接给物品。 / Items without mail. */
  interface ItemReward extends RewardEntry {
    item?: ItemValue
    count?: number
    /** 再随机多给 0 到这么多。 / Adds a random amount from 0 to this. */
    randomBonus?: number
    /** 已经有这件物品就不给。 / Not given to players who already have one. */
    onlyOne?: boolean
  }

  /** 执行命令。 / Run a command. */
  interface CommandReward extends RewardEntry {
    /** 可以用 `{p}` 代表玩家。 / `{p}` stands for the player. */
    command?: string
    /** 执行时的权限等级，0 到 4。 / Permission level, 0 to 4. */
    permissionLevel?: number
    /** 不显示命令的输出。 / Hide the output. */
    silent?: boolean
    /** 执行后给玩家看的文字。 / Message shown to the player. */
    feedbackMessage?: string
  }

  /** 由其他脚本处理。 / Handled by other scripts. */
  interface CustomReward extends RewardEntry {}

  /** 经验点。 / Experience points. */
  interface XpReward extends RewardEntry {
    xp?: number
  }

  /** 经验等级。 / Experience levels. */
  interface XpLevelsReward extends RewardEntry {
    xpLevels?: number
  }

  /** 给予进度。 / Grant an advancement. */
  interface AdvancementReward extends RewardEntry {
    advancement?: string
    criterion?: string
  }

  /** 弹出一条提示。 / Show a popup. */
  interface ToastReward extends RewardEntry {
    description?: string
  }

  /** 给予或移除游戏阶段。 / Add or remove a game stage. */
  interface StageReward extends RewardEntry {
    stage?: string
    /** `true` 表示移除。 / `true` removes it. */
    remove?: boolean
  }

  /** 不经邮寄、直接使用奖励表。 / Reward tables without mail. */
  interface PlainTableReward extends RewardEntry, TableReward {}

  /** 自带的奖励类型。 / The built-in reward types. */
  interface RewardTypes {
    parcel: ParcelReward
    red_packet: RedPacketReward
    postcard: PostcardReward
    parcel_random: RandomParcelReward
    parcel_all_table: AllTableParcelReward
    parcel_choice: ChoiceParcelReward
    item: ItemReward
    command: CommandReward
    custom: CustomReward
    xp: XpReward
    xp_levels: XpLevelsReward
    advancement: AdvancementReward
    toast: ToastReward
    gamestage: StageReward
    random: PlainTableReward
    loot: PlainTableReward
    choice: PlainTableReward
    all_table: PlainTableReward
  }

  /** 其他模组的类型，写完整的 ID，字段由那个模组决定。 / Types of other mods, written with their full ID. */
  interface OtherType {
    type: `${string}:${string}`
    key?: Key
    [field: string]: any
  }

  /** 一个子任务。`type` 决定还能写哪些内容。 / A task. `type` decides what else can be written. */
  type Task = { [T in keyof TaskTypes]: { type: T } & TaskTypes[T] }[keyof TaskTypes] | OtherType

  /** 一个奖励。`type` 决定还能写哪些内容。 / A reward. `type` decides what else can be written. */
  type Reward = { [T in keyof RewardTypes]: { type: T } & RewardTypes[T] }[keyof RewardTypes] | OtherType

  // ---------- 批量定义 / Batches ----------

  /** 自带样板各自的参数。 / Parameters of each bundled template. */
  interface Templates {
    /** 寄物品。 / Mail items. */
    send_item: SendItem
    /** 寄明信片。 / Mail a postcard. */
    send_postcard: SendPostcard
    /** 红包委托。 / A job paid with a red packet. */
    red_packet: RedPacketJob
    /** 自选奖励。 / The player picks the reward. */
    choice_reward: ChoiceReward
    /** 线索解锁。 / A letter that unlocks another quest. */
    unlock_clue: UnlockClue
    /** 二选一。 / Two paths, only one of which can be taken. */
    either_or: EitherOr
  }

  interface SendItem {
    /** 收件人。 / The recipient. */
    npc: string
    /** 要寄的物品。 / The item to mail. */
    item: ItemValue
    count?: number
    title?: Text
    description?: Lines
    rewardItem?: ItemValue
    rewardCount?: number
  }

  interface SendPostcard {
    /** 收件人。 / The recipient. */
    npc: string
    /** 玩家要写的内容。 / What the player has to write. */
    text: string
    /** NPC 的回信。 / The reply. */
    reply: string
    title?: Text
    description?: Lines
    rewardItem?: ItemValue
    rewardCount?: number
  }

  interface RedPacketJob {
    /** 收件人。 / The recipient. */
    npc: string
    /** 要寄的物品。 / The item to mail. */
    item: ItemValue
    /** 红包上的祝福语。 / The words on the red packet. */
    blessing: string
    count?: number
    title?: Text
    description?: Lines
    rewardItem?: ItemValue
    rewardCount?: number
  }

  interface ChoiceReward {
    /** 收件人。 / The recipient. */
    npc: string
    /** 要寄的物品。 / The item to mail. */
    item: ItemValue
    count?: number
    /** 可以选的奖励。 / The rewards to choose from. */
    options?: { item: ItemValue; count?: number }[]
    title?: Text
    description?: Lines
  }

  interface UnlockClue {
    /** 收件人。 / The recipient. */
    npc: string
    /** 要寄的物品。 / The item to mail. */
    item: ItemValue
    /** 带来线索的回信。 / The reply that brings the clue. */
    letter: string
    /** 线索标签的名字。 / Name of the tag. */
    clue: string
    count?: number
    title?: Text
    description?: Lines
    /** 拿到线索后才出现的任务。 / The quest that appears once the clue is found. */
    foundTitle?: Text
    foundDescription?: Lines
  }

  interface EitherOr {
    firstNpc: string
    firstItem: ItemValue
    secondNpc: string
    secondItem: ItemValue
    firstCount?: number
    secondCount?: number
    firstTitle?: Text
    secondTitle?: Text
    description?: Lines
    firstReward?: ItemValue
    firstRewardCount?: number
    secondReward?: ItemValue
    secondRewardCount?: number
  }

  /** 一批定义。全部正确才会生效。 / One batch. It only takes effect when everything is correct. */
  interface QuestBatch {
    /** 当前的服务器。 / The server. */
    readonly server: any
    /**
     * 定义一章：没有就新建，有就改成写的样子。返回键名。
     * Defines a chapter: created if missing, otherwise changed to match. Returns the key.
     */
    chapter(key: Key, settings?: string | ChapterSettings): Key
    /**
     * 定义一个任务：没有就新建，有就改成写的样子。没写的设置会回到默认值，
     * 但没写 `tasks`、`rewards`、`x`、`y` 时保留原来的。返回键名。
     *
     * Defines a quest: created if missing, otherwise changed to match. Settings that are left out go back to
     * their defaults, except `tasks`, `rewards`, `x` and `y`, which stay as they are. Returns the key.
     */
    quest(chapter: Key, key: Key, definition?: string | QuestDefinition): Key
    /**
     * 套用样板，返回建好的任务的键名。自己的样板放在 `config/contactquests/quests/templates`。
     * Fills in a template and returns the keys of the new quests. Your own templates go into
     * `config/contactquests/quests/templates`.
     */
    template<T extends keyof Templates>(name: T, parameters: TemplateBasics & Templates[T]): Key[]
    template(name: string, parameters: TemplateBasics & { [parameter: string]: any }): Key[]
    /**
     * 删除任务、章节、子任务或奖励。原本就没有时返回 `false`。
     * Removes a quest, chapter, task or reward. Returns `false` if there is none.
     */
    remove(key: Key): boolean
  }

  /** 每个样板都有的参数。 / Parameters of every template. */
  interface TemplateBasics {
    /** 放进哪一章。 / Chapter for the new quests. */
    chapter: Key
    /** 新任务的键名。 / Key of the new quest. */
    key: Key
    x?: number
    y?: number
    dependencies?: Key[]
    locale?: Locale
  }

  /** 一批定义的结果。 / Result of a batch. */
  interface BatchResult {
    /** 是否没有错误。 / Whether there were no problems. */
    readonly ok: boolean
    /** 新建了几个。 / How many were created. */
    readonly created: number
    /** 修改了几个。 / How many were changed. */
    readonly updated: number
    /** 删除了几个。 / How many were removed. */
    readonly removed: number
    /** 全部错误，每条写明位置。用 `errors.size()` 和 `errors.get(i)`，或 `forEach`。 / All problems, each with its location. */
    readonly errors: JavaList<string>
    /** 一段可以直接打印的说明。 / A summary to print. */
    toString(): string
  }

  // ---------- 事件 / Events ----------

  /** 有剩余邮件寄到某个收件人。 / Mail that no quest used has reached a recipient. */
  interface MailReceivedEvent {
    /** 寄信的玩家。 / The player who sent it. */
    readonly player: any
    /** 收件人的名字。 / Name of the recipient. */
    readonly recipient: string
    /** 任务没有用掉的物品。明信片和红包本身算一件物品。 / Items no quest used. A postcard or red packet is one item. */
    readonly items: JavaList<any>
    readonly isPostcard: boolean
    /** 由脚本收下，不再退回，也不算寄错。 / The script keeps the mail, so it is neither returned nor counted as a mistake. */
    intercept(): void
    /** 是否已经有脚本收下。 / Whether a script already kept it. */
    isIntercepted(): boolean
    getMailType(item: any): 'postcard' | 'red_packet' | 'parcel' | 'unknown'
    /** 包裹、信封或红包里的物品。 / Items inside a parcel, envelope or red packet. */
    getContainerContents(item: any): JavaList<any>
    getRedPacketBlessing(item: any): string
    getPostcardText(item: any): string
    getPostcardStyle(item: any): string
  }

  /** 队伍的标签、互斥或锁定状态有变化。 / Tags, exclusions or locks of a team have changed. */
  interface QuestStateEvent {
    readonly kind: 'tagUnlocked' | 'mutexChanged' | 'scriptBlockChanged'
    /** 相关任务的 16 位 ID，没有则为 `null`。 / 16-digit ID of the quest, or `null`. */
    readonly questId: string | null
    /** 相关的标签，没有则为 `null`。 / The tag, or `null`. */
    readonly tag: string | null
    readonly teamId: string
    /** 引起变化的玩家，可能为 `null`。 / Who caused it, possibly `null`. */
    readonly playerId: string | null
    readonly player: any
    /** 队伍全部成员的 UUID。 / UUIDs of all team members. */
    readonly members: JavaList<string>
    readonly before: boolean
    readonly after: boolean
    readonly cause: string
    /** 递增的编号，用来判断先后。 / Growing number that tells which change came first. */
    readonly sequence: string
  }

  interface ReplacerContext {
    readonly player: any
    /** NPC 的名字。 / Name of the NPC. */
    readonly name: string
    /** 触发的次数。 / How often it was triggered. */
    readonly triggerCount: number
    readonly itemStacks: JavaList<any>
  }

  /** 登记明信片里的占位符。 / Registers placeholders for postcards. */
  interface RegisterReplacersEvent {
    /** 明信片任务里的占位符，返回要显示的文字。 / Placeholder for postcard tasks. */
    registerPostcardTask(key: string, replace: (player: any, team: TeamData) => string | null | void): void
    /** 红包任务里的占位符。 / Placeholder for red packet tasks. */
    registerRedPacketTask(key: string, replace: (player: any, team: TeamData) => string | null | void): void
    /** 处理明信片奖励的全部文字。 / Changes the whole text of postcard rewards. */
    registerPostcardReward(replace: (text: string, player: any) => string | null | void): void
    /** 处理红包奖励的全部文字。 / Changes the whole text of red packet rewards. */
    registerRedPacketReward(replace: (text: string, player: any) => string | null | void): void
    /** 处理 NPC 回信的全部文字。 / Changes the whole text of NPC replies. */
    registerNpcReply(replace: (text: string, context: ReplacerContext) => string | null | void): void
  }

  /** 队伍的任务进度，用 `ContactQuests.getData(player)` 取得。 / Quest progress of a team, from `ContactQuests.getData(player)`. */
  interface TeamData {
    readonly teamId: any
    readonly name: string
    isCompleted(object: any): boolean
    isStarted(object: any): boolean
    [member: string]: any
  }

  /** Java 的列表：用 `size()`、`get(i)`，或直接 `forEach`。 / A Java list with `size()`, `get(i)` and `forEach`. */
  interface JavaList<T> extends Iterable<T> {
    readonly length: number
    readonly [index: number]: T
    size(): number
    get(index: number): T
    isEmpty(): boolean
    forEach(action: (value: T) => void): void
    contains(value: T): boolean
  }

  /** 主世界或其他维度，例如 `event.server.overworld()`。 / A level such as `event.server.overworld()`. */
  type Level = any
  type Player = any
}

/** 任务、信件和 NPC 的接口，在 `server_scripts` 里使用。 / Quests, mail and NPCs, for `server_scripts`. */
declare namespace ContactQuests {
  import T = ContactQuestsTypes

  // ---------- 推荐：一次定义一批 / Recommended: define a whole batch ----------

  /**
   * 一次定义一批任务，全部正确才生效。有错误时抛出异常，里面列出全部问题。
   * 只想在进入存档和 `/reload` 时定义任务，用 `ContactEvents.quests` 更简单。
   *
   * Defines many quests at once. Nothing changes unless everything is correct; otherwise it throws an error that
   * lists every problem. `ContactEvents.quests` is simpler if quests only change on load and `/reload`.
   */
  function batch(server: any, define: (b: T.QuestBatch) => void): T.BatchResult
  /** 和 `batch` 相同，但只检查，不改动。 / Same as `batch`, but only checks. */
  function check(server: any, define: (b: T.QuestBatch) => void): T.BatchResult

  // ---------- 单个对象 / Single objects ----------

  /** 建一章。已经有这个键名时不改动，直接返回原来的。 / Creates a chapter. An existing one is returned unchanged. */
  function createChapter(level: T.Level, key: T.Key, titleOrSettings?: string | T.ChapterSettings | null): any
  function createChapter(level: T.Level, key: T.Key, title: string | null, settings: T.ChapterSettings | null): any
  /** 建一个任务。已经有这个键名时不改动，直接返回原来的。 / Creates a quest. An existing one is returned unchanged. */
  function createQuest(level: T.Level, chapter: T.Key, key: T.Key, titleOrSettings?: string | T.QuestSettings | null): any
  function createQuest(level: T.Level, chapter: T.Key, key: T.Key, title: string | null, settings: T.QuestSettings | null): any
  /** 一次建好任务和它的子任务、奖励。 / Creates a quest together with its tasks and rewards. */
  function publishQuest(level: T.Level, chapter: T.Key, key: T.Key, settings: T.QuestSettings | null, tasks: T.Task[] | null, rewards: T.Reward[] | null): any
  /** 给现有任务加一个子任务。 / Adds a task to a quest. */
  function addTask<K extends keyof T.TaskTypes>(level: T.Level, quest: T.Key, key: T.Key, type: K, data?: T.TaskTypes[K] | null): any
  function addTask(level: T.Level, quest: T.Key, key: T.Key, type: `${string}:${string}`, data?: object | null): any
  /** 给现有任务加一个奖励。 / Adds a reward to a quest. */
  function addReward<K extends keyof T.RewardTypes>(level: T.Level, quest: T.Key, key: T.Key, type: K, data?: T.RewardTypes[K] | null): any
  function addReward(level: T.Level, quest: T.Key, key: T.Key, type: `${string}:${string}`, data?: object | null): any

  /** 没有时返回 `null`。 / Returns `null` if there is none. */
  function getChapter(level: T.Level, key: T.Key): any
  /** 没有时返回 `null`。 / Returns `null` if there is none. */
  function getQuest(level: T.Level, key: T.Key): any
  /** 没有时返回 `null`。 / Returns `null` if there is none. */
  function getTask(level: T.Level, key: T.Key): any
  /** 没有时返回 `null`。 / Returns `null` if there is none. */
  function getReward(level: T.Level, key: T.Key): any
  function listChapters(level: T.Level): T.JavaList<any>
  function listQuests(level: T.Level, chapter: T.Key): T.JavaList<any>
  function listTasks(level: T.Level, quest: T.Key): T.JavaList<any>
  function listRewards(level: T.Level, quest: T.Key): T.JavaList<any>

  /** 只改写出来的设置。返回是否有变化。 / Changes only the given settings. Returns whether anything changed. */
  function updateChapter(level: T.Level, key: T.Key, settings: T.ChapterSettings): boolean
  /** 只改写出来的设置。返回是否有变化。 / Changes only the given settings. Returns whether anything changed. */
  function updateQuest(level: T.Level, key: T.Key, settings: T.QuestSettings): boolean
  /** 只改写出来的内容，例如 `{ count: 5 }`。 / Changes only what is given, for example `{ count: 5 }`. */
  function updateTask(level: T.Level, key: T.Key, changes: AnyTask): boolean
  /** 只改写出来的内容，例如 `{ count: 5 }`。 / Changes only what is given, for example `{ count: 5 }`. */
  function updateReward(level: T.Level, key: T.Key, changes: AnyReward): boolean
  /** 把任务移到另一章。 / Moves a quest to another chapter. */
  function moveQuest(level: T.Level, quest: T.Key, chapter: T.Key): boolean
  function deleteChapter(level: T.Level, key: T.Key): boolean
  function deleteQuest(level: T.Level, key: T.Key): boolean
  function deleteTask(level: T.Level, key: T.Key): boolean
  function deleteReward(level: T.Level, key: T.Key): boolean

  type AnyTask = T.TaskTypes[keyof T.TaskTypes] | { [field: string]: any }
  type AnyReward = T.RewardTypes[keyof T.RewardTypes] | { [field: string]: any }

  // ---------- 队伍的标签和任务状态 / Tags and quest states of a team ----------

  /** 玩家所在队伍的任务进度。 / Quest progress of the player's team. */
  function getData(player: T.Player): T.TeamData
  /** 解锁线索标签。原本就有时返回 `false`。 / Unlocks a tag. Returns `false` if the team already has it. */
  function addTag(team: T.TeamData, tag: string): boolean
  function removeTag(team: T.TeamData, tag: string): boolean
  function hasTag(team: T.TeamData, tag: string): boolean
  function getTags(team: T.TeamData): T.JavaList<string>
  /** 不管前置和标签，强制开放任务。 / Opens a quest regardless of dependencies and tags. */
  function forceQuest(team: T.TeamData, quest: T.Key): boolean
  function unforceQuest(team: T.TeamData, quest: T.Key): boolean
  /** 锁住任务，直到 `unblockQuest`。 / Locks a quest until `unblockQuest`. */
  function blockQuest(team: T.TeamData, quest: T.Key): boolean
  function unblockQuest(team: T.TeamData, quest: T.Key): boolean
  /** 取消强制开放和锁定。 / Undoes both forcing and blocking. */
  function resetQuestState(team: T.TeamData, quest: T.Key): void
  /** 在玩家的屏幕上打开任务。 / Opens a quest on the player's screen. */
  function openQuest(player: T.Player, quest: T.Key): void

  // ---------- 寄信给玩家 / Mail to players ----------

  /** 寄一个包裹，物品多时自动分成几个。 / Mails a parcel, or several if there are many items. */
  function sendParcel(player: T.Player, sender: string, items: ItemStacks, ender: boolean): void
  /** 寄一件物品，例如 `createPostcard` 做好的明信片。 / Mails one item, such as a postcard from `createPostcard`. */
  function sendMail(player: T.Player, sender: string, item: any, ender: boolean): void
  /** 做一个红包。 / Makes a red packet. */
  function createRedPacket(sender: string, blessing: string, item: any): any
  /**
   * 做一张明信片。玩家打开信时解锁 `unlockTags` 里的标签。`style` 写 `''` 表示默认样式。
   * Makes a postcard. Opening it unlocks `unlockTags`. An empty `style` means the default one.
   */
  function createPostcard(sender: string, text: string, unlockTags: string[], style: string | null, ender: boolean): any

  type ItemStacks = any[] | T.JavaList<any>

  // ---------- 收信的 NPC / NPCs that receive mail ----------

  /**
   * 登记收件人，没有任务用到的名字要先登记才能收信。`autoFill` 见 `updateNpcAutoFill`。
   * Registers a recipient, needed for names no quest uses. For `autoFill` see `updateNpcAutoFill`.
   */
  function setNpcConfig(level: T.Level, name: string, deliveryTicks: number, autoFill: boolean): void
  function removeNpcConfig(level: T.Level, name: string): void
  /** 删除脚本登记的全部收件人。 / Removes all recipients registered by scripts. */
  function clearNpcConfigs(level: T.Level): void
  function updateNpcDeliveryTime(level: T.Level, name: string, deliveryTicks: number): void
  /** 玩家还没接触过这个 NPC 时，写收件人是否也提示这个名字。 / Whether players see this name as a suggestion before they have met the NPC. */
  function updateNpcAutoFill(level: T.Level, name: string, autoFill: boolean): void
  /** 设置寄错的次数，影响 NPC 下次怎么回信。 / Sets how often mail was misaddressed, which decides the next reply. */
  function setTriggerCount(player: T.Player, name: string, count: number): void
  function setTriggerCount(level: T.Level, playerId: any, name: string, count: number): void
  /** NPC 手里还没退回的物品。 / Items the NPC still holds for the player. */
  function getNpcStash(player: T.Player, name: string): T.JavaList<any>
  function setNpcStash(player: T.Player, name: string, items: ItemStacks): void
  function addToNpcStash(player: T.Player, name: string, items: ItemStacks): void
  function clearNpcStash(player: T.Player, name: string): void

  // ---------- 临时修改 / Temporary changes ----------
  //
  // 名字带 Saved 的改动只属于当前存档，重启后还在，不会写进整合包的任务文件。
  // 不带 Saved 的只改内存，重新加载任务后就没了。写 null 表示不改这一项。
  //
  // Changes ending in Saved belong to this world: they survive a restart and never touch the quest files of the pack.
  // The others only last until quests are loaded again. null leaves a value as it is.

  function editParcelTask(task: T.Key, item: any, count: number | null, npc: string | null): boolean
  function editParcelTaskSaved(level: T.Level, task: T.Key, item: any, count: number | null, npc: string | null): boolean
  function editRedPacketTask(task: T.Key, item: any, count: number | null, text: string | null, npc: string | null): boolean
  function editRedPacketTaskSaved(level: T.Level, task: T.Key, item: any, count: number | null, text: string | null, npc: string | null): boolean
  function editPostcardTask(task: T.Key, style: string | null, text: string | null, npc: string | null): boolean
  function editPostcardTaskSaved(level: T.Level, task: T.Key, style: string | null, text: string | null, npc: string | null): boolean
  function editParcelReward(reward: T.Key, item: any, count: number | null, randomBonus: number | null, npc: string | null): boolean
  function editParcelRewardSaved(level: T.Level, reward: T.Key, item: any, count: number | null, randomBonus: number | null, npc: string | null): boolean
  function editRedPacketReward(reward: T.Key, item: any, count: number | null, text: string | null, randomBonus: number | null, npc: string | null): boolean
  function editRedPacketRewardSaved(level: T.Level, reward: T.Key, item: any, count: number | null, text: string | null, randomBonus: number | null, npc: string | null): boolean
  function editPostcardReward(reward: T.Key, style: string | null, text: string | null, npc: string | null): boolean
  function editPostcardRewardSaved(level: T.Level, reward: T.Key, style: string | null, text: string | null, npc: string | null): boolean
  function editQuestTitle(quest: T.Key, title: string | null, locale?: T.Locale): boolean
  function editQuestTitleSaved(level: T.Level, quest: T.Key, title: string | null, locale?: T.Locale): boolean
  function editQuestSubtitle(quest: T.Key, subtitle: string | null, locale?: T.Locale): boolean
  function editQuestSubtitleSaved(level: T.Level, quest: T.Key, subtitle: string | null, locale?: T.Locale): boolean
  function editQuestDescription(quest: T.Key, description: string | string[] | null, locale?: T.Locale): boolean
  function editQuestDescriptionSaved(level: T.Level, quest: T.Key, description: string | string[] | null, locale?: T.Locale): boolean
  /** 撤掉当前存档里改过的文字。 / Removes the text changes saved in this world. */
  function resetQuestTextSaved(level: T.Level, quest: T.Key, locale?: T.Locale): boolean

  // ---------- 一般用不到 / Rarely needed ----------

  /** 把任务数据重新发给全部玩家。 / Sends the quest data to all players again. */
  function refreshQuests(): void
  /** 把存档里的修改重新发给一名玩家。 / Sends the changes saved in this world to one player again. */
  function syncAllOverridesToPlayer(player: T.Player): void
}

/** 事件，在 `server_scripts` 里使用。 / Events for `server_scripts`. */
declare namespace ContactEvents {
  /**
   * 定义任务。进入存档和 `/reload` 时执行，全部脚本算作一批，有一处错误就都不生效。
   * Defines quests. Runs on load and `/reload`. All scripts form one batch, so one mistake keeps everything as it was.
   */
  function quests(define: (b: ContactQuestsTypes.QuestBatch) => void): void
  /** 有任务没用掉的邮件寄到收件人。 / Mail that no quest used has reached a recipient. */
  function mailReceived(handler: (event: ContactQuestsTypes.MailReceivedEvent) => void): void
  /** 队伍解锁了线索标签。 / A team has unlocked a tag. */
  function tagUnlocked(handler: (event: ContactQuestsTypes.QuestStateEvent) => void): void
  /** 任务因互斥而锁住或解开。 / A quest was locked or unlocked by exclusion. */
  function mutexChanged(handler: (event: ContactQuestsTypes.QuestStateEvent) => void): void
  /** 任务被脚本锁住或解开。 / A quest was locked or unlocked by a script. */
  function scriptBlockChanged(handler: (event: ContactQuestsTypes.QuestStateEvent) => void): void
  /** 登记明信片里的占位符。 / Registers placeholders for postcards. */
  function registerReplacers(handler: (event: ContactQuestsTypes.RegisterReplacersEvent) => void): void
}

// ---------- 和 ProbeJS 一起使用 / Together with ProbeJS ----------
//
// ProbeJS 也会给下面这些类生成声明，但只写成“任意对象”，还会盖过这个文件。让它改用上面的类型，补全和检查才照常。
// 第一段给 ProbeJS Legacy，其余给 ProbeJS 7。
// ProbeJS declares the classes below as well, but only as "any object", and its version would win over this file.
// This points it to the types above, so that completion and checks keep working.
// The first module is for ProbeJS Legacy, the others are for ProbeJS 7.
declare module 'java:com/creeperyang/contactquests/compat/kubejs' {
  export type $QuestBatchJS = ContactQuestsTypes.QuestBatch
  export type $MailReceivedEventJS = ContactQuestsTypes.MailReceivedEvent
  export type $QuestStateEventJS = ContactQuestsTypes.QuestStateEvent
  export type $ContactKubeJSPlugin$RegisterReplacersEvent = ContactQuestsTypes.RegisterReplacersEvent
  export type $ContactKubeJSPlugin = typeof ContactQuests
  export type $QuestBatchJS_ = $QuestBatchJS
  export type $MailReceivedEventJS_ = $MailReceivedEventJS
  export type $QuestStateEventJS_ = $QuestStateEventJS
  export type $ContactKubeJSPlugin$RegisterReplacersEvent_ = $ContactKubeJSPlugin$RegisterReplacersEvent
  export type $ContactKubeJSPlugin_ = $ContactKubeJSPlugin
}
declare module 'packages/com/creeperyang/contactquests/compat/kubejs/$QuestBatchJS' {
  export type $QuestBatchJS = ContactQuestsTypes.QuestBatch
  export type $QuestBatchJS$Type = $QuestBatchJS
}
declare module 'packages/com/creeperyang/contactquests/compat/kubejs/$MailReceivedEventJS' {
  export type $MailReceivedEventJS = ContactQuestsTypes.MailReceivedEvent
  export type $MailReceivedEventJS$Type = $MailReceivedEventJS
}
declare module 'packages/com/creeperyang/contactquests/compat/kubejs/$QuestStateEventJS' {
  export type $QuestStateEventJS = ContactQuestsTypes.QuestStateEvent
  export type $QuestStateEventJS$Type = $QuestStateEventJS
}
declare module 'packages/com/creeperyang/contactquests/compat/kubejs/$ContactKubeJSPlugin$RegisterReplacersEvent' {
  export type $ContactKubeJSPlugin$RegisterReplacersEvent = ContactQuestsTypes.RegisterReplacersEvent
  export type $ContactKubeJSPlugin$RegisterReplacersEvent$Type = $ContactKubeJSPlugin$RegisterReplacersEvent
}
declare module 'packages/com/creeperyang/contactquests/compat/kubejs/$ContactKubeJSPlugin' {
  export type $ContactKubeJSPlugin = typeof ContactQuests
  export type $ContactKubeJSPlugin$Type = $ContactKubeJSPlugin
}
