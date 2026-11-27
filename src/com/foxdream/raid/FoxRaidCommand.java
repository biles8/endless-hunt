package com.foxdream.raid;

import com.mojang.brigadier.arguments.IntegerArgumentType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /foxraid spawn [总数] [入魔数]
 * /foxraid archer       生成 1 只强制弓手（方便测试）
 * /foxraid bomber       在 20 格外生成 1 只自爆女仆（方便测试）
 * /foxraid clear
 * /foxraid auto on|off
 */
@EventBusSubscriber(modid = FoxRaid.MODID)
public final class FoxRaidCommand {

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var foxesArg = Commands.argument("foxes", IntegerArgumentType.integer(0, 8))
                .executes(ctx -> spawnRaid(ctx.getSource(),
                        IntegerArgumentType.getInteger(ctx, "count"),
                        IntegerArgumentType.getInteger(ctx, "foxes")));

        var countArg = Commands.argument("count", IntegerArgumentType.integer(1, 32))
                .executes(ctx -> spawnRaid(ctx.getSource(),
                        IntegerArgumentType.getInteger(ctx, "count"), -1))
                .then(foxesArg);

        var spawnArg = Commands.literal("spawn")
                .executes(ctx -> spawnRaid(ctx.getSource(), 8, -1))
                .then(countArg);

        var archerArg = Commands.literal("archer").executes(ctx -> spawnOne(ctx.getSource(), true));
        var bomberArg = Commands.literal("bomber").executes(ctx -> spawnOne(ctx.getSource(), false));

        var clearArg = Commands.literal("clear").executes(ctx -> clearAll(ctx.getSource()));

        var autoArg = Commands.literal("auto")
                .executes(ctx -> toggleAuto(ctx.getSource()))
                .then(Commands.literal("on").executes(ctx -> setAuto(ctx.getSource(), true)))
                .then(Commands.literal("off").executes(ctx -> setAuto(ctx.getSource(), false)));

        event.getDispatcher().register(
                Commands.literal("foxraid")
                        .requires(src -> src.hasPermission(2))
                        .then(spawnArg)
                        .then(archerArg)
                        .then(bomberArg)
                        .then(clearArg)
                        .then(autoArg));
    }

    private static int spawnRaid(CommandSourceStack source, int count, int foxesWanted) {
        ServerLevel level = source.getLevel();
        if (!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            source.sendFailure(Component.literal("[FoxRaid] 突袭只在主世界生效"));
            return 0;
        }
        FoxRaidManager.schedule(level, source.getPosition(), count, foxesWanted);
        source.sendSuccess(() -> Component.literal("[FoxRaid] 已预约袭击，10 秒后抵达"), false);
        return count;
    }

    /** 立即生成 1 只弓手或自爆女仆，方便单独测试。 */
    private static int spawnOne(CommandSourceStack source, boolean archer) {
        ServerLevel level = source.getLevel();
        if (!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            source.sendFailure(Component.literal("[FoxRaid] 只在主世界生效"));
            return 0;
        }
        Entity spawned;
        if (archer) {
            spawned = FoxRaidSpawner.spawnArcher(level, source.getPosition());
        } else {
            spawned = FoxRaidSpawner.spawnBomber(level, source.getPosition());
        }
        if (spawned == null) {
            source.sendFailure(Component.literal("[FoxRaid] 生成失败，看日志"));
            return 0;
        }
        final String what = archer ? "弓手" : "自爆女仆";
        source.sendSuccess(() -> Component.literal("[FoxRaid] 已生成 1 只" + what), false);
        return 1;
    }

    private static int clearAll(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        int removed = 0;
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof RaiderMaidEntity) {
                entity.discard();
                removed++;
            }
        }
        FoxRaidManager.stop(source.getServer());
        final int n = removed;
        source.sendSuccess(() -> Component.literal("[FoxRaid] 已清理 " + n + " 只袭击女仆"), false);
        System.out.println("[FoxRaid] clear: " + n);
        return n;
    }

    private static int setAuto(CommandSourceStack source, boolean on) {
        FoxRaidManager.setAutoEnabled(on);
        source.sendSuccess(() -> Component.literal("[FoxRaid] 自动袭击：" + (on ? "开启" : "关闭")), false);
        return on ? 1 : 0;
    }

    private static int toggleAuto(CommandSourceStack source) {
        return setAuto(source, !FoxRaidManager.isAutoEnabled());
    }

    private FoxRaidCommand() {}
}
