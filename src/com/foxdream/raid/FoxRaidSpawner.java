package com.foxdream.raid;

import com.github.JumDa5he.callresponse.compat.winefox.WineFoxEntity;
import com.github.JumDa5he.callresponse.compat.winefox.WineFoxFaction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** 在指定中心周围生成一场袭击。指令和自动触发共用。 */
public final class FoxRaidSpawner {

    public static final String FOX_ID = "callresponse:corrupted_wine_fox";
    public static final String MAID_ID = "foxraid:raider_maid";

    /** 女仆的生成环：远，玩家能看到她们压过来。 */
    private static final double MAID_MIN = 95.0D;
    private static final double MAID_MAX = 105.0D;
    /**
     * 入魔的生成环：必须靠近。
     * 入魔的索敌半径写死在 32 格（WineFoxEntity.SEARCH_RANGE），
     * 生成在 100 格外它根本看不到玩家，只会站着。
     */
    private static final double FOX_MIN = 26.0D;
    private static final double FOX_MAX = 31.0D;

    /** @return 实际生成数量 */
    public static int spawn(ServerLevel level, Vec3 base, int count, int foxesWanted) {
        int foxes = 0;
        int maids = 0;
        int archers = 0;
        // 开局读一次玩家的恶意等级，给这一波定个封顶难度
        int malice = 0;
        try {
            net.minecraft.world.entity.player.Player ref =
                    level.getNearestPlayer(base.x, base.y, base.z, 128.0D, false);
            if (ref != null) {
                malice = Math.max(0, Math.min(20,
                        com.github.JumDa5he.callresponse.compat.winefox.WineFoxPotions.getMaliceLevel(ref)));
            }
        } catch (Throwable t) {
            System.out.println("[FoxRaid] 读取恶意等级失败: " + t);
        }
        double scale = 1.0D + malice * 0.06D;

        List<Entity> spawned = new ArrayList<>();
        List<RaiderMaidEntity> maidsSpawned = new ArrayList<>();
        WineFoxEntity foxEntity = null;

        for (int i = 0; i < count; i++) {
            boolean wantFox;
            if (foxesWanted >= 0) {
                wantFox = foxes < foxesWanted;
            } else {
                wantFox = foxes < Math.max(1, FoxRaidConfig.MAX_FOXES.get())
                        && i < count - 1
                        && level.random.nextInt(100) < FoxRaidConfig.FOX_CHANCE.get();
            }

            if (wantFox) {
                BlockPos pos = ringPos(level, base, FOX_MIN, FOX_MAX);
                Entity e = summon(level, FOX_ID, pos, false);
                if (e != null) {
                    foxes++;
                    spawned.add(e);
                    if (e instanceof WineFoxEntity fox) {
                        foxEntity = fox;
                    }
                    continue;
                }
            }

            BlockPos pos = ringPos(level, base, MAID_MIN, MAID_MAX);
            boolean archer = archers < Math.max(1, FoxRaidConfig.MAX_ARCHERS.get())
                    && maids > 0
                    && level.random.nextInt(100) < FoxRaidConfig.ARCHER_CHANCE.get();
            Entity e = summon(level, MAID_ID, pos, archer);
            if (e != null) {
                maids++;
                if (archer) {
                    archers++;
                }
                spawned.add(e);
                if (e instanceof RaiderMaidEntity maid) {
                    maidsSpawned.add(maid);
                    applyMaliceScaling(maid, scale);
                }
            }
        }

        // 生成时就按 UUID 绑定，不依赖距离（女仆在 100 格外，狐狸在 30 格内）
        if (foxEntity != null) {
            for (RaiderMaidEntity maid : maidsSpawned) {
                try {
                    WineFoxFaction.bind(foxEntity, maid);
                } catch (Throwable t) {
                    System.out.println("[FoxRaid] 绑定失败: " + t);
                }
            }
        }

        System.out.println("[FoxRaid] 生成完成 入魔=" + foxes + " 女仆=" + maids
                + " 弓手=" + archers + " 恶意等级=" + malice + " 加成=" + String.format("%.0f", scale * 100) + "%");
        FoxRaidManager.start(level, spawned, maids, foxes);
        return maids + foxes;
    }

    /** 在指定位置生成一只弓手（刷怪蛋用）。 */
    public static Entity spawnArcherAt(ServerLevel level, BlockPos pos) {
        return summon(level, MAID_ID, pos, true);
    }

    /** 在玩家附近生成一个强制弓手（测试用）。 */
    public static Entity spawnArcher(ServerLevel level, Vec3 base) {
        BlockPos pos = ringPos(level, base, 20.0D, 24.0D);
        Entity e = summon(level, "foxraid:raider_maid", pos, true);
        if (e != null) {
            System.out.println("[FoxRaid] 测试弓手已生成 @ " + pos);
        }
        return e;
    }

    /** 在玩家附近生成一个自爆女仆。 */
    public static Entity spawnBomber(ServerLevel level, Vec3 base) {
        BlockPos pos = ringPos(level, base, 20.0D, 22.0D);
        Entity e = summon(level, "foxraid:bomber_maid", pos, false);
        if (e != null) {
            System.out.println("[FoxRaid] 自爆女仆已出动 @ " + pos);
        }
        return e;
    }

    /** 按恶意等级放大攻击，并把生命值统一减半（原来 90~100 点纯生存太难打）。 */
    private static void applyMaliceScaling(RaiderMaidEntity maid, double scale) {
        try {
            double eff = Math.max(1.0D, Math.min(scale, 2.2D));
            var hpAttr = maid.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            var atkAttr = maid.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            if (hpAttr != null) {
                double hp = hpAttr.getBaseValue() * eff * 0.5D;
                hpAttr.setBaseValue(hp);
                maid.setHealth((float) hp);
            }
            if (atkAttr != null) {
                atkAttr.setBaseValue(atkAttr.getBaseValue() * eff);
            }
        } catch (Throwable t) {
            System.out.println("[FoxRaid] 恶意加成失败: " + t);
        }
    }

    public static int randomCount(ServerLevel level) {
        return 6 + level.random.nextInt(7);   // 6~12
    }

    private static BlockPos ringPos(ServerLevel level, Vec3 base, double min, double max) {
        double angle = level.random.nextDouble() * Math.PI * 2.0D;
        double dist = min + level.random.nextDouble() * (max - min);
        double x = base.x + Math.cos(angle) * dist;
        double z = base.z + Math.sin(angle) * dist;
        BlockPos column = BlockPos.containing(x, base.y, z);
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
    }

    private static Entity summon(ServerLevel level, String typeId, BlockPos pos, boolean archer) {
        ResourceLocation id = ResourceLocation.tryParse(typeId);
        if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            System.out.println("[FoxRaid] 生成失败：找不到实体类型 " + typeId);
            return null;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
        Entity entity = type.create(level);
        if (entity == null) {
            System.out.println("[FoxRaid] 生成失败：create 返回 null " + typeId);
            return null;
        }
        entity.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D,
                level.random.nextFloat() * 360.0F, 0.0F);
        if (entity instanceof net.minecraft.world.entity.Mob mob) {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.COMMAND, null);
        }
        if (entity instanceof net.minecraft.world.entity.Mob mob
                && mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) != null) {
            mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(4.5D);
        }
        if (archer && entity instanceof RaiderMaidEntity maid) {
            maid.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
            maid.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, 32));
        }
        if (!level.addFreshEntity(entity)) {
            return null;
        }
        return entity;
    }

    private FoxRaidSpawner() {}
}
