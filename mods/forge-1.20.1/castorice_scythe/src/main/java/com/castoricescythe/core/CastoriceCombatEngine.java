package com.castoricescythe.core;

import com.castoricescythe.entity.NetherButterflyEntity;
import com.castoricescythe.entity.NetherRiftEntity;
import com.castoricescythe.entity.PolluxDragonEntity;
import com.castoricescythe.entity.ScytheCrescentEntity;
import com.castoricescythe.entity.ScytheSlashVfxEntity;
import com.castoricescythe.entity.VoidCleftSlashEntity;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import com.castoricescythe.network.ModNetworking;
import com.castoricescythe.network.NewbudSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.TickEvent;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Server-side combat engine for Castorice's Scythe (遐蝶镰刀 v2.0.0):
 * - 「新蕊」 (Newbud 0..100) resource built via attacks, mild safe HP-drain (min 35% HP floor), damage taken & healing
 * - 「掌中月茧」 (Mooncocoon) death-prevention passive (1-heart lock + 2s invuln + knockback wave + heal)
 * - 「缄默，死蝶的抚慰」 crescent reaping waves & animated 3D homing butterflies
 * - 「遗世冥域」 Nether Realm domain + procedural 3D Spectral Dragon Pollux + quantum dragon breath + dive detonation
 * - 「冥蝶瞬步」 C-key butterfly blink dodge with i-frames and Perfect Dodge Newbud surge
 */
public final class CastoriceCombatEngine {
    private static final float SAFE_DRAIN_FLOOR_RATIO = 0.35F;
    private static final float DRAIN_PERCENT_OF_MAX = 0.12F;
    private static final long COCOON_CD_NORMAL_TICKS = 900L;    // 45s
    private static final long COCOON_CD_ULTIMATE_TICKS = 300L;  // 15s
    private static final long COCOON_IFRAME_TICKS = 40L;        // 2.0s post-trigger invuln
    private static final long STEP_MIN_GAP_TICKS = 10L;         // 0.5s dodge gap
    private static final long STEP_IFRAME_TICKS = 8L;           // 0.4s dodge i-frames
    private static final long QUICK_TAP_MIN_GAP_TICKS = 5L;     // 0.25s anti-spam
    private static final long HEAL_CHARGE_GAP_TICKS = 12L;

    private static final Map<UUID, Integer> NEWBUD = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LOCKED_TARGET_IDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_DRAGON_IDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COCOON_READY_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COCOON_IFRAME_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> STEP_IFRAME_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_STEP_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_PERFECT_DODGE_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_QUICK_SKILL_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_HEAL_CHARGE_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_SIPHON_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_NORMAL_SWING_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> NORMAL_COMBO_STEP = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ULT_PRIME_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ULT_CHARGING = new ConcurrentHashMap<>();
    private static final long ULT_PRIME_WINDOW_TICKS = 24L;
    private static final Queue<ScheduledAction> SCHEDULED_ACTIONS = new ConcurrentLinkedQueue<>();

    private record ScheduledAction(ServerLevel level, long runAtTick, Runnable action) {
    }

    private CastoriceCombatEngine() {
    }

    // =========================================================================
    // Inventory & Tier Helpers
    // =========================================================================

    public static void startUltimateKeyCharge(ServerPlayer player) {
        if (player == null || tierOf(player.getMainHandItem()) < 3) {
            return;
        }
        long now = player.level().getGameTime();
        ULT_PRIME_UNTIL.put(player.getUUID(), now);
        ULT_CHARGING.put(player.getUUID(), Boolean.TRUE);
    }

    public static void cancelUltimateKeyCharge(ServerPlayer player) {
        if (player == null) return;
        ULT_PRIME_UNTIL.remove(player.getUUID());
        ULT_CHARGING.remove(player.getUUID());
    }

    public static void releaseUltimateKeyCharge(ServerPlayer player) {
        if (player == null) return;
        UUID id = player.getUUID();
        Long startTick = ULT_PRIME_UNTIL.remove(id);
        boolean wasCharging = Boolean.TRUE.equals(ULT_CHARGING.remove(id));
        if (!wasCharging || startTick == null || tierOf(player.getMainHandItem()) < 3) {
            return;
        }
        long elapsed = player.level().getGameTime() - startTick;
        if (elapsed < 9L) {
            return;
        }
        boolean isJust = elapsed >= 14L && elapsed <= 24L;
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        castChargedAbility(player.serverLevel(), player, isJust, 3);
    }

    public static boolean isUltimateCharging(Player player) {
        return player != null && Boolean.TRUE.equals(ULT_CHARGING.get(player.getUUID()));
    }

    public static boolean consumeUltimateCharge(Player player) {
        return player != null && Boolean.TRUE.equals(ULT_CHARGING.remove(player.getUUID()));
    }

    public static int getHighestScytheTier(Player player) {
        if (player == null) {
            return 0;
        }
        int best = tierOf(player.getMainHandItem());
        best = Math.max(best, tierOf(player.getOffhandItem()));
        if (best >= 3) {
            return 3;
        }
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            best = Math.max(best, tierOf(player.getInventory().items.get(i)));
            if (best >= 3) {
                return 3;
            }
        }
        return best;
    }

    public static int tierOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        if (stack.getItem() instanceof CastoriceThanatosScytheItem) {
            return 3;
        }
        if (stack.getItem() instanceof CastoricePolluxScytheItem) {
            return 2;
        }
        if (stack.getItem() instanceof CastoriceScytheItem) {
            return 1;
        }
        return 0;
    }

    // =========================================================================
    // Newbud (新蕊) & HUD Sync
    // =========================================================================

    public static int getNewbud(UUID playerId) {
        return NEWBUD.getOrDefault(playerId, 0);
    }

    public static int addNewbud(ServerLevel level, Player player, int delta) {
        if (delta <= 0) {
            return getNewbud(player.getUUID());
        }
        int prev = getNewbud(player.getUUID());
        int next = Math.min(100, prev + delta);
        NEWBUD.put(player.getUUID(), next);

        if (prev < 100 && next >= 100 && getHighestScytheTier(player) >= 2) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.90F, 1.55F);
            level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0, player.getZ(),
                    16, 0.55, 0.55, 0.55, 0.04);
        }
        syncHud(level, player);
        return next;
    }

    public static void setNewbud(ServerLevel level, Player player, int value) {
        NEWBUD.put(player.getUUID(), Mth.clamp(value, 0, 100));
        syncHud(level, player);
    }

    public static void syncHud(ServerLevel level, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        PolluxDragonEntity dragon = getActiveDragon(level, player);
        int domRem = dragon != null ? Math.max(0, dragon.getLifetime() - dragon.tickCount) : 0;
        int domMax = dragon != null ? dragon.getLifetime() : 0;
        boolean ultDom = dragon != null && dragon.isUltimate();
        long readyTick = COCOON_READY_TICK.getOrDefault(player.getUUID(), 0L);
        int cocoonCd = (int) Math.max(0L, readyTick - level.getGameTime());

        ModNetworking.sendToPlayer(serverPlayer, new NewbudSyncPayload(
                getNewbud(player.getUUID()),
                domRem,
                domMax,
                cocoonCd,
                ultDom
        ));
    }

    // =========================================================================
    // Lock-On & Active Pollux Tracking
    // =========================================================================

    public static void setLockedTargetId(UUID playerId, int entityId) {
        if (entityId < 0) {
            LOCKED_TARGET_IDS.remove(playerId);
        } else {
            LOCKED_TARGET_IDS.put(playerId, entityId);
        }
    }

    public static LivingEntity getLockedTarget(ServerLevel level, Player player) {
        Integer id = LOCKED_TARGET_IDS.get(player.getUUID());
        if (id == null || id < 0) {
            return null;
        }
        Entity e = level.getEntity(id);
        if (e instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
                && living != player && living.distanceToSqr(player) <= 72.0 * 72.0) {
            return living;
        }
        LOCKED_TARGET_IDS.remove(player.getUUID());
        return null;
    }

    public static PolluxDragonEntity getActiveDragon(ServerLevel level, Player player) {
        Integer id = ACTIVE_DRAGON_IDS.get(player.getUUID());
        if (id == null) {
            return null;
        }
        Entity e = level.getEntity(id);
        if (e instanceof PolluxDragonEntity dragon && dragon.isAlive() && !dragon.isRemoved()) {
            return dragon;
        }
        ACTIVE_DRAGON_IDS.remove(player.getUUID());
        return null;
    }

    public static void clearActiveDragon(UUID ownerId, int entityId) {
        ACTIVE_DRAGON_IDS.computeIfPresent(ownerId, (k, v) -> v == entityId ? null : v);
    }

    // =========================================================================
    // Mild Safe HP-Drain (3A: never drops below 35% max HP, never lethal)
    // =========================================================================

    private static boolean tryMildSafeDrain(ServerLevel level, Player player) {
        if (player.isCreative()) {
            return true;
        }
        float maxHp = Math.max(2.0F, player.getMaxHealth());
        float safeFloor = maxHp * SAFE_DRAIN_FLOOR_RATIO;
        float currentHp = player.getHealth();
        if (currentHp <= safeFloor + 0.5F) {
            return false;
        }
        float drain = Math.min(maxHp * DRAIN_PERCENT_OF_MAX, currentHp - safeFloor);
        if (drain <= 0.1F) {
            return false;
        }
        player.setHealth(Math.max(safeFloor, currentHp - drain));
        // Subtle crimson-amethyst vitality offering wisps
        level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0, player.getZ(),
                8, 0.35, 0.45, 0.35, 0.03);
        level.sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY() + 0.95, player.getZ(),
                6, 0.30, 0.40, 0.30, 0.02);
        return true;
    }

    // =========================================================================
    // Held Passives & Melee Reaping Cleave
    // =========================================================================

    public static void onHeldTick(ServerLevel level, Player player, int tier) {
        long now = level.getGameTime();
        if (now % 10L == 0L) {
            syncHud(level, player);
        }
        if (now % 20L != 0L) {
            return;
        }
        if (tier >= 3) {
            player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 80, 0, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 1, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 80, 1, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 80, 0, false, false, true));
            level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 0.9, player.getZ(),
                    3, 0.45, 0.55, 0.45, 0.02);
            level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(),
                    2, 0.38, 0.45, 0.38, 0.015);
        } else if (tier == 2 && getActiveDragon(level, player) != null) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 0, false, false, true));
        }
    }

    /**
     * Triggered on every normal scythe swing (even in midair!) to render Video 1's alternating 2-hit 3D VFX:
     * Beat 1: Wide horizontal dark-core neon-magenta slash arc
     * Beat 2: 300° vertical-diagonal full-moon obsidian vortex + vertical pink-violet starburst rays!
     */
    public static void onNormalSwing(ServerLevel level, ServerPlayer player, int tier, int requestedStep) {
        long now = level.getGameTime();
        Long last = LAST_NORMAL_SWING_TICK.get(player.getUUID());
        if (last != null && now >= last && (now - last) < 2L) {
            return;
        }
        int step = (requestedStep == 1) ? 1 : 0;
        LAST_NORMAL_SWING_TICK.put(player.getUUID(), now);
        NORMAL_COMBO_STEP.put(player.getUUID(), step);

        int style = (step == 0) ? ScytheSlashVfxEntity.STYLE_HORIZONTAL_SWEEP : ScytheSlashVfxEntity.STYLE_MOON_VORTEX;
        float vfxScale = tier >= 3 ? 1.24F : (tier == 2 ? 1.10F : 1.0F);
        Vec3 look = player.getLookAngle().normalize();
        LivingEntity locked = getLockedTarget(level, player);
        Vec3 spawnPos = (locked != null && locked.distanceToSqr(player) <= 5.5 * 5.5)
                ? locked.getBoundingBox().getCenter()
                : player.getEyePosition().add(look.scale(2.5)).add(0.0, -0.20, 0.0);
        ScytheSlashVfxEntity.spawn(level, spawnPos, player.getYRot(), player.getXRot(), style, vfxScale);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.88F, step == 0 ? 1.18F : 0.84F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.68F, step == 0 ? 1.45F : 1.08F);
    }

    public static void onMeleeHit(ServerLevel level, Player player, Entity rawTarget, int tier) {
        if (rawTarget == null || !rawTarget.isAlive()) {
            return;
        }
        long now = level.getGameTime();
        if (tier >= 3) {
            annihilateEntity(level, player, rawTarget, true);
            // Wide reaping sweep in front for nearby hostile mobs
            Vec3 look = player.getLookAngle().normalize();
            AABB arcBox = player.getBoundingBox().inflate(5.2, 2.2, 5.2);
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, arcBox,
                    e -> e != player && e != rawTarget && isHostileOrValidTarget(level, player, e))) {
                Vec3 toOther = other.position().subtract(player.position());
                if (toOther.lengthSqr() > 0.01 && toOther.normalize().dot(look) > 0.15) {
                    annihilateEntity(level, player, other, false);
                }
            }
            addNewbud(level, player, 18);
            return;
        }

        Entity unwrapped = rawTarget instanceof PartEntity<?> part && part.getParent() != null ? part.getParent() : rawTarget;
        if (!(unwrapped instanceof LivingEntity target) || target == player || !target.isAlive()) {
            return;
        }

        applyButterflyMark(level, target);
        double baseAtk = tier == 2 ? CastoricePowerScanner.getTier2Attack() : CastoricePowerScanner.getTier1Attack();
        float sweepDmg = (float) Math.max(4.0, baseAtk * (tier == 2 ? 0.65 : 0.55));
        Vec3 look = player.getLookAngle().normalize();
        var magicSrc = level.damageSources().indirectMagic(player, player);

        // Wide 140-degree reaping cleave across nearby enemies
        AABB arcBox = target.getBoundingBox().inflate(3.8, 1.8, 3.8);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, arcBox,
                e -> e != player && e != target && e.isAlive() && !e.isAlliedTo(player) && !(e instanceof Player))) {
            Vec3 toOther = other.position().subtract(player.position());
            if (toOther.lengthSqr() <= 4.6 * 4.6 && toOther.normalize().dot(look) > 0.05) {
                applyButterflyMark(level, other);
                other.hurt(magicSrc, sweepDmg);
            }
        }

        // Gentle melee life siphon + Newbud charge
        if (player.getHealth() < player.getMaxHealth()
                && tryConsumeCooldown(LAST_SIPHON_TICK, player.getUUID(), now, 18L)) {
            player.heal(tier == 2 ? 1.5F : 1.0F);
        }
        if (getActiveDragon(level, player) == null) {
            addNewbud(level, player, tier == 2 ? 14 : 10);
        }
        level.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                10, 0.45, 0.40, 0.45, 0.04);
        level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                4, 0.30, 0.30, 0.30, 0.03);
    }

    public static void applyButterflyMark(ServerLevel level, LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 70, 0, false, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 55, 1, false, false, true));
    }

    // =========================================================================
    // Active RMB Short Tap: 「缄默，死蝶的抚慰」 / Nether Realm Dragon Synergy
    // =========================================================================

    public static void castQuickReap(ServerLevel level, Player player, int tier) {
        long now = level.getGameTime();
        if (!tryConsumeCooldown(LAST_QUICK_SKILL_TICK, player.getUUID(), now, QUICK_TAP_MIN_GAP_TICKS)) {
            return;
        }
        LivingEntity locked = getLockedTarget(level, player);
        Vec3 dir = resolveAimDir(player, locked);
        Vec3 origin = player.getEyePosition().add(0.0, -0.18, 0.0).add(dir.scale(0.95));

        PolluxDragonEntity activeDragon = getActiveDragon(level, player);
        boolean inDomain = activeDragon != null && !activeDragon.isDiving();
        boolean drained = tryMildSafeDrain(level, player);
        float mult = drained ? 1.50F : 1.0F;
        boolean healOnHit = !drained;

        if (!inDomain) {
            addNewbud(level, player, drained ? 24 : 12);
        }

        if (tier >= 3) {
            // Tier 3: 3-way ultimate amethyst crescents + 6 homing butterflies (+ Dragon Breath if domain active!)
            float fan = (float) Math.toRadians(14.0);
            level.addFreshEntity(ScytheCrescentEntity.create(level, player, origin, dir.yRot(-fan), 1.48F, -32.0F, 1.70F, 99999.0F, 180, true, healOnHit).withUltimateAnnihilation());
            level.addFreshEntity(ScytheCrescentEntity.create(level, player, origin, dir,            1.56F,   0.0F, 1.92F, 99999.0F, 180, true, healOnHit).withUltimateAnnihilation());
            level.addFreshEntity(ScytheCrescentEntity.create(level, player, origin, dir.yRot(+fan), 1.48F, +32.0F, 1.70F, 99999.0F, 180, true, healOnHit).withUltimateAnnihilation());

            int bCount = inDomain ? 6 : 4;
            for (int i = 0; i < bCount; i++) {
                level.addFreshEntity(NetherButterflyEntity.create(level, player, locked, i, 2 + i * 2, 99999.0F, true, healOnHit));
            }
            if (inDomain) {
                Vec3 breathPos = resolveTargetPos(level, player, locked, 96.0);
                activeDragon.commandBreathSweep(breathPos);
            }
        } else if (tier == 2) {
            double t2 = CastoricePowerScanner.getTier2Attack();
            float waveDmg = (float) Math.max(12.0, t2 * 0.85 * mult * (inDomain ? 1.25 : 1.0));
            float bDmg = (float) Math.max(8.0, t2 * 0.48 * mult * (inDomain ? 1.25 : 1.0));

            level.addFreshEntity(ScytheCrescentEntity.create(level, player, origin, dir, 1.38F, -30.0F, drained || inDomain ? 1.48F : 1.30F, waveDmg, 160, drained || inDomain, healOnHit));
            level.addFreshEntity(ScytheCrescentEntity.create(level, player, origin, dir, 1.38F, +30.0F, drained || inDomain ? 1.48F : 1.30F, waveDmg, 160, drained || inDomain, healOnHit));

            int bCount = inDomain ? 5 : 3;
            for (int i = 0; i < bCount; i++) {
                level.addFreshEntity(NetherButterflyEntity.create(level, player, locked, i, 3 + i * 2, bDmg, false, healOnHit));
            }
            if (inDomain) {
                Vec3 breathPos = resolveTargetPos(level, player, locked, 64.0);
                activeDragon.commandBreathSweep(breathPos);
            }
        } else {
            double t1 = CastoricePowerScanner.getTier1Attack();
            float waveDmg = (float) Math.max(6.0, t1 * 0.90 * mult);
            float bDmg = (float) Math.max(4.0, t1 * 0.55 * mult);
            float roll = (now % 2L == 0L) ? -24.0F : 24.0F;

            level.addFreshEntity(ScytheCrescentEntity.create(level, player, origin, dir, 1.28F, roll, drained ? 1.32F : 1.16F, waveDmg, 140, drained, healOnHit));
            for (int i = 0; i < 2; i++) {
                level.addFreshEntity(NetherButterflyEntity.create(level, player, locked, i, 3 + i * 3, bDmg, false, healOnHit));
            }
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95F, 1.18F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, drained ? 1.52F : 1.28F);
    }

    // =========================================================================
    // Charged RMB: Video 2 & Image 2 Colossal Black-Violet Void-Cleft Slash + Pollux Nether Realm!
    // =========================================================================

    public static void castChargedAbility(ServerLevel level, Player player, boolean isJust, int tier) {
        LivingEntity locked = getLockedTarget(level, player);
        PolluxDragonEntity existing = getActiveDragon(level, player);

        // Tier 3 (Thanatos) Ultimate: PURE Nether Realm & Spectral Dragon Pollux summon (or Early Dive Detonation) —
        // NEVER triggers the normal RMB charged Void-Cleft slash, forward lunge, or quick butterflies!
        if (tier >= 3) {
            if (existing != null && !existing.isDiving()) {
                existing.triggerEarlyDetonation();
                return;
            }

            setNewbud(level, player, 0);
            Vec3 rawCenter = resolveTargetPos(level, player, locked, 96.0);
            Vec3 center = findGroundBelow(level, rawCenter, player, 256.0);
            float radius = isJust ? 64.0F : 48.0F;
            PolluxDragonEntity dragon = PolluxDragonEntity.spawn(level, player, center, radius, isJust, true);
            ACTIVE_DRAGON_IDS.put(player.getUUID(), dragon.getId());

            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 0.85F, 1.15F);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.90F, 1.35F);

            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4, false, false, false));
            if (player.getHealth() < player.getMaxHealth()) {
                player.heal(player.getMaxHealth());
            }
            syncHud(level, player);
            return;
        }

        // Tier 2 (and Tier 3 standalone direct RMB hold): colossal Void-Cleft slash + butterflies (no forced forward lunge!)
        Vec3 cleftCenter = resolveVoidCleftCenter(level, player, locked);
        boolean drained = tryMildSafeDrain(level, player);
        double t2 = CastoricePowerScanner.getTier2Attack();
        int curNewbud = getNewbud(player.getUUID());
        boolean tier2Overdrive = (curNewbud >= 100 || player.isCreative());

        float cleftDmg = (float) Math.max(42.0, t2 * (tier2Overdrive ? 2.65 : 1.55) * (isJust ? 1.35 : 1.0) * (drained ? 1.30 : 1.0));
        float cleftScale = tier2Overdrive ? 1.28F : (isJust ? 1.14F : 1.02F);

        VoidCleftSlashEntity.spawn(level, player, cleftCenter, player.getYRot(), player.getXRot(), cleftScale, cleftDmg, isJust || tier2Overdrive, false);

        int bCount = tier2Overdrive ? 6 : 4;
        float bDmg = (float) Math.max(14.0, t2 * (tier2Overdrive ? 0.78 : 0.58));
        for (int i = 0; i < bCount; i++) {
            level.addFreshEntity(NetherButterflyEntity.create(level, player, locked, i, 2 + i * 2, bDmg, false, !drained));
        }

        if (tier2Overdrive) {
            setNewbud(level, player, 0);
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 50, 1, false, false, false));
            if (player.getHealth() < player.getMaxHealth()) {
                player.heal(isJust ? 6.0F : 4.0F);
            }
        } else {
            addNewbud(level, player, drained ? 34 : 22);
        }
    }

    public static void detonateFlowerRift(
            ServerLevel level,
            Player player,
            Vec3 pos,
            float radius,
            float damage,
            boolean ultimateAnnihilate
    ) {
        NetherRiftEntity.spawnFlowerBurst(level, pos, radius, ultimateAnnihilate);
        AABB box = AABB.ofSize(pos.add(0.0, 1.0, 0.0), radius * 2.0, 5.0, radius * 2.0);
        List<LivingEntity> victims = level.getEntitiesOfClass(
                LivingEntity.class, box,
                e -> e != player && e.isAlive() && !e.isAlliedTo(player) && !(e instanceof Player)
                        && e.distanceToSqr(pos) <= radius * radius + 2.0
        );
        var magicSrc = player != null ? level.damageSources().indirectMagic(player, player) : level.damageSources().magic();
        for (LivingEntity v : victims) {
            if (ultimateAnnihilate) {
                annihilateEntity(level, player, v, false);
            } else {
                applyButterflyMark(level, v);
                v.invulnerableTime = 0;
                v.hurt(magicSrc, damage);
            }
        }
        level.sendParticles(ParticleTypes.WITCH, pos.x, pos.y + 0.8, pos.z, 22, radius * 0.35, 0.6, radius * 0.35, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 1.0, pos.z, 12, radius * 0.25, 0.8, radius * 0.25, 0.06);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.05F, 0.92F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.85F, 0.85F);
    }

    // =========================================================================
    // C-Key Skill: 「冥蝶瞬步」 Butterfly Step Dodge with i-frames
    // =========================================================================

    public static void performButterflyStep(ServerLevel level, ServerPlayer player, float forward, float strafe, boolean sneaking) {
        long now = level.getGameTime();
        if (!tryConsumeCooldown(LAST_STEP_TICK, player.getUUID(), now, STEP_MIN_GAP_TICKS)) {
            return;
        }
        STEP_IFRAME_UNTIL.put(player.getUUID(), now + STEP_IFRAME_TICKS);
        player.fallDistance = 0.0F;

        Vec3 startPos = player.position();
        float yawRad = (float) Math.toRadians(player.getYRot());
        Vec3 fwdVec = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
        Vec3 leftVec = new Vec3(Mth.cos(yawRad), 0.0, Mth.sin(yawRad));

        Vec3 dir;
        if (Math.abs(forward) < 0.05F && Math.abs(strafe) < 0.05F) {
            dir = fwdVec;
        } else {
            dir = fwdVec.scale(forward).add(leftVec.scale(strafe));
            dir = dir.lengthSqr() < 1.0E-4 ? fwdVec : dir.normalize();
        }

        double speed = (sneaking && forward < -0.2F) ? 1.25 : 1.42;
        double liftY = player.onGround() ? 0.18 : Math.max(player.getDeltaMovement().y * 0.25, 0.10);
        player.setDeltaMovement(dir.x * speed, liftY, dir.z * speed);
        player.hurtMarked = true;

        // Spawn 2 trailing spectral butterflies along the blink trail!
        int tier = tierOf(player.getMainHandItem());
        LivingEntity locked = getLockedTarget(level, player);
        float bDmg = (float) Math.max(5.0, CastoricePowerScanner.getTargetAttackForItem(player.getMainHandItem().getItem()) * 0.45);
        for (int i = 0; i < 2; i++) {
            level.addFreshEntity(NetherButterflyEntity.create(level, player, locked, i, 4 + i * 2,
                    tier >= 3 ? 99999.0F : bDmg, tier >= 3, true));
        }

        for (int i = 0; i <= 10; i++) {
            double t = i / 10.0;
            Vec3 p = startPos.add(dir.scale(t * 2.8)).add(0.0, 0.9, 0.0);
            level.sendParticles(ParticleTypes.WITCH, p.x, p.y, p.z, 2, 0.15, 0.20, 0.15, 0.02);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.10, 0.14, 0.10, 0.02);
            }
        }
        level.playSound(null, startPos.x, startPos.y, startPos.z,
                SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.65F, 1.55F);
        level.playSound(null, startPos.x, startPos.y, startPos.z,
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.70F, 1.72F);
    }

    // =========================================================================
    // Event Hooks: Mooncocoon Death Prevention, Dodge i-frames, Domain Vulnerability, HP-to-Newbud
    // =========================================================================

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        int tier = getHighestScytheTier(player);
        if (tier <= 0) {
            return;
        }

        long now = level.getGameTime();
        long readyTick = COCOON_READY_TICK.getOrDefault(player.getUUID(), 0L);
        if (now < readyTick) {
            return;
        }

        // Trigger 「掌中月茧」: prevent lethal death, lock HP, 2s invuln, knockback & heal!
        event.setCanceled(true);
        long cd = tier >= 3 ? COCOON_CD_ULTIMATE_TICKS : COCOON_CD_NORMAL_TICKS;
        COCOON_READY_TICK.put(player.getUUID(), now + cd);
        COCOON_IFRAME_UNTIL.put(player.getUUID(), now + COCOON_IFRAME_TICKS);

        player.setHealth(Math.min(player.getMaxHealth(), 4.0F));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 120, 1, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 2, false, false, true));

        NetherRiftEntity.spawnMooncocoon(level, player.position(), 6.0F);
        AABB pushBox = player.getBoundingBox().inflate(6.0, 3.0, 6.0);
        for (LivingEntity hostile : level.getEntitiesOfClass(LivingEntity.class, pushBox,
                e -> e != player && e.isAlive() && !e.isAlliedTo(player) && !(e instanceof Player))) {
            Vec3 away = hostile.position().subtract(player.position());
            Vec3 push = away.lengthSqr() < 0.01 ? new Vec3(0.0, 0.4, 1.0) : away.normalize();
            hostile.push(push.x * 1.4, 0.45, push.z * 1.4);
            applyButterflyMark(level, hostile);
        }

        addNewbud(level, player, 35);
        level.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.1, player.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0, player.getZ(), 28, 0.8, 0.8, 0.8, 0.08);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.85F, 1.25F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.35F);
        syncHud(level, player);
    }

    /**
     * Forge 1.20.1 counterpart of NeoForge 1.21.1's LivingIncomingDamageEvent: fired from LivingEntity#hurt
     * before armor mitigation. Used to cancel incoming damage during Mooncocoon / Butterfly Step i-frames.
     */
    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();

        // Player invulnerability frames (Mooncocoon shield or Butterfly Step Perfect Dodge)
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        Long cocoonUntil = COCOON_IFRAME_UNTIL.get(player.getUUID());
        if (cocoonUntil != null && now <= cocoonUntil) {
            event.setCanceled(true);
            return;
        }
        Long stepUntil = STEP_IFRAME_UNTIL.get(player.getUUID());
        if (stepUntil != null && now <= stepUntil) {
            event.setCanceled(true);
            if (tryConsumeCooldown(LAST_PERFECT_DODGE_TICK, player.getUUID(), now, STEP_IFRAME_TICKS)) {
                addNewbud(level, player, 25);
                level.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0, 0, 0, 0);
                level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0, player.getZ(), 16, 0.6, 0.5, 0.6, 0.06);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.90F, 1.75F);
            }
        }
    }

    /**
     * Forge 1.20.1 has no modifiable "incoming damage" hook beyond LivingHurtEvent, so the Nether Realm
     * Vulnerability Aura (+30% damage taken by enemies inside any active domain) is applied here.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof ServerPlayer) {
            return;
        }
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        if (ACTIVE_DRAGON_IDS.isEmpty()) {
            return;
        }
        AABB check = entity.getBoundingBox().inflate(66.0, 48.0, 66.0);
        List<PolluxDragonEntity> domains = level.getEntitiesOfClass(PolluxDragonEntity.class, check);
        for (PolluxDragonEntity dom : domains) {
            if (!dom.isAlive()) {
                continue;
            }
            double dx = entity.getX() - dom.getX();
            double dz = entity.getZ() - dom.getZ();
            double r = dom.getRadius();
            if (dx * dx + dz * dz <= r * r) {
                event.setAmount(event.getAmount() * 1.30F);
                break;
            }
        }
    }

    /**
     * Forge 1.20.1's LivingDamageEvent is the post-mitigation counterpart of NeoForge 1.21.1's
     * LivingDamageEvent.Post (getAmount() == final damage after armor/enchantments).
     */
    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (event.getAmount() <= 0.1F || getHighestScytheTier(player) <= 0) {
            return;
        }
        if (getActiveDragon(level, player) == null) {
            int gain = Mth.clamp(Math.round(event.getAmount() * 2.5F), 2, 24);
            addNewbud(level, player, gain);
        }
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (event.getAmount() <= 0.25F || getHighestScytheTier(player) <= 0) {
            return;
        }
        if (getActiveDragon(level, player) == null
                && tryConsumeCooldown(LAST_HEAL_CHARGE_TICK, player.getUUID(), level.getGameTime(), HEAL_CHARGE_GAP_TICKS)) {
            int gain = Mth.clamp(Math.round(event.getAmount() * 2.2F), 1, 14);
            addNewbud(level, player, gain);
        }
    }

    // =========================================================================
    // Zero-Block-Break Ultimate Annihilation & Target Resolution
    // =========================================================================

    public static boolean isHostileOrValidTarget(ServerLevel level, Player owner, LivingEntity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate == owner) {
            return false;
        }
        if (candidate instanceof Player) {
            return false;
        }
        if (owner != null && candidate.isAlliedTo(owner)) {
            return false;
        }
        if (candidate instanceof TamableAnimal pet && pet.isTame()) {
            return false;
        }
        if (owner != null && getLockedTarget(level, owner) == candidate) {
            return true;
        }
        if (candidate instanceof Enemy || candidate instanceof EnderDragon) {
            return true;
        }
        return candidate instanceof Mob mob && mob.getTarget() instanceof Player;
    }

    public static void annihilateEntity(ServerLevel level, Player owner, Entity rawTarget, boolean directStrike) {
        if (rawTarget == null || !rawTarget.isAlive()) {
            return;
        }
        Entity unwrapped = rawTarget instanceof PartEntity<?> part && part.getParent() != null ? part.getParent() : rawTarget;
        if (!(unwrapped instanceof LivingEntity target) || target == owner || !target.isAlive()) {
            return;
        }
        if (target instanceof Player || (owner != null && target.isAlliedTo(owner))) {
            return;
        }
        if (!directStrike && !isHostileOrValidTarget(level, owner, target)) {
            return;
        }
        if (owner != null) {
            target.setLastHurtByPlayer(owner);
        }

        Vec3 pos = target.position();
        double ty = target.getY() + target.getBbHeight() * 0.5;
        level.sendParticles(ParticleTypes.FLASH, pos.x, ty, pos.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.WITCH, pos.x, ty, pos.z, 16, 0.45, 0.55, 0.45, 0.08);
        level.sendParticles(ParticleTypes.END_ROD, pos.x, ty, pos.z, 10, 0.35, 0.45, 0.35, 0.06);

        if (directStrike) {
            NetherRiftEntity.spawnMooncocoon(level, pos.add(0.0, 0.14, 0.0), 3.6F);
            level.playSound(null, pos.x, ty, pos.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.90F, 1.32F);
            level.playSound(null, pos.x, ty, pos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.42F, 1.55F);
        }

        var killSource = level.damageSources().genericKill();
        var playerSource = owner != null ? level.damageSources().playerAttack(owner) : killSource;
        float lethalDamage = Math.max(1_000_000.0F, target.getMaxHealth() * 100.0F);
        target.invulnerableTime = 0;

        if (target instanceof EnderDragon dragon) {
            dragon.hurt(dragon.head, killSource, lethalDamage);
            if (dragon.isAlive() && dragon.getHealth() > 0.0F) {
                dragon.setHealth(0.0F);
                dragon.die(playerSource);
            }
            return;
        }

        target.hurt(killSource, lethalDamage);
        if (target.isAlive()) {
            target.invulnerableTime = 0;
            target.setHealth(0.0F);
            target.die(playerSource);
        }
    }

    public static Vec3 resolveAimDir(Player player, LivingEntity lockedTarget) {
        if (lockedTarget != null && lockedTarget.isAlive() && lockedTarget.distanceToSqr(player) <= 72.0 * 72.0) {
            Vec3 delta = lockedTarget.getBoundingBox().getCenter().subtract(player.getEyePosition());
            if (delta.lengthSqr() > 1.0E-4) {
                return delta.normalize();
            }
        }
        return player.getLookAngle().normalize();
    }

    public static Vec3 resolveVoidCleftCenter(Level level, Player player, LivingEntity locked) {
        Vec3 aimDir = resolveAimDir(player, locked);
        Vec3 eyePos = player.getEyePosition();
        Vec3 desiredCenter = (locked != null && locked.isAlive() && locked.distanceToSqr(player) <= 22.0 * 22.0)
                ? locked.getBoundingBox().getCenter()
                : eyePos.add(aimDir.scale(10.2)).add(0.0, 0.25, 0.0);
        BlockHitResult wallHit = level.clip(new ClipContext(
                eyePos, desiredCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        if (wallHit.getType() == HitResult.Type.BLOCK) {
            Vec3 toHit = wallHit.getLocation().subtract(eyePos);
            double hitDist = toHit.length();
            double safeDist = Math.max(0.85, hitDist - 0.65);
            return hitDist > 1.0E-4
                    ? eyePos.add(toHit.scale(safeDist / hitDist))
                    : wallHit.getLocation();
        }
        return desiredCenter;
    }

    public static Vec3 resolveTargetPos(Level level, Player player, LivingEntity lockedTarget, double range) {
        if (lockedTarget != null && lockedTarget.isAlive() && lockedTarget.distanceToSqr(player) <= 72.0 * 72.0) {
            return lockedTarget.position();
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 end = eye.add(look.scale(range));

        AABB search = player.getBoundingBox().expandTowards(look.scale(range)).inflate(3.0);
        LivingEntity best = null;
        double bestDist = range * range;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search,
                ent -> ent != player && ent.isAlive() && !ent.isAlliedTo(player) && !(ent instanceof Player))) {
            var hit = e.getBoundingBox().inflate(1.2).clip(eye, end);
            if (hit.isPresent()) {
                double d2 = eye.distanceToSqr(hit.get());
                if (d2 < bestDist) {
                    bestDist = d2;
                    best = e;
                }
            }
        }
        if (best != null) {
            return best.position();
        }
        HitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            return blockHit.getLocation();
        }
        double openDist = Math.min(range * 0.35, 28.0);
        return eye.add(look.scale(openDist)).add(0.0, -0.8, 0.0);
    }

    public static Vec3 findGroundBelow(Level level, Vec3 pos, Player context, double maxDrop) {
        int bx = Mth.floor(pos.x);
        int bz = Mth.floor(pos.z);
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int startY = Mth.clamp(Mth.floor(pos.y + 0.5), minY, maxY);
        int botY = Math.max(minY, startY - Math.max(32, (int) Math.ceil(maxDrop)));

        net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos(bx, startY, bz);
        if (!level.isLoaded(cursor)) {
            return pos;
        }
        for (int y = startY; y >= botY; y--) {
            cursor.set(bx, y, bz);
            var st = level.getBlockState(cursor);
            if (st.isAir()) continue;
            if (!st.getFluidState().isEmpty()) {
                return new Vec3(pos.x, y + Mth.clamp(st.getFluidState().getHeight(level, cursor), 0.125F, 1.0F), pos.z);
            }
            if (st.is(net.minecraft.tags.BlockTags.LEAVES)) continue;
            var shape = st.getCollisionShape(level, cursor);
            if (!shape.isEmpty()) {
                return new Vec3(pos.x, y + Math.min(1.0, shape.max(net.minecraft.core.Direction.Axis.Y)), pos.z);
            }
        }
        int topY = Math.min(maxY, startY + 24);
        for (int y = startY + 1; y <= topY; y++) {
            cursor.set(bx, y, bz);
            var st = level.getBlockState(cursor);
            if (st.isAir() || st.getCollisionShape(level, cursor).isEmpty()) {
                return new Vec3(pos.x, y, pos.z);
            }
        }
        return pos;
    }

    public static void schedule(ServerLevel level, long runAtTick, Runnable action) {
        SCHEDULED_ACTIONS.add(new ScheduledAction(level, runAtTick, action));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (SCHEDULED_ACTIONS.isEmpty()) {
            return;
        }
        Iterator<ScheduledAction> it = SCHEDULED_ACTIONS.iterator();
        while (it.hasNext()) {
            ScheduledAction task = it.next();
            if (task.level().getServer() == null || !task.level().getServer().isRunning()) {
                it.remove();
                continue;
            }
            if (task.level().getGameTime() >= task.runAtTick()) {
                it.remove();
                task.action().run();
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        NEWBUD.remove(id);
        LOCKED_TARGET_IDS.remove(id);
        ACTIVE_DRAGON_IDS.remove(id);
        COCOON_READY_TICK.remove(id);
        COCOON_IFRAME_UNTIL.remove(id);
        STEP_IFRAME_UNTIL.remove(id);
        LAST_STEP_TICK.remove(id);
        LAST_PERFECT_DODGE_TICK.remove(id);
        LAST_QUICK_SKILL_TICK.remove(id);
        LAST_HEAL_CHARGE_TICK.remove(id);
        LAST_SIPHON_TICK.remove(id);
        LAST_NORMAL_SWING_TICK.remove(id);
        NORMAL_COMBO_STEP.remove(id);
        ULT_PRIME_UNTIL.remove(id);
        ULT_CHARGING.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        NEWBUD.clear();
        LOCKED_TARGET_IDS.clear();
        ACTIVE_DRAGON_IDS.clear();
        COCOON_READY_TICK.clear();
        COCOON_IFRAME_UNTIL.clear();
        STEP_IFRAME_UNTIL.clear();
        LAST_STEP_TICK.clear();
        LAST_PERFECT_DODGE_TICK.clear();
        LAST_QUICK_SKILL_TICK.clear();
        LAST_HEAL_CHARGE_TICK.clear();
        LAST_SIPHON_TICK.clear();
        LAST_NORMAL_SWING_TICK.clear();
        NORMAL_COMBO_STEP.clear();
        ULT_PRIME_UNTIL.clear();
        ULT_CHARGING.clear();
        SCHEDULED_ACTIONS.clear();
    }

    private static boolean tryConsumeCooldown(Map<UUID, Long> map, UUID id, long now, long cooldownTicks) {
        Long last = map.get(id);
        if (last != null && now >= last && (now - last) < cooldownTicks) {
            return false;
        }
        map.put(id, now);
        if (map.size() > 256) {
            map.entrySet().removeIf(entry -> now < entry.getValue() || (now - entry.getValue()) > 1200L);
        }
        return true;
    }
}
