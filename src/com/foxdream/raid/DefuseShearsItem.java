package com.foxdream.raid;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 拆弹剪：不可附魔。 */
public class DefuseShearsItem extends Item {

    public DefuseShearsItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }
}