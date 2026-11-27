package com.foxdream.raid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * 自爆兵保护：除玩家和玩家的女仆外，其他生物不会主动打她、也打不出伤害。
 * 投降或转化为近战女仆后失效。
 */
@EventBusSubscriber(modid = FoxRaid.MODID)
public final class BomberProtectionHandler {

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewAboutToBeSetTarget() instanceof BomberMaidEntity bomber)
                || !bomber.isBomberProtected()) {
            return;
        }
        if (!isAllowedAttacker(event.getEntity())) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof BomberMaidEntity bomber)
                || !bomber.isBomberProtected()) {
            return;
        }
        if (!isAllowedAttacker(event.getSource().getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean isAllowedAttacker(Entity attacker) {
        if (attacker == null) {
            return false;
        }
        if (attacker instanceof Player) {
            return true;
        }
        if (attacker instanceof EntityMaid maid && !(maid instanceof RaiderMaidEntity)) {
            return maid.isTame() || maid.getOwnerUUID() != null;
        }
        return false;
    }

    private BomberProtectionHandler() {}
}