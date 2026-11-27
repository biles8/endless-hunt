package com.foxdream.raid;

import net.neoforged.neoforge.common.ModConfigSpec;

/** 可在游戏内配置界面修改的参数。 */
public final class FoxRaidConfig {

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue HUNT_RANGE;
    /** 近战伤害被其他模组取消时，是否放行（只针对本模组的袭击女仆）。 */
    public static final ModConfigSpec.BooleanValue MELEE_BYPASS;

    public static final ModConfigSpec.IntValue FOX_CHANCE;
    public static final ModConfigSpec.IntValue MAX_FOXES;
    public static final ModConfigSpec.IntValue ARCHER_CHANCE;
    public static final ModConfigSpec.IntValue MAX_ARCHERS;
    public static final ModConfigSpec.BooleanValue AUTO_ENABLED;
    public static final ModConfigSpec.IntValue AUTO_INTERVAL_DAYS;
    public static final ModConfigSpec.IntValue AUTO_CHANCE;
    public static final ModConfigSpec.IntValue AUTO_PROTECTION_DAYS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("袭击女仆").push("raid");

        HUNT_RANGE = b.comment("索敌半径（格）")
                .defineInRange("huntRange", 160.0D, 16.0D, 512.0D);

        MELEE_BYPASS = b.comment("其他模组取消近战伤害时放行（只针对袭击女仆）")
                .define("meleeBypass", true);
        FOX_CHANCE = b.comment("每只女仆变成入魔的概率（%）")
                .defineInRange("foxChance", 10, 0, 100);
        MAX_FOXES = b.comment("一场最多几只入魔")
                .defineInRange("maxFoxes", 2, 0, 8);
        ARCHER_CHANCE = b.comment("每只女仆当弓手的概率（%）")
                .defineInRange("archerChance", 35, 0, 100);
        MAX_ARCHERS = b.comment("一场最多几个弓手")
                .defineInRange("maxArchers", 2, 0, 8);

        b.pop();
        b.comment("自动袭击").push("auto");
        AUTO_ENABLED = b.comment("是否自动触发突袭")
                .define("enabled", true);
        AUTO_INTERVAL_DAYS = b.comment("每隔几个游戏日判定一次")
                .defineInRange("intervalDays", 5, 1, 100);
        AUTO_CHANCE = b.comment("每次判定的触发概率（%）")
                .defineInRange("chance", 20, 0, 100);
        AUTO_PROTECTION_DAYS = b.comment("开局保护期（游戏日），这段时间内不会自动触发")
                .defineInRange("protectionDays", 10, 0, 365);
        b.pop();

        SPEC = b.build();
    }

    private FoxRaidConfig() {}
}
