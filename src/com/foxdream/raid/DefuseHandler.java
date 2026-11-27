package com.foxdream.raid;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** 用拆弹剪右键自爆女仆，拆掉一个炸弹。 */
@EventBusSubscriber(modid = FoxRaid.MODID)
public final class DefuseHandler {

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST, receiveCanceled = true)
    public static void onInteractEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(event.getTarget() instanceof BomberMaidEntity bomber)) {
            return;
        }
        Player player = event.getEntity();
        ItemStack stack = player.getItemInHand(event.getHand() == null
                ? InteractionHand.MAIN_HAND : event.getHand());
        if (!stack.is(FoxRaidItems.DEFUSE_SHEARS.get())) {
            return;
        }
        event.setCanceled(true);

        if (bomber.isDefused()) {
            player.displayClientMessage(Component.literal("炸弹已经拆完了"), true);
            return;
        }

        boolean allDone = bomber.defuseOne();
        stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);

        if (!allDone) {
            player.displayClientMessage(Component.literal("拆掉一个，还剩一个！"), true);
            return;
        }

        int roll = player.getRandom().nextInt(100);
        if (roll < 45) {
            bomber.loseBomberProtection();
            // 投降后清掉身上所有效果（速度、虚弱、缓慢等都不该留着）
            bomber.removeAllEffects();
            com.github.JumDa5he.callresponse.compat.winefox.WineFoxSurrender.surrender(bomber);
            System.out.println("[FoxRaid] 自爆女仆投降，已清除全部效果");
            player.displayClientMessage(Component.literal("她自己投降了"), true);
            System.out.println("[FoxRaid] 拆弹结果：投降");
        } else if (roll < 75) {
            bomber.rearm();
            player.displayClientMessage(Component.literal("她又捡起了炸弹！"), true);
            System.out.println("[FoxRaid] 拆弹结果：重新装弹");
        } else {
            bomber.loseBomberProtection();
            bomber.setItemInHand(InteractionHand.MAIN_HAND,
                    new ItemStack(Items.IRON_SWORD));
            player.displayClientMessage(Component.literal("她扔了炸弹，拔剑冲了过来"), true);
            System.out.println("[FoxRaid] 拆弹结果：换近战");
        }
    }

    private DefuseHandler() {}
}