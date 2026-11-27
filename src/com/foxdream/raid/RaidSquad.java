package com.foxdream.raid;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 队伍跟随：记录「最近一次锁定玩家的袭击女仆」和她看到的位置，
 * 让还没发现玩家的同伴朝那个位置靠拢，避免各自乱走。
 *
 * 数据是全局单例的，因为同一时间只会有一次袭击（由 FoxRaidManager 管理）。
 */
public final class RaidSquad {

    /** 集合点信息的有效期：30 秒。过期后同伴不再追这个点。 */
    private static final int VALID_TICKS = 600;

    private static UUID leaderId;
    private static Vec3 rally;
    private static long stamp = Long.MIN_VALUE;
    private static Level raidDim;

    /** 某只女仆锁定了目标，把她的位置登记为集合点。 */
    public static void report(RaiderMaidEntity who, Vec3 point) {
        if (who.level().isClientSide() || point == null) {
            return;
        }
        leaderId = who.getUUID();
        rally = point;
        stamp = who.level().getGameTime();
        raidDim = who.level();
    }

    /** 取当前集合点；没有、过期、或不在同一维度时返回 null。 */
    public static Vec3 rally(Level level) {
        if (rally == null || raidDim != level) {
            return null;
        }
        if (level.getGameTime() - stamp > VALID_TICKS) {
            reset();
            return null;
        }
        return rally;
    }

    public static UUID leader() {
        return leaderId;
    }

    /** 清空（袭击开始 / 结束时调用）。 */
    public static void reset() {
        leaderId = null;
        rally = null;
        stamp = Long.MIN_VALUE;
        raidDim = null;
    }

    private RaidSquad() {}
}
