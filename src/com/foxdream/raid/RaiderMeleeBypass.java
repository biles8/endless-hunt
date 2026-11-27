package com.foxdream.raid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * 只放行「本模组的袭击女仆 → 玩家/玩家女仆」的近战伤害。
 *
 * 背景：车万女仆/关爱系统等会取消女仆对玩家的伤害，
 * 导致袭击女仆近战完全打不掉血（弓箭因为伤害来源是投射物，不受影响）。
 * 这里只做「取消 → 放行」这一件事，不做伤害补正，也不改伤害数值。
 * 可以用配置 raid.meleeBypass=false 关掉。
 */
@EventBusSubscriber(modid = FoxRaid.MODID)
public final class RaiderMeleeBypass {

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!FoxRaidConfig.MELEE_BYPASS.get()) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof RaiderMaidEntity)) {
            return;
        }
        Entity victim = event.getEntity();
        boolean validVictim = victim instanceof Player
                || (victim instanceof EntityMaid maid
                        && !(maid instanceof RaiderMaidEntity)
                        && (maid.isTame() || maid.getOwnerUUID() != null));
        if (!validVictim) {
            return;
        }
        if (event.isCanceled()) {
            event.setCanceled(false);
            System.out.println("[FoxRaid] 放行近战伤害 attacker=" + attacker.getId()
                    + " victim=" + victim.getType() + " amount=" + event.getAmount());
        }
    }

    private RaiderMeleeBypass() {}
}