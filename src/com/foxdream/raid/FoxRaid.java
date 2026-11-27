package com.foxdream.raid;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForgeConfig;

@Mod(FoxRaid.MODID)
public class FoxRaid {
    public static final String MODID = "foxraid";

    public FoxRaid(IEventBus modEventBus, ModContainer modContainer) {
        FoxRaidEntities.TYPES.register(modEventBus);
        FoxRaidItems.ITEMS.register(modEventBus);
        FoxRaidItems.TABS.register(modEventBus);
        modContainer.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, FoxRaidConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            FoxRaidClient.registerConfigScreen(modContainer);
        }
        System.out.println("[FoxRaid] 袭击女仆 mod 已加载");
    }
}