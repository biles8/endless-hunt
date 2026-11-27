package com.foxdream.raid;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.bossevents.CustomBossEvent;
import net.minecraft.server.bossevents.CustomBossEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 一场袭击的进度管理：来袭提示 + 血条（剩余数量）+ 结束播报。
 */
@EventBusSubscriber(modid = FoxRaid.MODID)
public final class FoxRaidManager {

    private static final ResourceLocation BAR_ID =
            ResourceLocation.fromNamespaceAndPath(FoxRaid.MODID, "raid");

    private static final Set<UUID> MEMBERS = new LinkedHashSet<>();
    private static ServerLevel raidLevel;
    private static int total;
    private static boolean active;
    private static int debugTicks;
    /** 本场是否已经派出过自爆女仆。 */
    private static boolean bomberUsed;

    /** 自爆女仆也计入存活名单与血条。 */
    public static void registerMember(Entity entity) {
        if (entity != null) {
            MEMBERS.add(entity.getUUID());
            total++;
        }
    }

    /* ---------- 自动触发 ---------- */
    private static boolean autoEnabled = true;
    /** 下一次检查的天数（-1 表示还没初始化）。 */
    private static long nextAutoDay = -1L;

    /* ---------- 预警倒计时 ---------- */
    private static ServerLevel pendingLevel;
    private static net.minecraft.world.phys.Vec3 pendingBase;
    private static int pendingCount;
    private static int pendingFoxes;
    private static int pendingTicks;
    private static final int WARN_TICKS = 200;   // 10 秒

    /** 预约一场袭击：先预警 10 秒，再生成。 */
    public static void schedule(ServerLevel level, net.minecraft.world.phys.Vec3 base, int count, int foxes) {
        if (!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            return;
        }
        pendingLevel = level;
        pendingBase = base;
        pendingCount = count;
        pendingFoxes = foxes;
        pendingTicks = WARN_TICKS;
        MinecraftServer server = level.getServer();
        if (server != null) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("[袭击] 远处传来了脚步声……10 秒后抵达"), false);
        }
    }
    private static final int AUTO_INTERVAL_DAYS = 5;
    private static final int AUTO_CHANCE = 20;

    public static boolean isAutoEnabled() { return autoEnabled; }

    public static void setAutoEnabled(boolean on) {
        autoEnabled = on;
        if (!on) {
            nextAutoDay = -1L;
        }
    }

    /** 开始一场袭击。 */
    public static void start(ServerLevel level, Iterable<Entity> spawned, int maids, int foxes) {
        RaidSquad.reset();
        MEMBERS.clear();
        for (Entity e : spawned) {
            MEMBERS.add(e.getUUID());
        }
        raidLevel = level;
        total = MEMBERS.size();
        active = total > 0;
        debugTicks = 0;
        bomberUsed = false;
        if (!active) {
            return;
        }

        MinecraftServer server = level.getServer();
        if (server == null) {
            return;
        }

        CustomBossEvent bar = createBar(server);
        bar.setMax(total);
        bar.setValue(total);
        bar.setVisible(true);
        System.out.println("[FoxRaid] 血条创建 total=" + total
                + " 玩家=" + bar.getPlayers().size()
                + " 可见=" + bar.isVisible());

        server.getPlayerList().broadcastSystemMessage(
                Component.literal("[袭击] 复仇女仆朝你压过来了（共 " + total + " 只，其中入魔 " + foxes + " 只）"),
                false);
    }

    private static CustomBossEvent createBar(MinecraftServer server) {
        CustomBossEvents events = server.getCustomBossEvents();
        CustomBossEvent existing = events.get(BAR_ID);
        if (existing != null) {
            events.remove(existing);
        }
        CustomBossEvent bar = events.create(BAR_ID, Component.literal("复仇女仆突袭"));
        bar.setColor(BossEvent.BossBarColor.RED);
        bar.setOverlay(BossEvent.BossBarOverlay.NOTCHED_10);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            bar.addPlayer(player);
        }
        return bar;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (pendingTicks > 0) {
            pendingTicks--;
            if (pendingTicks == 100) {
                event.getServer().getPlayerList().broadcastSystemMessage(
                        Component.literal("[袭击] 5 秒"), false);
            }
            if (pendingTicks == 0) {
                firePending(event.getServer());
            }
        }
        autoTick(event);
        if (!active || raidLevel == null) {
            cleanupStrayBar(event.getServer());
            return;
        }
        MinecraftServer server = raidLevel.getServer();
        if (server == null) {
            return;
        }

        int alive = 0;
        for (UUID id : MEMBERS) {
            Entity e = raidLevel.getEntity(id);
            if (e == null) {
                // 区块没加载：她还在世界里，不能当成死了
                alive++;
                continue;
            }
            if (e.isRemoved() || !e.isAlive()) {
                continue;
            }
            // 投降只是暂时的（入魔死了会触发，我们每 10 tick 撤销一次），
            // 所以这里仍然算存活；真正的死亡由 LivingDeathEvent 移出名单。
            alive++;
        }

        CustomBossEvents events = server.getCustomBossEvents();
        CustomBossEvent bar = events.get(BAR_ID);
        if (bar != null) {
            bar.setMax(Math.max(1, total));
            bar.setValue(alive);
            // 新加入的玩家也能看到
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!bar.getPlayers().contains(player)) {
                    bar.addPlayer(player);
                }
            }
        }

        if (debugTicks < 5) {
            debugTicks++;
            System.out.println("[FoxRaid] 血条刷新 alive=" + alive + "/" + total
                    + " bar=" + (bar != null) + " 可见=" + (bar != null && bar.isVisible()));
        }

        // 只剩 1~2 只时，有概率派出一只自爆女仆
        if (!bomberUsed && alive > 0 && alive <= 2 && raidLevel != null) {
            ServerPlayer nearest = null;
            double best = Double.MAX_VALUE;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.level() == raidLevel && !p.isCreative() && !p.isSpectator()) {
                    for (UUID id : MEMBERS) {
                        Entity member = raidLevel.getEntity(id);
                        if (member != null) {
                            double d = member.distanceToSqr(p);
                            if (d < best) {
                                best = d;
                                nearest = p;
                            }
                            break;
                        }
                    }
                }
            }
            if (nearest != null && raidLevel.getRandom().nextInt(100) < 40) {
                bomberUsed = true;
                Entity bomber = FoxRaidSpawner.spawnBomber(raidLevel, nearest.position());
                // 自爆女仆是按概率额外刷出的，不计入袭击总数与血条
                System.out.println("[FoxRaid] 自爆女仆已出动（不计入袭击总数）");
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("[袭击] 有什么东西在靠近……"), false);
            }
        }

        if (alive <= 0) {
            active = false;
            RaidSquad.reset();
            MEMBERS.clear();
            CustomBossEvent done = events.get(BAR_ID);
            if (done != null) {
                done.setVisible(false);
                for (ServerPlayer p : new java.util.ArrayList<>(done.getPlayers())) {
                    done.removePlayer(p);
                }
                events.remove(done);
            }
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("[袭击] 结束了"), false);
        }
    }

    /** 成员死亡：立刻移出名单，不依赖区块是否加载。 */
    @SubscribeEvent
    public static void onMemberDeath(
            net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!active) {
            return;
        }
        if (MEMBERS.remove(event.getEntity().getUUID())) {
            System.out.println("[FoxRaid] 成员死亡移除 剩余名单=" + MEMBERS.size());
        }
    }

    /** 判断一个实体是否已经投降（投降后不再算作敌人）。 */
    private static boolean isSurrenderedMaid(Entity entity) {
        if (!(entity instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid maid)) {
            return false;
        }
        try {
            return com.github.JumDa5he.callresponse.compat.winefox.WineFoxSurrender.isSurrendered(maid);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 倒计时结束：真正生成 + 号角。 */
    private static void firePending(MinecraftServer server) {
        if (pendingLevel == null || pendingBase == null) {
            return;
        }
        ServerLevel level = pendingLevel;
        net.minecraft.world.phys.Vec3 base = pendingBase;
        int count = pendingCount;
        int foxes = pendingFoxes;
        pendingLevel = null;
        pendingBase = null;

        FoxRaidSpawner.spawn(level, base, count, foxes);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level() == level) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        net.minecraft.sounds.SoundEvents.RAID_HORN,
                        net.minecraft.sounds.SoundSource.HOSTILE, 1.0F, 1.0F);
            }
        }
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("[袭击] 她们来了！"), false);
    }

    /** 每 5 个游戏日掷一次 20%。 */
    private static void autoTick(ServerTickEvent.Post event) {
        if (!FoxRaidConfig.AUTO_ENABLED.get() || active) {
            return;
        }
        MinecraftServer server = event.getServer();
        ServerLevel overworld = server.overworld();
        if (overworld == null) {
            return;
        }
        long day = overworld.getGameTime() / 24000L;

        // 开局保护期：前几天完全不判定
        long protectionEnd = FoxRaidConfig.AUTO_PROTECTION_DAYS.get();
        if (day < protectionEnd) {
            return;
        }
        if (nextAutoDay < 0L) {
            nextAutoDay = Math.max(day + FoxRaidConfig.AUTO_INTERVAL_DAYS.get(), protectionEnd);
            return;
        }
        if (day < nextAutoDay) {
            return;
        }
        nextAutoDay = day + FoxRaidConfig.AUTO_INTERVAL_DAYS.get();
        if (overworld.getRandom().nextInt(100) >= FoxRaidConfig.AUTO_CHANCE.get()) {
            return;
        }

        // 随机挑一个生存玩家作为中心
        java.util.List<ServerPlayer> candidates = new java.util.ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isCreative() && !player.isSpectator() && player.isAlive()
                    && player.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
                candidates.add(player);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        ServerPlayer target = candidates.get(overworld.getRandom().nextInt(candidates.size()));
        ServerLevel level = (ServerLevel) target.level();

        int count = FoxRaidSpawner.randomCount(level);
        System.out.println("[FoxRaid] 自动触发 raid day=" + day + " count=" + count);
        schedule(level, target.position(), count, -1);
    }

    /** 没有进行中的袭击时，清掉可能残留的血条。 */
    private static void cleanupStrayBar(MinecraftServer server) {
        if (server == null) {
            return;
        }
        CustomBossEvents events = server.getCustomBossEvents();
        CustomBossEvent stray = events.get(BAR_ID);
        if (stray == null) {
            return;
        }
        stray.setVisible(false);
        for (ServerPlayer p : new java.util.ArrayList<>(stray.getPlayers())) {
            stray.removePlayer(p);
        }
        events.remove(stray);
        System.out.println("[FoxRaid] 清理残留血条");
    }

    /** 手动清除（配合 /foxraid clear）。 */
    public static void stop(MinecraftServer server) {
        active = false;
        MEMBERS.clear();
        if (server != null) {
            CustomBossEvents events = server.getCustomBossEvents();
            CustomBossEvent bar = events.get(BAR_ID);
            if (bar != null) {
                events.remove(bar);
            }
        }
    }

    private FoxRaidManager() {}
}
