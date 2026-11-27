package com.foxdream.raid;

import com.github.JumDa5he.callresponse.compat.outpost.entity.RevengeMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

@EventBusSubscriber(modid = FoxRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class FoxRaidEntities {
    public static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, FoxRaid.MODID);

    public static final Supplier<EntityType<RaiderMaidEntity>> RAIDER_MAID = TYPES.register("raider_maid",
            () -> EntityType.Builder.of(RaiderMaidEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.5F).clientTrackingRange(10).build("foxraid:raider_maid"));

    public static final Supplier<EntityType<BomberMaidEntity>> BOMBER_MAID = TYPES.register("bomber_maid",
            () -> EntityType.Builder.of(BomberMaidEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.5F).clientTrackingRange(10).build("foxraid:bomber_maid"));

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(RAIDER_MAID.get(), EntityMaid.createAttributes().build());
        event.put(BOMBER_MAID.get(), EntityMaid.createAttributes().build());
    }

    private FoxRaidEntities() {}
}