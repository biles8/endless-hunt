package com.foxdream.raid;

import com.github.JumDa5he.callresponse.compat.outpost.entity.RevengeMaidEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 自爆女仆：头顶顶着一块 TNT，20 秒后必定爆炸。
 *
 * 继承普通袭击女仆，因此追击、导航、伤害放行、发光、食物全部沿用；
 * 只额外负责「炸弹」这一块。
 */
public class BomberMaidEntity extends RaiderMaidEntity {

    /** 引信 20 秒。 */
    private static final int FUSE_TICKS = 400;
    /** 被船之类困住超过 3 秒就提前引爆。 */
    private static final int VEHICLE_LIMIT = 60;

    private int fuse = FUSE_TICKS;
    private int tntCount = 1;
    private boolean detonated;
    private int stuckInVehicle;
    private net.minecraft.world.entity.Entity bombVisual;
    private boolean defused;
    /** 自爆状态下的保护：除玩家和玩家女仆外，谁都不能打她。 */
    private boolean bomberProtected = true;
    /** 拆完弹后就是普通单位：不再必死、也不再爆炸。 */
    private boolean mortal;
    /** 投降后被关在笼子里的累计 tick（8 分钟 = 9600）。 */
    private int cagedTicks;
    private static final int CAGE_CONVERT_TICKS = 9600;

    public BomberMaidEntity(EntityType<? extends RevengeMaidEntity> type, Level level) {
        super(type, level);
    }

    /** 背着炸弹时不近战（只负责贴上来引爆）；拆掉炸弹后就当普通女仆。 */
    @Override
    protected boolean canMelee() {
        return this.defused || this.mortal;
    }

    /** 2 格内就继续压上去（普通女仆是 3.5 格）。 */
    @Override
    protected double chaseStartSqr() {
        return (this.defused || this.mortal) ? super.chaseStartSqr() : 4.0D;
    }

    /** 一直贴到 1 格（普通女仆停在 3 格）。 */
    @Override
    protected double chaseStopSqr() {
        return (this.defused || this.mortal) ? super.chaseStopSqr() : 1.0D;
    }

    /** 自爆女仆允许投降（拆弹之后用得上）。 */
    @Override
    protected boolean allowsSurrender() {
        return true;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        MobSpawnType spawnType, SpawnGroupData spawnData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnData);
        this.tntCount = this.getRandom().nextInt(100) < 40 ? 2 : 1;
        this.fuse = FUSE_TICKS;

        // 生命值 20~40 随机
        if (this.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH) != null) {
            double hp = 20.0D + this.getRandom().nextInt(21);
            this.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(hp);
            this.setHealth((float) hp);
        }
        attachBombDisplay();
        // 背着炸弹走不快：缓慢 I（拆掉炸弹后移除）
        this.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,
                72000, 0, false, false));
        System.out.println("[FoxRaid] 自爆女仆 id=" + this.getId() + " TNT=" + this.tntCount);
        return data;
    }

    /* ---------- 头顶的 TNT ---------- */

    private void attachBombDisplay() {
        removeBombDisplay();
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        try {
            net.minecraft.world.entity.item.PrimedTnt tnt =
                    new net.minecraft.world.entity.item.PrimedTnt(
                            net.minecraft.world.entity.EntityType.TNT, serverLevel);
            tnt.setFuse(2000000);   // 几乎永不自爆，只用来显示
            tnt.moveTo(this.getX(), this.getY() + 1.1D, this.getZ(), 0.0F, 0.0F);
            if (serverLevel.addFreshEntity(tnt)) {
                tnt.startRiding(this, true);
                this.bombVisual = tnt;
            }
        } catch (Throwable t) {
            System.out.println("[FoxRaid] TNT 显示创建失败: " + t);
        }
    }
    private void removeBombDisplay() {
        if (this.bombVisual != null && !this.bombVisual.isRemoved()) {
            this.bombVisual.discard();
        }
        this.bombVisual = null;
    }

    /* ---------- 引信 ---------- */

    @Override
    protected void tickHunt() {
        if (!this.level().isClientSide() && !this.defused && !this.detonated) {
            this.fuse--;
            if (this.fuse <= 0) {
                detonate();
                return;
            }
            // 贴身 1.5 格内直接引爆（不再近战，只负责抱上来）
            Player nearby = this.level().getNearestPlayer(this, 1.5D);
            if (nearby != null && !nearby.isCreative() && !nearby.isSpectator() && nearby.isAlive()) {
                detonate();
                return;
            }
            // 被载具困住超过 3 秒，提前引爆
            if (this.isPassenger()) {
                this.stuckInVehicle++;
                if (this.stuckInVehicle >= VEHICLE_LIMIT) {
                    detonate();
                    return;
                }
            } else {
                this.stuckInVehicle = 0;
            }
            // 最后 5 秒冒烟提示（每 10 tick 一次）
            if (this.fuse <= 100 && this.fuse % 10 == 0) {
                this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 0.6F, 1.4F);
            }
        }
        super.tickHunt();
    }

    /** 爆炸：1 个 TNT 威力 3，2 个 5.5。 */
    private void detonate() {
        if (this.mortal || this.detonated) {
            return;
        }
        this.detonated = true;
        // 上一轮（1.5.4）是 2.0 / 3.0，这里保留 2/3
        float power = this.tntCount >= 2 ? 3.0F : 2.0F;
        ServerLevel level = (ServerLevel) this.level();

        // 先给范围内单位挂虚弱（含自己以外的敌友），再炸
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(power * 2.5D))) {
            if (target != this) {
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 1200, 1));
            }
        }

        level.explode(this, this.getX(), this.getY() + 0.5D, this.getZ(),
                power, Level.ExplosionInteraction.MOB);
        level.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.0F, 0.8F);

        buffAllies();
        removeBombDisplay();
        System.out.println("[FoxRaid] 自爆 id=" + this.getId() + " 威力=" + power);
        // 无论如何都会死：无视血量、护甲、回血
        this.setHealth(0.0F);
        this.kill();
    }

    /** 自爆或阵亡后：友军获得愤怒，我方女仆获得强化。 */
    private void buffAllies() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 center = this.position();
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(64.0D))) {
            if (other == this || !other.isAlive()) {
                continue;
            }
            if (other instanceof RaiderMaidEntity) {
                // 友军：力量 I + 速度 I + 回复 I，60 秒
                other.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 1200, 0));
                other.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 1200, 0));
                other.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 1200, 0));
            } else if (other instanceof Player) {
                // 玩家不吃这个 buff
                continue;
            } else if (other instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid maid
                    && (maid.isTame() || maid.getOwnerUUID() != null)) {
                // 我方女仆：力量 II + 速度 I，60 秒
                maid.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 1200, 1));
                maid.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 1200, 0));
            }
        }
    }

    /** 被玩家打死也要炸。 */
    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        if (this.mortal || this.defused) {
            super.die(source);
            return;
        }
        if (!this.detonated && this.level() instanceof ServerLevel) {
            detonate();
            return;
        }
        super.die(source);
    }

    /** 自爆女仆不掉落任何物品（含装备）。 */
    @Override
    protected void dropAllDeathLoot(ServerLevel level, net.minecraft.world.damagesource.DamageSource source) {
        // 故意留空
    }

    /** 拆弹：成功拆掉一层，返回是否全部拆完。 */
    public boolean defuseOne() {
        if (this.defused) {
            return false;
        }
        if (this.tntCount > 1) {
            this.tntCount--;
            System.out.println("[FoxRaid] 拆掉一个 TNT，剩余=" + this.tntCount);
            return false;
        }
        this.defused = true;
        this.mortal = true;
        this.tntCount = 0;
        this.fuse = Integer.MAX_VALUE;
        removeBombDisplay();
        this.removeEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN);
        // 拆掉炸弹的代价换来一口气：速度 I 1 分钟，但举炸弹举累了，虚弱 I 1 分钟
        this.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED,
                1200, 0, false, false));
        this.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS,
                1200, 0, false, false));
        System.out.println("[FoxRaid] 炸弹已拆除 id=" + this.getId() + "（缓慢已移除）");
        return true;
    }

    /** 拆弹后又捡回炸弹，重新开始倒计时。 */
    public void rearm() {
        this.defused = false;
        this.mortal = false;
        this.detonated = false;
        this.tntCount = 1;
        this.fuse = FUSE_TICKS;
        this.stuckInVehicle = 0;
        attachBombDisplay();
        this.removeEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED);
        this.removeEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
        this.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,
                72000, 0, false, false));
    }

    /** 是否还处于「自爆兵保护」状态。 */
    public boolean isBomberProtected() {
        return this.bomberProtected;
    }

    /** 投降、或转化为近战袭击女仆后，失去保护。 */
    public void loseBomberProtection() {
        this.bomberProtected = false;
        System.out.println("[FoxRaid] 自爆女仆失去保护 id=" + this.getId());
    }
    /** 每 tick 推进关押进度（投降后 AI 被关，仍需要这段生效）。 */
    @Override
    public void aiStep() {
        super.aiStep();
        if (!this.level().isClientSide()) {
            tickCageProgress();
            // 投降状态下不该保留任何效果（速度、虚弱、缓慢都清掉）
            if (!this.level().isClientSide()) {
                try {
                    if (com.github.JumDa5he.callresponse.compat.winefox.WineFoxSurrender.isSurrendered(this)
                            && !this.getActiveEffects().isEmpty()) {
                        this.removeAllEffects();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }


    /**
     * 投降 + 被关在暗铁笼里满 10 分钟 → 转变成普通的野生车万女仆。
     * 血量 20、好感 0。
     */
    private void tickCageProgress() {
        boolean surrendered = false;
        try {
            surrendered = com.github.JumDa5he.callresponse.compat.winefox.WineFoxSurrender.isSurrendered(this);
        } catch (Throwable ignored) {
        }
        if (!surrendered || !isInsideCage()) {
            this.cagedTicks = 0;
            return;
        }
        this.cagedTicks++;
        if (this.cagedTicks < CAGE_CONVERT_TICKS) {
            return;
        }
        this.cagedTicks = 0;
        convertToWildMaid();
    }

    private boolean isInsideCage() {
        net.minecraft.core.BlockPos pos = this.blockPosition();
        for (int dy = -1; dy <= 2; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    var state = this.level().getBlockState(pos.offset(dx, dy, dz));
                    var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (id != null && "callresponse:dark_iron_cage".equals(id.toString())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void convertToWildMaid() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        try {
            EntityType<?> type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .get(net.minecraft.resources.ResourceLocation.parse("touhou_little_maid:maid"));
            var created = type.create(level);
            if (!(created instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid maid)) {
                return;
            }
            maid.moveTo(this.getX(), this.getY(), this.getZ(), this.getYRot(), 0.0F);
            maid.setModelId(this.getModelId());
            maid.setTame(false, false);
            maid.setFavorability(0);
            if (maid.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH) != null) {
                maid.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(20.0D);
            }
            maid.setHealth(20.0F);
            level.addFreshEntity(maid);
            System.out.println("[FoxRaid] 关押满 8 分钟，转化为野生女仆 id=" + this.getId());
            this.discard();
        } catch (Throwable t) {
            System.out.println("[FoxRaid] 转化野生女仆失败: " + t);
        }
    }

    /** 拆完弹后是否已经是普通单位（不再必死）。 */
    public boolean isMortal() {
        return this.mortal;
    }

    public boolean isDefused() {
        return this.defused;
    }

    public int tntCount() {
        return this.tntCount;
    }
}
