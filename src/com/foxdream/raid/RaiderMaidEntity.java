package com.foxdream.raid;

import com.github.JumDa5he.callresponse.compat.outpost.entity.RevengeMaidEntity;
import com.github.JumDa5he.callresponse.compat.winefox.WineFoxEntity;
import com.github.JumDa5he.callresponse.compat.winefox.WineFoxFaction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 袭击女仆：完全绕开目标系统，自己走、自己打。
 */
public class RaiderMaidEntity extends RevengeMaidEntity {

    private static final double HUNT_RANGE = 160.0D;
    private static final double BIND_RANGE = 48.0D;
    private static final double ATTACK_RANGE_SQR = 12.25D;   // 3.5 格
    private int lastAttackTick = -100;
    /** 迟滞状态：true=追击中，false=已在攻击距离内。 */
    private boolean chasing = false;
    /** 远程射手：出生时由命令打标记，拿弓放箭。 */
    private static final String RANGED_TAG = "FoxRaidRanged";
    private int lastShotTick = -100;
    /** 被其他生物攻击时的优先目标。 */
    private LivingEntity retaliateTarget;
    private int retaliateUntil;
    /** 待在出生点附近时的巡视目标。 */
    private net.minecraft.core.BlockPos patrolTarget;
    private int patrolUntil;
    /** 携带的食物数量（面包 / 金苹果）。 */
    private int foodBread = -1;
    private int foodGolden;
    /** 进食动画剩余 tick。 */
    private int eatTicks;
    /** 两次进食之间的间隔 tick（160 = 8 秒）。 */
    private int eatCooldown;
    private boolean eatingGolden;
    private net.minecraft.world.item.ItemStack eatRestore;
    /** 被挡住累计 tick。超过 200（10 秒）就拆挡路方块。 */
    private int stuckTicks;
    private net.minecraft.core.BlockPos lastStuckPos;
    /** 正在挖的方块与进度。 */
    private net.minecraft.core.BlockPos breakPos;
    private float breakProgress;
    /** 被船/载具困住的累计 tick。 */
    private int vehicleTicks;
    private static final int MAX_VEHICLE_TICKS = 300;   // 15 秒
    private static final int RETALIATE_TICKS = 400;
    private static final int SHOT_INTERVAL = 35;
    private static final double CHASE_START_SQR = 12.25D;   // 3.5 格以上开始追
    private static final double CHASE_STOP_SQR = 9.0D;      // 3.0 格以内停下
    /** 挥刀距离：超出这个距离不出手，避免空挥。 */
    private static final double SWING_REACH_SQR = 9.0D;
    /** 两次近战之间的间隔 tick（30 = 1.5 秒）。 */
    private static final int MELEE_INTERVAL = 30;

    public RaiderMaidEntity(EntityType<? extends RevengeMaidEntity> type, Level level) {
        super(type, level);
        if (this.getAttribute(Attributes.FOLLOW_RANGE) != null) {
            this.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(HUNT_RANGE);
        }
        this.getNavigation().setCanFloat(true);
        // 移速与入魔酒狐一致（WineFoxEntity.MOVE_SPEED = 0.336）
        if (this.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            this.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.336D);
        }
        this.setPersistenceRequired();
    }

    /* ---------- 拆掉 TLM 的“家范围”拴绳 ---------- */

    @Override public boolean isWithinRestriction() { return true; }
    @Override public boolean isWithinRestriction(BlockPos pos) { return true; }
    @Override public boolean hasRestriction() { return false; }
    @Override public boolean isHomeModeEnable() { return false; }
    @Override public float getRestrictRadius() { return 2000.0F; }
    @Override public BlockPos getBrainSearchPos() { return this.blockPosition(); }

    @Override public boolean removeWhenFarAway(double d) { return false; }

    /** 追击时敢从高处跳下。 */
    @Override public int getMaxFallDistance() { return 6; }

    /** 地形代价封顶，敢过水；不可通行的保持原样。 */
    @Override
    public float getPathfindingMalus(net.minecraft.world.level.pathfinder.PathType type) {
        float base = super.getPathfindingMalus(type);
        return base < 0.0F ? base : Math.min(base, 8.0F);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        if (target instanceof Player p) {
            return !p.isCreative() && !p.isSpectator() && p.isAlive();
        }
        if (target instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid maid) {
            return !(maid instanceof RaiderMaidEntity) && maid.isAlive()
                    && (maid.isTame() || maid.getOwnerUUID() != null);
        }
        return super.canAttack(target);
    }

    /* ---------- 关掉女仆行为树 ---------- */

    @Override
    /** 每 tick 检查投降状态：即使 AI 被关掉，这里也会执行。 */
    public void aiStep() {
        super.aiStep();
        if (!this.level().isClientSide() && !allowsSurrender() && this.tickCount % 10 == 0) {
            refuseSurrender();
        }
    }

    @Override
    protected void customServerAiStep() {
        // 注意：这里绝对不能调用 super.customServerAiStep()。
        // 女仆的行为树在没有任务的情况下会卡死在单次 tick 内（实测一次 tick 跑了两分钟），
        // 直接把服务器主线程拖死。所以行为树必须保持关闭。
        if (this.level().isClientSide()) {
            return;
        }
        tickHunt();
    }

    /* ---------- 出生：随机皮肤 ---------- */

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        MobSpawnType spawnType, SpawnGroupData spawnData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnData);
        // 强制剑士：直接写 NBT（BetrayalOutpostMaidData 没有 setRole 方法）
        try {
            net.minecraft.nbt.CompoundTag pdata =
                    ((net.neoforged.neoforge.common.extensions.IEntityExtension) this).getPersistentData();
            net.minecraft.nbt.CompoundTag root = pdata.getCompound("CallResponseBetrayalOutpost");
            root.putString("Role", "SWORDSMAN");
            // 手上不是弓就换成铁剑，避免拿着锄头
            if (!this.getMainHandItem().is(net.minecraft.world.item.Items.BOW)) {
                this.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            }
            // 发光 60 分钟（3600 秒）
        try {
            this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.GLOWING, 72000, 0, false, false));
            // 食物数量改用实体字段（NBT 存档）
            this.foodBread = 6;
            this.foodGolden = 3;
            // 接入爱憎分明的饱食度系统：50 落在「41~74 每秒回血」区间
            com.github.JumDa5he.callresponse.compat.hunger.HungerData.set(this, 50.0F);
        } catch (Throwable t) {
            System.out.println("[FoxRaid] 发光/食物初始化失败: " + t);
        }
        System.out.println("[FoxRaid] 初始化 id=" + this.getId()
                    + " role=" + root.getString("Role")
                    + " 手持=" + this.getMainHandItem().getItem());
        } catch (Throwable t) {
            System.out.println("[FoxRaid] 初始化失败: " + t);
        }
        return data;
    }

    private void applyRandomSkin() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        try {
            Player ref = level.getNearestPlayer(this, 64.0D);
            UUID who = ref != null ? ref.getUUID() : this.getUUID();
            Class<?> c = Class.forName("com.github.JumDa5he.callresponse.compat.wandering.WanderingMaidManager");
            Method m = c.getMethod("selectSharedModel", ServerLevel.class, UUID.class);
            Object r = m.invoke(null, level, who);
            if (r instanceof String s && !s.isEmpty()) {
                this.setModelId(s);
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------- 自己驱动：走 + 打 ---------- */

    protected void tickHunt() {

        // 绑定最近的入魔
        if (this.tickCount % 20 == 0 && WineFoxFaction.leaderOf(this) == null) {
            WineFoxEntity fox = this.level()
                    .getEntitiesOfClass(WineFoxEntity.class, this.getBoundingBox().inflate(BIND_RANGE))
                    .stream().findFirst().orElse(null);
            if (fox != null) {
                WineFoxFaction.bind(fox, this);
            }
        }

        // 入魔死后爱憎分明会让她投降（关 AI），这里每次撤销
        if (this.tickCount % 10 == 0) {
            breakOutOfCage();
        }
        handleVehicle();
        // 每 tick 调用：进食动画的倒计时必须每 tick 走一次
        tryEatFood();

        // 每 40 tick 强制校准移速，保证新老单位一致（0.336 = 入魔酒狐）
        if (this.tickCount % 40 == 0 && this.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            this.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.336D);
        }

        // 反击优先：谁打我我就先解决谁
        if (this.retaliateTarget != null) {
            LivingEntity foe = this.retaliateTarget;
            // 反击不再限时：打到它死、消失，或者它跑到 40 格外为止
            boolean fled = this.distanceToSqr(foe) > 40.0D * 40.0D;
            if (!foe.isAlive() || foe.isRemoved() || fled) {
                this.retaliateTarget = null;
            }
        }

        double huntRange = FoxRaidConfig.HUNT_RANGE.get();
        LivingEntity pick = null;
        double bestSqr = Double.MAX_VALUE;
        Player prey = null;
        // 遍历所有玩家取最近的「可攻击」目标（创造/旁观/死亡跳过）
        // 原来只取最近玩家再判断，如果最近的是创造模式就会整个跳过，
        // 导致身边有正常玩家却去出生点游荡
        for (Player candidate : this.level().players()) {
            if (candidate.isCreative() || candidate.isSpectator() || !candidate.isAlive()) {
                continue;
            }
            double dc = this.distanceToSqr(candidate);
            if (dc > huntRange * huntRange) {
                continue;
            }
            if (dc < bestSqr) {
                bestSqr = dc;
                pick = candidate;
                prey = candidate;
            }
        }
        for (com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid other
                : this.level().getEntitiesOfClass(
                        com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid.class,
                        this.getBoundingBox().inflate(huntRange))) {
            if (other == this || other instanceof RaiderMaidEntity || !other.isAlive()) {
                continue;
            }
            if (!other.isTame() && other.getOwnerUUID() == null) {
                continue;
            }
            double d = this.distanceToSqr(other);
            if (d < bestSqr) {
                bestSqr = d;
                pick = other;
            }
        }
        boolean valid = pick != null && pick.isAlive();
        if (valid) {
            // 被挡住超过 10 秒就拆挡路的简单方块
            if (this.tickCount % 20 == 0) {
                if (this.lastStuckPos != null && this.blockPosition().distSqr(this.lastStuckPos) < 4) {
                    this.stuckTicks += 20;
                } else {
                    this.stuckTicks = 0;
                }
                this.lastStuckPos = this.blockPosition();
            }
            if (this.stuckTicks >= 200 && this.distanceToSqr(pick) > 9.0D) {
                this.stuckTicks = 0;
                digForwardBlocks(pick);
            }
            // 队伍跟随：把「已锁定」的自己和目标位置登记为集合点
            RaidSquad.report(this, pick.position());
        }

        if (this.retaliateTarget != null) {
            LivingEntity foe = this.retaliateTarget;
            double fSqr = this.distanceToSqr(foe);
            this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
            if (fSqr > SWING_REACH_SQR || !this.hasLineOfSight(foe)) {
                if (!this.getNavigation().isInProgress() || this.tickCount % 15 == 0) {
                    this.getNavigation().moveTo(foe, 1.0D);
                }
                if (this.horizontalCollision && this.onGround() && this.tickCount % 4 == 0) {
                    this.getJumpControl().jump();
                }
            } else {
                if (this.getNavigation().isInProgress()) {
                    this.getNavigation().stop();
                }
                if (this.canMelee() && this.eatTicks <= 0 && this.tickCount - this.lastAttackTick >= MELEE_INTERVAL) {
                    this.lastAttackTick = this.tickCount;
                    this.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    this.doTargetAttack(foe);
                }
            }
            if (valid && prey != null) {
                // 打完再回去找玩家，这里只是让他继续被记住
            }
            return;
        }

        if (!valid) {
            // 队伍跟随：有同伴已经咬住玩家，就朝集合点靠拢
            net.minecraft.world.phys.Vec3 rally = RaidSquad.rally(this.level());
            if (rally != null && this.distanceToSqr(rally) > 16.0D) {
                if (!this.getNavigation().isInProgress() || this.tickCount % 15 == 0) {
                    this.getNavigation().moveTo(rally.x, rally.y, rally.z, 1.0D);
                }
                this.getLookControl().setLookAt(rally.x, rally.y, rally.z, 30.0F, 30.0F);
                if (this.horizontalCollision && this.onGround() && this.tickCount % 4 == 0) {
                    this.getJumpControl().jump();
                }
                return;
            }
            // 找不到玩家：向世界出生点方向移动，别原地发呆
            net.minecraft.core.BlockPos spawn = this.level().getSharedSpawnPos();
            double toSpawn = this.blockPosition().distSqr(spawn);
            if (toSpawn > 100.0D) {
                if (!this.getNavigation().isInProgress() || this.tickCount % 20 == 0) {
                    this.getNavigation().moveTo(spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D, 1.0D);
                }
                if (this.horizontalCollision && this.onGround() && this.tickCount % 4 == 0) {
                    this.getJumpControl().jump();
                }
            } else {
                // 已在出生点附近：在周围巡视，而不是站着不动
                boolean needNew = this.patrolTarget == null
                        || this.tickCount > this.patrolUntil
                        || this.blockPosition().distSqr(this.patrolTarget) <= 6.0D;
                if (needNew) {
                    net.minecraft.util.RandomSource rnd = this.level().getRandom();
                    net.minecraft.core.BlockPos base2 = spawn.offset(rnd.nextInt(33) - 16, 0, rnd.nextInt(33) - 16);
                    this.patrolTarget = this.level().getHeightmapPos(
                            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base2);
                    this.patrolUntil = this.tickCount + 200;
                }
                if (!this.getNavigation().isInProgress() || this.tickCount % 20 == 0) {
                    this.getNavigation().moveTo(
                            this.patrolTarget.getX() + 0.5D,
                            this.patrolTarget.getY(),
                            this.patrolTarget.getZ() + 0.5D, 0.8D);
                }
                if (this.horizontalCollision && this.onGround() && this.tickCount % 4 == 0) {
                    this.getJumpControl().jump();
                }
            }
            return;
        }

        if (valid) {
            LivingEntity target = pick;
            double dSqr = this.distanceToSqr(target);
            if (this.getMainHandItem().is(net.minecraft.world.item.Items.BOW)) {
                this.tryShoot(target, dSqr);
            }
            this.getLookControl().setLookAt(target, 30.0F, 30.0F);

            // 迟滞：4.5 格外开始追，进 3 格才停，中间不来回切
            if (dSqr > this.chaseStartSqr()) {
                this.chasing = true;
            } else if (dSqr <= this.chaseStopSqr()) {
                this.chasing = false;
            }

            if (this.chasing) {
                boolean stale = this.getNavigation().getPath() == null
                        || this.getNavigation().getTargetPos() == null
                        || this.getNavigation().getTargetPos().distToCenterSqr(target.position()) > 6.25D;
                if (!this.getNavigation().isInProgress() || (stale && this.tickCount % 15 == 0)) {
                    this.getNavigation().moveTo(target, 1.0D);
                }
                // 被挡住就跳
                if (this.horizontalCollision && this.onGround() && this.tickCount % 4 == 0) {
                    this.getJumpControl().jump();
                }
            } else {
                if (this.getNavigation().isInProgress()) {
                    this.getNavigation().stop();
                }
                // 只在够得着、且看得见的时候才挥刀，否则站着等 / 继续追
                boolean inReach = dSqr <= this.meleeReachSqr() && this.hasLineOfSight(target);
                if (!inReach) {
                    this.chasing = true;
                    return;
                }
                if (this.canMelee() && this.eatTicks <= 0 && this.tickCount - this.lastAttackTick >= MELEE_INTERVAL) {
                    this.lastAttackTick = this.tickCount;
                    this.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    this.doTargetAttack(target);
                }
            }
        }

        if (this.tickCount % 40 == 0) {
            System.out.println("[FoxRaid] id=" + this.getId()
                    + " 目标=" + (pick == null ? "无" : pick.getType().toString()) + "" + (pick == null ? "" : "(" + (int) Math.sqrt(this.distanceToSqr(pick)) + "格)")
                    + " nav=" + this.getNavigation().isInProgress()
                    + " path=" + (this.getNavigation().getPath() != null)
                    + " bound=" + (WineFoxFaction.leaderOf(this) != null));
        }
    }


    /** 撤销“投降”状态：清 NBT 标记、复位同步字段、恢复 AI。 */
    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        // 同队免伤：箭误伤到自己人时，不能引发内斗
        if (!this.level().isClientSide()) {
            net.minecraft.world.entity.Entity src = source.getEntity();
            net.minecraft.world.entity.Entity direct = source.getDirectEntity();
            boolean allySource = src instanceof RaiderMaidEntity
                    || (direct instanceof net.minecraft.world.entity.projectile.Projectile proj
                        && proj.getOwner() instanceof RaiderMaidEntity);
            if (allySource) {
                return false;
            }
        }
        boolean hurt = super.hurt(source, amount);
        if (hurt && !this.level().isClientSide()) {
            net.minecraft.world.entity.Entity src = source.getEntity();
            if (src instanceof LivingEntity foe && foe != this && !(foe instanceof Player) && foe.isAlive()) {
                // 玩家女仆打我们时：只有当它比玩家更近，才转火它
                boolean ownedMaid = foe instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid maid
                        && (maid.isTame() || maid.getOwnerUUID() != null);
                if (ownedMaid) {
                    Player nearest = nearestAttackingPlayer();
                    if (nearest != null && this.distanceToSqr(foe) > this.distanceToSqr(nearest)) {
                        System.out.println("[FoxRaid] 玩家女仆更远，继续追玩家 id=" + this.getId());
                        return hurt;
                    }
                }
                this.retaliateTarget = foe;
                this.retaliateUntil = this.tickCount + RETALIATE_TICKS;
                System.out.println("[FoxRaid] 遭到攻击，转为反击 id=" + this.getId()
                        + " 目标=" + foe.getType());
            }
        }
        return hurt;
    }

    /** 撤销“投降”状态：清 NBT 标记、断开首领绑定、恢复 AI。 */
    /** 撤销“投降”：清 NBT、复位同步字段、断首领绑定、恢复 AI。 */
    /** 子类可覆盖：能不能近战。自爆女仆返回 false，只会贴脸引爆。 */
    protected boolean canMelee() {
        return true;
    }

    /** 开始追击的距离平方（默认 3.5 格）。 */
    protected double chaseStartSqr() {
        return CHASE_START_SQR;
    }

    /** 停止追击的距离平方（默认 3 格）。 */
    protected double chaseStopSqr() {
        return CHASE_STOP_SQR;
    }

    /** 近战够得着的距离平方（默认 3 格）。 */
    protected double meleeReachSqr() {
        return SWING_REACH_SQR;
    }

    /** 子类可覆盖：true 表示允许投降（自爆女仆用）。 */
    protected boolean allowsSurrender() {
        return false;
    }

    /** 受伤时吃有限的食物回血：金苹果优先，其次面包。 */
    /**
     * 低血量时吃东西回血。
     * 走真正的「使用物品」流程，这样客户端会播放吃东西的动作。
     */
    private void tryEatFood() {
        // 正在吃：等它吃完
        if (this.eatTicks > 0) {
            this.eatTicks--;
            if (this.eatTicks == 0) {
                this.finishEating();
            }
            return;
        }
        if (this.foodBread < 0) {
            return;
        }
        // 只要血没满就吃（不再留 2 点血的余量）
        if (this.getHealth() >= this.getMaxHealth()) {
            return;
        }
        if (this.eatCooldown > 0) {
            this.eatCooldown--;
            return;
        }
        boolean golden = this.foodGolden > 0;
        if (!golden && this.foodBread <= 0) {
            return;
        }
        if (golden) {
            this.foodGolden--;
        } else {
            this.foodBread--;
        }

        // 把手里的东西换成食物，走原版使用流程（会有吃东西的动作和音效）
        this.eatRestore = this.getMainHandItem().copy();
        this.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.item.ItemStack(golden
                        ? net.minecraft.world.item.Items.GOLDEN_APPLE
                        : net.minecraft.world.item.Items.BREAD));
        this.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        this.eatingGolden = golden;
        this.eatTicks = 32;
        this.eatCooldown = 160;   // 两次进食间隔 8 秒
        System.out.println("[FoxRaid] 开始进食 id=" + this.getId()
                + " 食物=" + (golden ? "金苹果" : "面包")
                + " 血=" + this.getHealth() + "/" + this.getMaxHealth()
                + " 剩余面包=" + this.foodBread + " 苹果=" + this.foodGolden);
    }

    /** 吃完：结算效果 + 把手里的武器换回来。 */
    private void finishEating() {
        this.stopUsingItem();
        if (this.eatRestore != null) {
            this.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, this.eatRestore);
            this.eatRestore = null;
        }
        float hunger = com.github.JumDa5he.callresponse.compat.hunger.HungerData.get(this);
        if (this.eatingGolden) {
            // 原版金苹果的效果：吸收 + 再生（营地女仆吃苹果回血就是靠这个）
            this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.ABSORPTION, 2400, 0, false, false));
            this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.REGENERATION, 100, 1, false, false));
            com.github.JumDa5he.callresponse.compat.hunger.HungerData.add(this, 30.0F);
            this.heal(8.0F);
            System.out.println("[FoxRaid] 吃金苹果回血 id=" + this.getId()
                    + " 剩余苹果=" + this.foodGolden + " 饱食=" + hunger
                    + " 血=" + this.getHealth() + "/" + this.getMaxHealth());
        } else {
            this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.REGENERATION, 60, 0, false, false));
            com.github.JumDa5he.callresponse.compat.hunger.HungerData.add(this, 16.0F);
            this.heal(4.0F);
            System.out.println("[FoxRaid] 吃面包回血 id=" + this.getId()
                    + " 剩余面包=" + this.foodBread + " 饱食=" + hunger
                    + " 血=" + this.getHealth() + "/" + this.getMaxHealth());
        }
        this.eatingGolden = false;
    }

    /** 不能被困在暗铁笼里。 */
    private void breakOutOfCage() {
        try {
            net.minecraft.core.BlockPos pos = this.blockPosition();
            boolean inCage = false;
            for (int dy = -1; dy <= 2 && !inCage; dy++) {
                for (int dx = -1; dx <= 1 && !inCage; dx++) {
                    for (int dz = -1; dz <= 1 && !inCage; dz++) {
                        var state = this.level().getBlockState(pos.offset(dx, dy, dz));
                        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
                        if (id != null && "callresponse:dark_iron_cage".equals(id.toString())) {
                            inCage = true;
                        }
                    }
                }
            }
            if (inCage) {
                this.teleportTo(this.getX(), this.getY() + 2.0D, this.getZ());
                this.setNoAi(false);
                System.out.println("[FoxRaid] 脱离铁笼 id=" + this.getId());
            }
        } catch (Throwable ignored) {
        }
    }

    /** 被船之类的载具困住最多 15 秒，脱离后获得 10 秒速度提升。 */
    private void handleVehicle() {
        if (!this.isPassenger()) {
            this.vehicleTicks = 0;
            return;
        }
        this.vehicleTicks++;
        if (this.vehicleTicks < MAX_VEHICLE_TICKS) {
            return;
        }
        this.vehicleTicks = 0;
        this.stopRiding();
        this.setNoAi(false);
        this.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, 200, 1));
        System.out.println("[FoxRaid] 挣脱载具 id=" + this.getId() + " 获得加速");
    }

    private void refuseSurrender() {
        try {
            var state = (com.github.JumDa5he.callresponse.compat.winefox.WineFoxSurrender.State) this;
            int ticks = state.callresponse$surrenderTicks();
            net.minecraft.nbt.CompoundTag data =
                    ((net.neoforged.neoforge.common.extensions.IEntityExtension) this).getPersistentData();
            net.minecraft.nbt.CompoundTag tag = data.getCompound("CallResponseWineFoxSurrender");
            boolean flag = tag.getBoolean("Surrendered");
            boolean noai = this.isNoAi();
            if (flag || noai || ticks >= 0) {
                if (flag) tag.putBoolean("Surrendered", false);
                state.callresponse$setSurrenderTicks(-1);
                data.remove("CallResponseWineFoxBinding");
                this.setNoAi(false);
                this.setAggressive(true);
                System.out.println("[FoxRaid] 撤销投降 id=" + this.getId()
                        + " flag=" + flag + " noai=" + noai + " ticks=" + ticks);
            }
        } catch (Throwable t) {
            System.out.println("[FoxRaid] 撤销投降失败: " + t);
        }
    }

    private void tryShoot(LivingEntity prey, double dSqr) {
        if (dSqr > 20.0D * 20.0D || dSqr < 6.0D) {
            return;
        }
        if (!this.hasLineOfSight(prey) || this.tickCount - this.lastShotTick < SHOT_INTERVAL) {
            return;
        }
        this.lastShotTick = this.tickCount;
        net.minecraft.world.entity.projectile.Arrow arrow =
                new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW, this.level());
        arrow.setOwner(this);
        arrow.setPos(this.getX(), this.getEyeY() - 0.1D, this.getZ());
        double dx = prey.getX() - this.getX();
        double dy = prey.getY(0.5D) - arrow.getY();
        double dz = prey.getZ() - this.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + horizontal * 0.08D, dz, 1.6F, 6.0F);
        arrow.setBaseDamage(3.0D);
        this.level().addFreshEntity(arrow);
        this.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    /** 拆掉朝目标方向上挡路的简单方块（石头、圆石、木板、栅栏、泥土等）。 */
    /**
     * 卡住后开始挖挡路的方块，速度 = 玩家徒手挖掘的 1.5 倍耗时。
     * 铁门也算在内。挖的时候不播放任何声音。
     */
    private void digForwardBlocks(LivingEntity target) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        // 目标方块失效就重新找
        if (this.breakPos == null || !isDiggable(level.getBlockState(this.breakPos))) {
            this.breakPos = null;
            this.breakProgress = 0.0F;
            this.breakPos = findBlockAhead(target, level);
            if (this.breakPos == null) {
                return;
            }
            System.out.println("[FoxRaid] 开始挖掘 " + this.breakPos + " id=" + this.getId());
        }

        // 挖的时候别被寻路推着走
        if (this.getNavigation().isInProgress()) {
            this.getNavigation().stop();
        }

        var state = level.getBlockState(this.breakPos);
        float hardness = state.getDestroySpeed(level, this.breakPos);
        if (hardness < 0.0F) {
            this.breakPos = null;
            return;
        }
        // 徒手：速度 1；需要工具 100，不需要 30；再乘 1.5
        int factor = state.requiresCorrectToolForDrops() ? 100 : 30;
        float totalTicks = Math.max(1.0F, hardness * factor * 1.5F);
        this.breakProgress += 1.0F / totalTicks;
        this.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);

        if (this.breakProgress >= 1.0F) {
            this.breakProgress = 0.0F;
            net.minecraft.core.BlockPos done = this.breakPos;
            this.breakPos = null;
            level.destroyBlock(done, false);
            this.stuckTicks = 0;
            System.out.println("[FoxRaid] 挖开方块 " + done + " id=" + this.getId());
        }
    }

    /** 找身前 1~2 格、脚下或头顶那一层里可以挖的方块。 */
    private net.minecraft.core.BlockPos findBlockAhead(LivingEntity target, ServerLevel level) {
        net.minecraft.core.BlockPos feet = this.blockPosition();
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        double len = Math.max(0.001D, Math.hypot(dx, dz));
        int ox = (int) Math.round(dx / len);
        int oz = (int) Math.round(dz / len);
        for (int depth = 1; depth <= 2; depth++) {
            for (int dy = 0; dy <= 1; dy++) {
                net.minecraft.core.BlockPos pos = feet.offset(ox * depth, dy, oz * depth);
                if (isDiggable(level.getBlockState(pos))) {
                    return pos;
                }
            }
        }
        return null;
    }

    /** 判定是否属于「简单方块」：石头、圆石、木板、栅栏、泥土一类。 */
    private static boolean isDiggable(net.minecraft.world.level.block.state.BlockState state) {
        if (state.isAir()) {
            return false;
        }
        var block = state.getBlock();
        if (state.is(net.minecraft.tags.BlockTags.PLANKS)
                || state.is(net.minecraft.tags.BlockTags.FENCES)
                || state.is(net.minecraft.tags.BlockTags.DIRT)
                || state.is(net.minecraft.tags.BlockTags.SAND)) {
            return true;
        }
        return block == net.minecraft.world.level.block.Blocks.STONE
                || block == net.minecraft.world.level.block.Blocks.COBBLESTONE
                || block == net.minecraft.world.level.block.Blocks.DEEPSLATE
                || block == net.minecraft.world.level.block.Blocks.COBBLED_DEEPSLATE
                || block == net.minecraft.world.level.block.Blocks.DIRT
                || block == net.minecraft.world.level.block.Blocks.GRASS_BLOCK
                || block == net.minecraft.world.level.block.Blocks.SANDSTONE
                || block == net.minecraft.world.level.block.Blocks.BRICKS
                || block == net.minecraft.world.level.block.Blocks.GLASS
                || block == net.minecraft.world.level.block.Blocks.GLASS_PANE
                || block == net.minecraft.world.level.block.Blocks.IRON_DOOR
                || block == net.minecraft.world.level.block.Blocks.IRON_TRAPDOOR
                || block == net.minecraft.world.level.block.Blocks.IRON_BARS;
    }

    /**
     * 直接结算伤害，不走 doHurtTarget。
     *
     * 设计说明：本模组的袭击女仆「无视爱憎分明的伪装保护」。
     * 那套保护是针对营地复仇女仆的——营地女仆不知道你是谁，才会被骗；
     * 而突袭女仆是冲着你发动的，本来就知道目标是谁，有没有伪装都能认出你。
     *
     * 原因：爱憎分明在 EntityMaid.doHurtTarget 的 HEAD 注入了一个 mixin，
     * 只要 isOutpostMaid(女仆) 为真、而目标不是「营地合法目标」，就直接 return false，
     * 一点伤害都不结算（事件监听也收不到）。我们的女仆刻意没有真实营地，
     * 所以那条判定永远不通过，近战就永远打不出伤害。
     */
    /** 范围内最近的可攻击玩家（非创造、非旁观、存活）。 */
    private Player nearestAttackingPlayer() {
        Player best = null;
        double bestSqr = Double.MAX_VALUE;
        for (Player candidate : this.level().players()) {
            if (candidate.isCreative() || candidate.isSpectator() || !candidate.isAlive()) {
                continue;
            }
            double d = this.distanceToSqr(candidate);
            if (d < bestSqr) {
                bestSqr = d;
                best = candidate;
            }
        }
        return best;
    }

    private void doTargetAttack(LivingEntity prey) {
        float before = prey.getHealth();
        float dmg = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (dmg <= 0.0F) {
            dmg = 3.0F;
        }

        // 主路径：正常的生物攻击伤害（会走护甲、击退等正常结算）
        prey.hurt(this.damageSources().mobAttack(this), dmg);
        float after = prey.getHealth();

        if (after >= before && !prey.isBlocking()) {
            // 还是没掉血：有别的模组在拦「女仆 → 玩家」，用无归属伤害兜底
            prey.hurt(this.damageSources().generic(), dmg);
            after = prey.getHealth();
            System.out.println("[FoxRaid] 兜底伤害 id=" + this.getId()
                    + " 目标=" + prey.getType()
                    + " 前=" + before + " 后=" + after
                    + " 结算=" + String.format("%.1f", before - after));
        } else {
            System.out.println("[FoxRaid] 命中 id=" + this.getId()
                    + " 目标=" + prey.getType()
                    + " 伤害=" + String.format("%.1f", before - after));
        }
    }
}
