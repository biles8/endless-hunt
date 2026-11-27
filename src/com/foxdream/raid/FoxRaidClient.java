package com.foxdream.raid;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.EntityMaidRenderer;

import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@EventBusSubscriber(modid = FoxRaid.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FoxRaidClient {

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FoxRaidEntities.RAIDER_MAID.get(), EntityMaidRenderer::new);
        event.registerEntityRenderer(FoxRaidEntities.BOMBER_MAID.get(), EntityMaidRenderer::new);
    }

    /** 让模组列表里的“配置”按钮可用。 */
    public static void registerConfigScreen(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (IConfigScreenFactory) (mod, parent) -> (Screen) new ConfigurationScreen(mod, parent));
    }

    private FoxRaidClient() {}
}