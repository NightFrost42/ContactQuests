package com.creeperyang.contactquests.registry

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.machine.CollectorMenu
import com.creeperyang.contactquests.machine.DescribedItem
import com.creeperyang.contactquests.machine.DispatcherMenu
import com.creeperyang.contactquests.machine.MailCollectorBlock
import com.creeperyang.contactquests.machine.MailCollectorBlockEntity
import com.creeperyang.contactquests.machine.MailDispatcherBlock
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity
import com.creeperyang.contactquests.machine.MailMachineItem
import com.mojang.datafixers.DSL
import net.minecraft.core.registries.Registries
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.material.MapColor
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredRegister

/** 取件台与寄件台。 */
object ModMachines {
    private val BLOCKS = DeferredRegister.create(Registries.BLOCK, ContactQuests.ID)
    private val ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ContactQuests.ID)
    private val MENUS = DeferredRegister.create(Registries.MENU, ContactQuests.ID)

    val COLLECTOR_MENU: DeferredHolder<MenuType<*>, MenuType<CollectorMenu>> = MENUS.register("mail_collector") { ->
        IMenuTypeExtension.create { id, inventory, buffer -> CollectorMenu(id, inventory, buffer) }
    }
    val DISPATCHER_MENU: DeferredHolder<MenuType<*>, MenuType<DispatcherMenu>> = MENUS.register("mail_dispatcher") { ->
        IMenuTypeExtension.create { id, inventory, buffer -> DispatcherMenu(id, inventory, buffer) }
    }

    val COLLECTOR: DeferredHolder<Block, MailCollectorBlock> = BLOCKS.register("mail_collector") { -> MailCollectorBlock(properties(MapColor.METAL)) }
    val COLLECTOR_ITEM: DeferredHolder<Item, MailMachineItem> = ModItems.ITEMS.register("mail_collector") { -> MailMachineItem(COLLECTOR.get(), Item.Properties()) }
    val COLLECTOR_ENTITY: DeferredHolder<BlockEntityType<*>, BlockEntityType<MailCollectorBlockEntity>> = ENTITIES.register("mail_collector") { ->
        BlockEntityType.Builder.of(::MailCollectorBlockEntity, COLLECTOR.get()).build(DSL.remainderType())
    }

    val DISPATCHER: DeferredHolder<Block, MailDispatcherBlock> = BLOCKS.register("mail_dispatcher") { -> MailDispatcherBlock(properties(MapColor.COLOR_RED)) }
    val DISPATCHER_ITEM: DeferredHolder<Item, MailMachineItem> = ModItems.ITEMS.register("mail_dispatcher") { -> MailMachineItem(DISPATCHER.get(), Item.Properties()) }
    val DISPATCHER_ENTITY: DeferredHolder<BlockEntityType<*>, BlockEntityType<MailDispatcherBlockEntity>> = ENTITIES.register("mail_dispatcher") { ->
        BlockEntityType.Builder.of(::MailDispatcherBlockEntity, DISPATCHER.get()).build(DSL.remainderType())
    }

    /** 装进寄件台后自动挑选任务。 */
    val DISPATCH_UPGRADE: DeferredHolder<Item, DescribedItem> = ModItems.ITEMS.register("dispatch_upgrade") { -> DescribedItem(Item.Properties().stacksTo(16)) }

    fun register(eventBus: IEventBus) {
        BLOCKS.register(eventBus)
        ENTITIES.register(eventBus)
        MENUS.register(eventBus)
        eventBus.addListener(::fillTabs)
    }

    private fun properties(color: MapColor) = BlockBehaviour.Properties.of().mapColor(color).strength(2.5f, 6f).sound(SoundType.METAL).noOcclusion()

    /** 放在原版“功能方块”和 Contact 自己的那一页。 */
    private fun fillTabs(event: BuildCreativeModeTabContentsEvent) {
        if (event.tabKey != CreativeModeTabs.FUNCTIONAL_BLOCKS && event.tabKey.location().namespace != "contact") return
        event.accept(COLLECTOR_ITEM.get())
        event.accept(DISPATCHER_ITEM.get())
        event.accept(DISPATCH_UPGRADE.get())
    }
}
