package com.foxdream.raid;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class FoxRaidItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(FoxRaid.MODID);

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, FoxRaid.MODID);

    /** 拆弹剪：6 点耐久，一次拆一个炸弹，不可附魔。 */
    public static final DeferredItem<Item> DEFUSE_SHEARS = ITEMS.register("defuse_shears",
            () -> new DefuseShearsItem(new Item.Properties().stacksTo(1).durability(6)));

    /** 袭击女仆刷怪蛋。 */
    public static final DeferredItem<Item> RAIDER_SPAWN_EGG = ITEMS.register("raider_spawn_egg",
            () -> new SpawnEggItem(
                    (net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.Mob>)
                            FoxRaidEntities.RAIDER_MAID.get(),
                    0xFFFFFF, 0xFFFFFF, new Item.Properties()));

    /** 自爆女仆刷怪蛋。 */
    public static final DeferredItem<Item> BOMBER_SPAWN_EGG = ITEMS.register("bomber_spawn_egg",
            () -> new SpawnEggItem(
                    (net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.Mob>)
                            FoxRaidEntities.BOMBER_MAID.get(),
                    0xFFFFFF, 0xFFFFFF, new Item.Properties()));

    /** 弓手刷怪蛋。 */
    public static final DeferredItem<Item> ARCHER_SPAWN_EGG = ITEMS.register("archer_spawn_egg",
            () -> new ArcherEggItem(new Item.Properties()));

    /** 模组自己的创造模式物品栏。 */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                    .title(Component.translatable("itemGroup.foxraid"))
                    .icon(() -> new ItemStack(DEFUSE_SHEARS.get()))
                    .displayItems((params, output) -> {
                        output.accept(DEFUSE_SHEARS.get());
                        output.accept(RAIDER_SPAWN_EGG.get());
                        output.accept(BOMBER_SPAWN_EGG.get());
                        output.accept(ARCHER_SPAWN_EGG.get());
                    })
                    .build());

    private FoxRaidItems() {}
}