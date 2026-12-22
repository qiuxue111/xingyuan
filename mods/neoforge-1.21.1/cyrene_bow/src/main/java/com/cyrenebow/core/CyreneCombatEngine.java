package com.cyrenebow.core;

import com.cyrenebow.entity.ElysiumDomainEntity;
import com.cyrenebow.entity.InfinityNovaEntity;
import com.cyrenebow.entity.IridescentStreamEntity;
import com.cyrenebow.entity.MemSpiritEntity;
import com.cyrenebow.entity.StarlightArrowEntity;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.cyrenebow.network.RecollectionSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side Honkai: Star Rail Cyrene (昔涟) Combat Engine:
 * - 【追忆】 Recollection (First Ult threshold 24, subsequent cycles 12!)
 * - 普攻《看，希望的起始！》 / 强化普攻《向着爱与明天♪》
 * - 战技结界《盛放吧！来世的乐土》: True-Damage aura for player & allies inside domain
 * - 终结技《诗的「◦」誓约的「∞」》: Piercing Golden Starburst Arrow + ∞ Supernova + Ripples of Past + Mem-Spirits + Team Cooldown Refresh
 * - Zero terrain destruction!
 */
public final class CyreneCombatEngine {
    public static final int FIRST_ULT_THRESHOLD = 24;
    public static final int REPEAT_ULT_THRESHOLD = 12;

    private static final Map<UUID, Integer> RECOLLECTION = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> HAS_CAST_FIRST_ULT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> RIPPLE_UNTIL_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DOMAIN_CD_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> QUICK_ARC_CD_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> STREAM_CD_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> STREAM_FIRED_THIS_HOLD = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_DOMAIN_ID = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_ULT_NOVA_ID = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_ULT_ARROW_ID = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ULT_ACTIVE_UNTIL_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ULT_PRIME_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ULT_CHARGING = new ConcurrentHashMap<>();
    private static final long ULT_PRIME_WINDOW_TICKS = 24L;

    private record AimSample(Vec3 point, long gameTime) {
    }

    private static final Map<UUID, AimSample> CLIENT_AIM_TARGETS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> APPLYING_TRUE_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private CyreneCombatEngine() {
    }

    public static int getHeldTier(Player player) {
        if (player == null) return 0;
        if (player.getMainHandItem().getItem() instanceof CyreneBowOriginItem b) return b.getTier();
        if (player.getOffhandItem().getItem() instanceof CyreneBowOriginItem b) return b.getTier();
        return 0;
    }

    public static int getHighestTierInInventory(Player player) {
        int best = getHeldTier(player);
        if (best >= 3) return 3;
        for (ItemStack s : player.getInventory().items) {
            if (s.getItem() instanceof CyreneBowOriginItem b) {
                best = Math.max(best, b.getTier());
                if (best >= 3) return 3;
            }
        }
        return best;
    }

    public static int getThreshold(UUID id) {
        return Boolean.TRUE.equals(HAS_CAST_FIRST_ULT.get(id)) ? REPEAT_ULT_THRESHOLD : FIRST_ULT_THRESHOLD;
    }

    public static int getRecollection(UUID id) {
        return RECOLLECTION.getOrDefault(id, 0);
    }

    public static int getUltimateTicksLeft(ServerLevel level, UUID id) {
        Integer novaId = ACTIVE_ULT_NOVA_ID.get(id);
        if (novaId != null) {
            Entity e = level.getEntity(novaId);
            if (e instanceof InfinityNovaEntity nova && nova.isAlive()) {
                return Math.max(1, InfinityNovaEntity.TOTAL_DURATION_TICKS - nova.tickCount);
            }
        }
        Integer arrowId = ACTIVE_ULT_ARROW_ID.get(id);
        if (arrowId != null) {
            Entity e = level.getEntity(arrowId);
            if (e instanceof StarlightArrowEntity arrow && arrow.isAlive()) {
                return InfinityNovaEntity.TOTAL_DURATION_TICKS;
            }
        }
        long now = level.getGameTime();
        long until = ULT_ACTIVE_UNTIL_TICK.getOrDefault(id, 0L);
        if (now < until && (until - now) <= InfinityNovaEntity.TOTAL_DURATION_TICKS + 40L) {
            return (int) (until - now);
        }
        // Clean stale lock markers cleanly
        ACTIVE_ULT_NOVA_ID.remove(id);
        ACTIVE_ULT_ARROW_ID.remove(id);
        ULT_ACTIVE_UNTIL_TICK.remove(id);
        return 0;
    }

    public static boolean isUltimateActive(ServerLevel level, UUID id) {
        return getUltimateTicksLeft(level, id) > 0;
    }

    public static void onUltimateEnded(ServerLevel level, UUID ownerId, int novaEntityId) {
        if (ownerId == null) return;
        Integer cur = ACTIVE_ULT_NOVA_ID.get(ownerId);
        if (cur != null && cur != novaEntityId) {
            return;
        }
        ACTIVE_ULT_NOVA_ID.remove(ownerId);
        ACTIVE_ULT_ARROW_ID.remove(ownerId);
        ULT_ACTIVE_UNTIL_TICK.remove(ownerId);
        RIPPLE_UNTIL_TICK.remove(ownerId);

        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(ownerId);
        if (sp != null) {
            syncHud(sp);
            if (canCastUltimate(sp)) {
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.85F, 1.55F);
            }
        }
    }

    public static boolean canCastUltimate(ServerPlayer player) {
        UUID id = player.getUUID();
        return getRecollection(id) >= getThreshold(id) && !isUltimateActive(player.serverLevel(), id);
    }

    public static boolean isInRippleState(ServerPlayer player) {
        long now = player.level().getGameTime();
        long until = RIPPLE_UNTIL_TICK.getOrDefault(player.getUUID(), 0L);
        return now < until && (until - now) <= InfinityNovaEntity.TOTAL_DURATION_TICKS + 40L;
    }

    public static void startUltimateKeyCharge(ServerPlayer player) {
        if (player == null || getHeldTier(player) < 3 || !canCastUltimate(player)) {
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

    public static void updateClientAimTarget(ServerPlayer player, Vec3 target) {
        if (player == null || target == null) return;
        if (!Double.isFinite(target.x) || !Double.isFinite(target.y) || !Double.isFinite(target.z)) return;
        if (target.distanceToSqr(player.getEyePosition()) <= 112.0 * 112.0) {
            CLIENT_AIM_TARGETS.put(player.getUUID(), new AimSample(target, player.serverLevel().getGameTime()));
        }
    }

    private static Vec3 resolveValidatedAimTarget(ServerLevel level, ServerPlayer player, Vec3 explicitAim, double fallbackRange) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();

        Vec3 candidate = explicitAim;
        if (candidate == null) {
            AimSample cached = CLIENT_AIM_TARGETS.get(player.getUUID());
            if (cached != null && (level.getGameTime() - cached.gameTime()) <= 12L) {
                candidate = cached.point();
            }
        }
        if (candidate != null
                && Double.isFinite(candidate.x) && Double.isFinite(candidate.y) && Double.isFinite(candidate.z)) {
            double dSq = candidate.distanceToSqr(eye);
            if (dSq >= 1.5 * 1.5 && dSq <= 112.0 * 112.0) {
                return candidate;
            }
        }
        // Fallback: server raycast from eye along look vector
        Vec3 farEnd = eye.add(look.scale(fallbackRange));
        var clip = level.clip(new net.minecraft.world.level.ClipContext(
                eye, farEnd,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                player
        ));
        return clip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? clip.getLocation() : farEnd;
    }

    public static void releaseUltimateKeyCharge(ServerPlayer player, Vec3 clientLanding) {
        if (player == null) return;
        UUID id = player.getUUID();
        Long startTick = ULT_PRIME_UNTIL.remove(id);
        boolean was = Boolean.TRUE.equals(ULT_CHARGING.remove(id));
        if (!was || startTick == null) return;
        if (!(player.getMainHandItem().getItem() instanceof CyreneBowOriginItem bow) || bow.getTier() < 3) {
            return;
        }
        long elapsed = player.level().getGameTime() - startTick;
        if (elapsed >= bow.getUltimateDrawTicks() - 1L && canCastUltimate(player)) {
            castUltimateOathOfInfinity(player.serverLevel(), player, bow, clientLanding);
        }
    }

    public static boolean isUltimateCharging(ServerPlayer player) {
        return player != null && Boolean.TRUE.equals(ULT_CHARGING.get(player.getUUID()));
    }

    public static void onChargeStarted(ServerPlayer player) {
        STREAM_FIRED_THIS_HOLD.remove(player.getUUID());
    }

    public static void addRecollection(ServerPlayer player, int amount) {
        // Strictly Tier 3 ONLY has Ultimate & Recollection!
        if (amount <= 0 || getHighestTierInInventory(player) < 3) return;
        UUID id = player.getUUID();
        int thresh = getThreshold(id);
        int prev = getRecollection(id);
        int next = Math.min(thresh, prev + amount);
        RECOLLECTION.put(id, next);

        if (prev < thresh && next >= thresh && !isUltimateActive(player.serverLevel(), id)) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9F, 1.6F);
        }
        syncHud(player);
    }

    public static void syncHud(ServerPlayer player) {
        UUID id = player.getUUID();
        ServerLevel sl = player.serverLevel();
        long now = sl.getGameTime();
        int ultLeft = getUltimateTicksLeft(sl, id);
        int rippleLeft = (int) Math.max(0L, RIPPLE_UNTIL_TICK.getOrDefault(id, 0L) - now);
        int domainLeft = 0;
        boolean domainEternal = false;
        ElysiumDomainEntity dom = getActiveDomain(sl, id);
        if (dom != null && dom.isAlive()) {
            domainLeft = dom.getRemainingTicks();
            domainEternal = dom.isEternal();
        }
        PacketDistributor.sendToPlayer(player, new RecollectionSyncPayload(
                getRecollection(id),
                getThreshold(id),
                rippleLeft,
                domainLeft,
                domainEternal,
                ultLeft
        ));
    }

    public static ElysiumDomainEntity getActiveDomain(ServerLevel level, UUID ownerId) {
        Integer eid = ACTIVE_DOMAIN_ID.get(ownerId);
        if (eid == null) return null;
        Entity e = level.getEntity(eid);
        if (e instanceof ElysiumDomainEntity dom && dom.isAlive()) {
            return dom;
        }
        return null;
    }

    // =========================================================================
    // Tier 1 Precision Charge (RMB+LMB) & Tier 2/3 Free-Flow Infinite Charge Detached Iridescent Stream
    // =========================================================================
    public static void fireIridescentStream(ServerPlayer player, boolean perfect, Vec3 clientBowOrigin, Vec3 clientAimTarget) {
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof CyreneBowOriginItem bow) || bow.getTier() < 1) {
            return;
        }
        // Strictly block Iridescent Stream during Tier 3 LMB -> Hold RMB Ultimate Charge!
        if (isUltimateCharging(player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        UUID id = player.getUUID();
        long streamCdUntil = STREAM_CD_UNTIL.getOrDefault(id, 0L);
        if (now < streamCdUntil && (streamCdUntil - now) <= 20L) {
            return;
        }
        STREAM_CD_UNTIL.put(id, now + 6L); // server-side anti-spam guard (~0.3s)
        STREAM_FIRED_THIS_HOLD.put(id, Boolean.TRUE);

        int tier = bow.getTier();
        // Tier 1 uses precision timing bar (perfect = Super Stream, miss = Normal Stream); Tier 2/3 always Super Stream!
        boolean isSuper = (tier >= 2) || perfect;

        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 camUp = right.cross(look).normalize();

        var hand = player.getUsedItemHand();
        var arm = (hand == net.minecraft.world.InteractionHand.MAIN_HAND)
                ? player.getMainArm() : player.getMainArm().getOpposite();
        float armSign = (arm == net.minecraft.world.entity.HumanoidArm.RIGHT) ? 1.0F : -1.0F;

        // Server bow-hand arrow-rest coordinate (chest/hand level, NOT player's head!)
        Vec3 bodyRef = player.position().add(0.0, player.getBbHeight() * 0.70, 0.0);
        Vec3 origin = bodyRef.add(look.scale(0.95)).add(right.scale(armSign * 0.34)).add(camUp.scale(-0.04));
        if (clientBowOrigin != null && clientBowOrigin.distanceToSqr(bodyRef) <= 3.2 * 3.2) {
            origin = clientBowOrigin;
        }

        // Aim stream from bow arrow rest smoothly onto the player's exact screen-center crosshair target!
        Vec3 aimTarget = resolveValidatedAimTarget(level, player, clientAimTarget, 84.0);
        Vec3 streamDir = aimTarget.subtract(origin);
        streamDir = (streamDir.lengthSqr() > 1e-4) ? streamDir.normalize() : look;

        double tierBase = CyrenePowerScanner.getTierDamage(tier);
        float pulseDmg = (float) (tierBase * (isSuper ? 1.05 : 0.68));

        IridescentStreamEntity stream = IridescentStreamEntity.create(level, player, origin, streamDir, isSuper, tier, pulseDmg);
        level.addFreshEntity(stream);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                isSuper ? SoundEvents.BEACON_ACTIVATE : SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, isSuper ? 0.90F : 0.80F, isSuper ? 1.65F : 1.45F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, isSuper ? 0.60F : 0.42F, isSuper ? 1.55F : 1.35F);
        level.sendParticles(ParticleTypes.FLASH, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);

        // Only Tier 3 accumulates Recollection toward Ultimate (+4 per stream!)
        if (tier >= 3) {
            addRecollection(player, 4);
        }
    }

    // =========================================================================
    // Bow Draw Release: Tier 1 Normal / Tier 2 Quick Arrow / Tier 3 ONLY Ultimate!
    // =========================================================================
    public static void onBowRelease(ServerLevel level, ServerPlayer player, CyreneBowOriginItem bow, int usedTicks, float power) {
        int tier = bow.getTier();
        boolean firedStream = Boolean.TRUE.equals(STREAM_FIRED_THIS_HOLD.remove(player.getUUID()));

        if (usedTicks < 3) {
            return;
        }

        // If any tier (Tier 1 precision stream or Tier 2/3 free-flow stream) fired during this hold, release finishes cleanly!
        if (firedStream) {
            return;
        }

        boolean inRipple = (tier >= 3) && isInRippleState(player);
        double baseDmg = CyrenePowerScanner.getTierDamage(tier) * (0.55 + 0.65 * power);

        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawnPos = player.getEyePosition().add(look.scale(0.65)).add(0.0, -0.06, 0.0);
        Vec3 aimTarget = resolveValidatedAimTarget(level, player, null, 72.0);
        Vec3 fireDir = aimTarget.subtract(spawnPos);
        fireDir = fireDir.lengthSqr() > 1.0E-4 ? fireDir.normalize() : look;

        int mode = (inRipple || (tier >= 3 && power >= 0.99F))
                ? StarlightArrowEntity.MODE_ENHANCED
                : StarlightArrowEntity.MODE_NORMAL;
        float speed = mode == StarlightArrowEntity.MODE_ENHANCED ? 4.2F : (2.9F + 1.1F * power);
        float finalDmg = (float) (mode == StarlightArrowEntity.MODE_ENHANCED ? baseDmg * 1.35 : baseDmg);

        StarlightArrowEntity arrow = StarlightArrowEntity.create(
                level, player, spawnPos, fireDir.scale(speed), finalDmg, mode, tier
        );
        level.addFreshEntity(arrow);

        // Tier 3 in Ripple state launches a twin flanking crystal-petal arrow!
        if (tier >= 3 && inRipple) {
            Vec3 right = fireDir.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
            right = right.normalize();
            for (int sign : new int[]{-1, 1}) {
                Vec3 dir = fireDir.add(right.scale(sign * 0.06)).normalize();
                StarlightArrowEntity petal = StarlightArrowEntity.create(
                        level, player, spawnPos.add(right.scale(sign * 0.28)), dir.scale(3.4),
                        (float) (baseDmg * 0.55), StarlightArrowEntity.MODE_PETAL_HOMING, tier
                );
                level.addFreshEntity(petal);
            }
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9F, mode == StarlightArrowEntity.MODE_ENHANCED ? 1.45F : 1.25F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.65F);

        if (tier >= 3) {
            addRecollection(player, mode == StarlightArrowEntity.MODE_ENHANCED ? 3 : 2);
        }
    }

    // =========================================================================
    // Quick Left-Click Starlight Feather Arc (Close-range self-defense + +1 Recollection)
    // =========================================================================
    public static void performQuickStarArc(ServerLevel level, ServerPlayer player, CyreneBowOriginItem bow) {
        long now = level.getGameTime();
        long quickUntil = QUICK_ARC_CD_UNTIL.getOrDefault(player.getUUID(), 0L);
        if (now < quickUntil && (quickUntil - now) <= 20L) {
            return;
        }
        QUICK_ARC_CD_UNTIL.put(player.getUUID(), now + 8L);

        Vec3 look = player.getLookAngle().normalize();
        Vec3 origin = player.getEyePosition().add(look.scale(0.8));
        Vec3 aimTarget = resolveValidatedAimTarget(level, player, null, 48.0);
        Vec3 dartDir = aimTarget.subtract(origin);
        dartDir = dartDir.lengthSqr() > 1.0E-4 ? dartDir.normalize() : look;
        float dmg = (float) (CyrenePowerScanner.getTierDamage(bow.getTier()) * 0.55);

        // Quick homing crystal feather dart aimed dead-on screen center!
        StarlightArrowEntity dart = StarlightArrowEntity.create(
                level, player, origin, dartDir.scale(2.75), dmg, StarlightArrowEntity.MODE_PETAL_HOMING, bow.getTier()
        );
        level.addFreshEntity(dart);

        // Delicate close-range petal arc pushback
        AABB box = player.getBoundingBox().inflate(3.6, 1.8, 3.6).move(look.scale(1.8));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> isValidHostileTarget(player, e))) {
            dealStarlightDamage(level, player, target, dmg * 0.75F, false);
            Vec3 kb = target.position().subtract(player.position()).normalize().scale(0.45);
            target.push(kb.x, 0.16, kb.z);
        }

        level.sendParticles(ParticleTypes.END_ROD, origin.x + look.x * 1.1, origin.y + look.y * 1.1, origin.z + look.z * 1.1,
                8, 0.45, 0.35, 0.45, 0.03);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.8F);
        addRecollection(player, 1);
    }

    // =========================================================================
    // Skill (X key): 《盛放吧！来世的乐土》 Elysium True-Damage Domain
    // =========================================================================
    public static void tryCastElysiumDomain(ServerPlayer player) {
        int tier = getHeldTier(player);
        if (tier < 2) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        long cdUntil = DOMAIN_CD_UNTIL.getOrDefault(player.getUUID(), 0L);
        if (now < cdUntil && (cdUntil - now) <= 240L) {
            return;
        }

        DOMAIN_CD_UNTIL.put(player.getUUID(), now + (tier >= 3 ? 120L : 180L)); // 6s / 9s CD
        spawnOrRefreshDomain(level, player, tier, isInRippleState(player));
        addRecollection(player, 3);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.95F, 1.45F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.1F, 1.25F);
    }

    public static void spawnOrRefreshDomain(ServerLevel level, ServerPlayer player, int tier, boolean eternal) {
        int duration = eternal ? 12000 : (tier >= 3 ? 520 : 360);
        spawnOrRefreshDomain(level, player, tier, eternal, duration);
    }

    public static void spawnOrRefreshDomain(ServerLevel level, ServerPlayer player, int tier, boolean eternal, int durationTicks) {
        ElysiumDomainEntity existing = getActiveDomain(level, player.getUUID());
        if (existing != null && existing.isAlive()) {
            existing.discard();
        }
        float radius = tier >= 3 ? 34.0F : 22.0F;
        ElysiumDomainEntity domain = ElysiumDomainEntity.create(level, player, tier, radius, durationTicks, eternal);
        level.addFreshEntity(domain);
        ACTIVE_DOMAIN_ID.put(player.getUUID(), domain.getId());
        syncHud(player);
    }

    // =========================================================================
    // Ultimate: 《诗的「◦」誓约的「∞」》 Golden Starburst Celestial Arrow + Ripples + Team Refresh!
    // =========================================================================
    private static void castUltimateOathOfInfinity(ServerLevel level, ServerPlayer player, CyreneBowOriginItem bow, Vec3 clientLanding) {
        UUID id = player.getUUID();
        // Strict single-active-ultimate rule: cannot cast again until previous 60m ground iridescent field fully dissipates!
        if (isUltimateActive(level, id)) {
            return;
        }
        int tier = bow.getTier();

        // Consume Recollection & unlock 12-point repeat cycle (authentic HSR Cyrene talent!)
        RECOLLECTION.put(id, 0);
        HAS_CAST_FIRST_ULT.put(id, Boolean.TRUE);

        long now = level.getGameTime();
        // Whole Ultimate duration matches the exact 60m ground & plant iridescent dissipation time!
        int ultTotalTicks = InfinityNovaEntity.TOTAL_DURATION_TICKS;
        long lockUntil = now + ultTotalTicks + 4L;
        ULT_ACTIVE_UNTIL_TICK.put(id, lockUntil);
        RIPPLE_UNTIL_TICK.put(id, lockUntil);

        // Fire the iconic colossal piercing golden-white starburst celestial arrow synced 1:1 to exact screen-center landing point!
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawnPos = player.getEyePosition().add(look.scale(0.85)).add(0.0, -0.05, 0.0);
        float ultDmg = (float) (CyrenePowerScanner.getTierDamage(tier) * (tier >= 3 ? 4.8 : 3.2));

        Vec3 groundPos;
        if (clientLanding != null
                && Double.isFinite(clientLanding.x) && Double.isFinite(clientLanding.y) && Double.isFinite(clientLanding.z)
                && clientLanding.distanceToSqr(player.position()) <= 96.0 * 96.0) {
            groundPos = CyreneTargetResolver.findGroundBelow(level, clientLanding.add(0.0, 1.5, 0.0), player, 256.0, clientLanding);
        } else {
            CyreneTargetResolver.LandingPreview landing = CyreneTargetResolver.resolveUltimateLanding(level, player, 1.0F);
            groundPos = landing.groundPos();
        }
        Vec3 arrowDir = groundPos.add(0.0, 0.85, 0.0).subtract(spawnPos);
        arrowDir = arrowDir.lengthSqr() > 1.0E-4 ? arrowDir.normalize() : look;
        double travelDist = Math.max(4.8, spawnPos.distanceTo(groundPos));
        int detonateTick = Mth.clamp((int) Math.round(travelDist / 4.8), 1, 16);

        StarlightArrowEntity ultArrow = StarlightArrowEntity.create(
                level, player, spawnPos, arrowDir.scale(4.8), ultDmg, StarlightArrowEntity.MODE_ULTIMATE, tier
        );
        ultArrow.setPlannedNovaTarget(groundPos, detonateTick);
        level.addFreshEntity(ultArrow);
        ACTIVE_ULT_ARROW_ID.put(id, ultArrow.getId());

        // No redundant Elysium ring circle on Ultimate — the 60m InfinityNova iridescent ground itself grants the true-damage aura!
        // Summon Orbiting Mem-Spirit Sentinels synced to exact Ultimate duration!
        summonMemSpirits(level, player, tier, ultTotalTicks + 4);

        // Buff ALL friendly living entities & players in full 60m Ultimate range (full heal + positive buffs + cooldown reset!)
        double allyRange = InfinityNovaEntity.GROUND_RADIUS;
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(allyRange));
        for (LivingEntity entity : nearby) {
            if (isFriendlyEntity(entity)) {
                applyFriendlyMaxBuffs(level, entity, true);
            }
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.75F, 1.45F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.95F, 1.35F);
        syncHud(player);
    }

    private static void summonMemSpirits(ServerLevel level, ServerPlayer player, int tier, int durationTicks) {
        // Clear any old spirits owned by this player so count stays clean
        for (MemSpiritEntity old : level.getEntitiesOfClass(MemSpiritEntity.class, player.getBoundingBox().inflate(64.0))) {
            if (player.getUUID().equals(old.getOwnerUuid())) {
                old.discard();
            }
        }
        int count = tier >= 3 ? 2 : 1;
        for (int i = 0; i < count; i++) {
            MemSpiritEntity spirit = MemSpiritEntity.create(level, player, tier, durationTicks, i, count);
            level.addFreshEntity(spirit);
        }
    }

    public static void triggerInfinityNova(ServerLevel level, ServerPlayer owner, Vec3 center, int tier, float baseDamage) {
        InfinityNovaEntity nova = InfinityNovaEntity.create(level, owner, center, tier, baseDamage);
        level.addFreshEntity(nova);

        UUID id = owner.getUUID();
        long exactEnd = level.getGameTime() + InfinityNovaEntity.TOTAL_DURATION_TICKS;
        ACTIVE_ULT_NOVA_ID.put(id, nova.getId());
        ACTIVE_ULT_ARROW_ID.remove(id);
        ULT_ACTIVE_UNTIL_TICK.put(id, exactEnd);
        RIPPLE_UNTIL_TICK.put(id, exactEnd);
        syncHud(owner);
    }

    // =========================================================================
    // Damage Helper & Elysium True-Damage Trigger + Passives
    // =========================================================================
    public static void dealStarlightDamage(ServerLevel level, Player attacker, LivingEntity target, float amount, boolean ignoreArmorAndInvuln) {
        // Ironclad rule: Cyrene's Bow NEVER harms ANY friendly entity!
        if (target == null || !target.isAlive() || amount <= 0.0F || !isValidHostileTarget(attacker, target)) {
            return;
        }
        if (ignoreArmorAndInvuln) {
            target.invulnerableTime = 0;
            target.hurt(level.damageSources().indirectMagic(attacker, attacker), amount);
            if (target.isAlive() && target.getHealth() > 0.0F) {
                float trueBonus = amount * 0.45F;
                if (target.getHealth() <= trueBonus) {
                    target.hurt(level.damageSources().fellOutOfWorld(), trueBonus * 2.0F);
                } else {
                    target.setHealth(Math.max(0.5F, target.getHealth() - trueBonus));
                }
            }
        } else {
            target.hurt(level.damageSources().indirectMagic(attacker, attacker), amount);
        }
    }

    /**
     * Strict hostile-only targeting: Cyrene's Bow NEVER damages players, villagers, animals, pets, golems, or allays!
     */
    public static boolean isValidHostileTarget(Player owner, LivingEntity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate == owner) return false;
        if (candidate instanceof Player) return false;
        if (candidate instanceof Enemy) return true;
        return candidate instanceof Mob mob && mob.getTarget() instanceof Player;
    }

    /**
     * Any non-hostile living entity (players, villagers, animals, tamed pets, iron/snow golems, allays, etc.).
     */
    public static boolean isFriendlyEntity(LivingEntity candidate) {
        if (candidate == null || !candidate.isAlive()) return false;
        if (candidate instanceof Player) return true;
        if (candidate instanceof Enemy) return false;
        return !(candidate instanceof Mob mob && mob.getTarget() instanceof Player);
    }

    /**
     * Maxed-out debuff suite for hostile mobs!
     * Special Minecraft rule: Undead mobs receive Instant Health (HEAL) as a heavy holy debuff/damage,
     * while living hostile mobs receive Poison + Instant Damage, plus full universal debuffs on ALL hostiles!
     */
    public static void applyHostileMaxDebuffs(ServerLevel level, LivingEntity target, boolean heavyBurst) {
        if (target == null || !target.isAlive() || isFriendlyEntity(target)) return;
        int dur = heavyBurst ? 260 : 120; // 13s on impact / 6s aura pulse
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, dur, heavyBurst ? 3 : 2, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, dur, heavyBurst ? 2 : 1, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, dur, 2, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, Math.min(dur, 200), 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.GLOWING, dur + 40, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.WITHER, heavyBurst ? 200 : 100, heavyBurst ? 2 : 1, false, true));

        // Undead mobs: Instant Health (治疗) IS the lethal debuff! Living hostiles: Poison + Harm!
        if (target.getType().is(EntityTypeTags.UNDEAD)) {
            target.addEffect(new MobEffectInstance(MobEffects.HEAL, 1, heavyBurst ? 2 : 1, false, true));
        } else {
            target.addEffect(new MobEffectInstance(MobEffects.POISON, heavyBurst ? 200 : 100, heavyBurst ? 2 : 1, false, true));
            if (heavyBurst) {
                target.addEffect(new MobEffectInstance(MobEffects.HARM, 1, 1, false, true));
            }
        }
    }

    /**
     * Full positive buff blessing & healing for ALL friendly entities (players, villagers, pets, golems, animals)!
     */
    public static void applyFriendlyMaxBuffs(ServerLevel level, LivingEntity ally, boolean resetPlayerCooldowns) {
        if (ally == null || !ally.isAlive() || !isFriendlyEntity(ally)) return;
        ally.setHealth(ally.getMaxHealth());
        int dur = resetPlayerCooldowns ? 320 : 120;
        ally.addEffect(new MobEffectInstance(MobEffects.REGENERATION, dur, 2, false, true));
        ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, dur, 1, false, true));
        ally.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, dur, 2, false, true));
        ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, dur, 1, false, true));
        ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, dur, 1, false, true));
        ally.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, dur, 0, false, true));

        if (resetPlayerCooldowns && ally instanceof Player p) {
            for (int slot = 0; slot < 9; slot++) {
                ItemStack s = p.getInventory().getItem(slot);
                if (!s.isEmpty()) p.getCooldowns().removeCooldown(s.getItem());
            }
            if (!p.getOffhandItem().isEmpty()) {
                p.getCooldowns().removeCooldown(p.getOffhandItem().getItem());
            }
        }
        level.sendParticles(ParticleTypes.HEART, ally.getX(), ally.getY() + ally.getBbHeight() + 0.3, ally.getZ(),
                3, 0.4, 0.3, 0.4, 0.02);
    }

    private static boolean isAllyOf(Player owner, Entity attacker) {
        if (attacker == owner) return true;
        return attacker instanceof LivingEntity le && isFriendlyEntity(le);
    }

    /**
     * Core HSR Cyrene Skill: Every hit dealt by the player or allies inside 【盛放吧！来世的乐土】
     * triggers a golden-pink armor-ignoring TRUE DAMAGE starburst!
     */
    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (Boolean.TRUE.equals(APPLYING_TRUE_DAMAGE.get())) return;
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || !victim.isAlive()) return;
        float originalDmg = event.getNewDamage();
        if (originalDmg <= 0.5F) return;

        Entity attacker = event.getSource().getEntity();
        if (attacker == null) return;

        // Check if victim or attacker stands inside any active Elysium Domain OR 60m InfinityNova iridescent field!
        boolean triggered = false;
        List<ElysiumDomainEntity> domains = level.getEntitiesOfClass(
                ElysiumDomainEntity.class, victim.getBoundingBox().inflate(36.0)
        );
        for (ElysiumDomainEntity dom : domains) {
            if (!dom.isAlive()) continue;
            double r2 = dom.getRadius() * dom.getRadius();
            boolean inZone = victim.distanceToSqr(dom) <= r2 || attacker.distanceToSqr(dom) <= r2;
            if (!inZone) continue;

            Player domOwner = dom.getOwnerPlayer(level);
            if (domOwner == null || !isAllyOf(domOwner, attacker) || !isValidHostileTarget(domOwner, victim)) {
                continue;
            }
            applyDomainTrueDamageBurst(level, domOwner, attacker, victim, originalDmg, dom.getTier() >= 3 ? 0.60F : 0.35F);
            triggered = true;
            break;
        }
        if (!triggered) {
            List<InfinityNovaEntity> novas = level.getEntitiesOfClass(
                    InfinityNovaEntity.class, victim.getBoundingBox().inflate(InfinityNovaEntity.GROUND_RADIUS + 4.0)
            );
            for (InfinityNovaEntity nova : novas) {
                if (!nova.isAlive()) continue;
                float r = nova.computeActiveGroundRadius(nova.tickCount);
                if (r <= 1.0F) continue;
                double r2 = (double) r * r;
                double vdx = victim.getX() - nova.getX(), vdz = victim.getZ() - nova.getZ();
                double adx = attacker.getX() - nova.getX(), adz = attacker.getZ() - nova.getZ();
                if (vdx * vdx + vdz * vdz > r2 && adx * adx + adz * adz > r2) continue;

                Player novaOwner = nova.getOwnerPlayer(level);
                if (novaOwner == null || !isAllyOf(novaOwner, attacker) || !isValidHostileTarget(novaOwner, victim)) {
                    continue;
                }
                applyDomainTrueDamageBurst(level, novaOwner, attacker, victim, originalDmg, 0.60F);
                break;
            }
        }
    }

    private static void applyDomainTrueDamageBurst(
            ServerLevel level, Player domOwner, Entity attacker, LivingEntity victim, float originalDmg, float ratio
    ) {
        float trueDmg = Math.max(4.0F, originalDmg * ratio);

        APPLYING_TRUE_DAMAGE.set(Boolean.TRUE);
        try {
            victim.invulnerableTime = 0;
            if (victim.getHealth() <= trueDmg) {
                victim.hurt(level.damageSources().indirectMagic(domOwner, domOwner), trueDmg * 2.0F);
            } else {
                victim.setHealth(victim.getHealth() - trueDmg);
                victim.hurt(level.damageSources().magic(), 0.01F);
            }
            level.sendParticles(ParticleTypes.CHERRY_LEAVES,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(),
                    5, 0.35, 0.35, 0.35, 0.03);
            level.sendParticles(ParticleTypes.END_ROD,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(),
                    3, 0.25, 0.25, 0.25, 0.05);
        } finally {
            APPLYING_TRUE_DAMAGE.set(Boolean.FALSE);
        }

        // Allies acting inside the field feed +1 Recollection to Cyrene!
        if (domOwner instanceof ServerPlayer sp && attacker != domOwner && level.getGameTime() % 10 == 0) {
            addRecollection(sp, 1);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer sp && getHeldTier(sp) >= 1) {
            addRecollection(sp, 2);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        int heldTier = getHeldTier(sp);
        long now = sp.level().getGameTime();

        if (heldTier >= 3 && now % 20 == 0) {
            // Tier 3 Oath Blessing passives
            sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 50, 1, true, false));
            sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 50, 1, true, false));
            sp.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 50, 0, true, false));
            if (!sp.onGround() && sp.getDeltaMovement().y < -0.15 && sp.isUsingItem()) {
                // Graceful airborne bow-draw hover glide!
                sp.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 12, 0, true, false));
            }
        }
        // Passive gentle Recollection trickle for Tier 3 ("众愿啊，汇流如歌")
        if (heldTier >= 3 && now % 40 == 0) {
            addRecollection(sp, 1);
        }
        // Periodic HUD sync while holding any Cyrene Bow
        if (heldTier >= 1 && now % 10 == 0) {
            syncHud(sp);
        }
    }

    private static void clearPlayerState(UUID id) {
        RECOLLECTION.remove(id);
        HAS_CAST_FIRST_ULT.remove(id);
        RIPPLE_UNTIL_TICK.remove(id);
        DOMAIN_CD_UNTIL.remove(id);
        QUICK_ARC_CD_UNTIL.remove(id);
        STREAM_CD_UNTIL.remove(id);
        STREAM_FIRED_THIS_HOLD.remove(id);
        ACTIVE_DOMAIN_ID.remove(id);
        ACTIVE_ULT_NOVA_ID.remove(id);
        ACTIVE_ULT_ARROW_ID.remove(id);
        ULT_ACTIVE_UNTIL_TICK.remove(id);
        ULT_PRIME_UNTIL.remove(id);
        ULT_CHARGING.remove(id);
        CLIENT_AIM_TARGETS.remove(id);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayerState(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        RECOLLECTION.clear();
        HAS_CAST_FIRST_ULT.clear();
        RIPPLE_UNTIL_TICK.clear();
        DOMAIN_CD_UNTIL.clear();
        QUICK_ARC_CD_UNTIL.clear();
        STREAM_CD_UNTIL.clear();
        STREAM_FIRED_THIS_HOLD.clear();
        ACTIVE_DOMAIN_ID.clear();
        ACTIVE_ULT_NOVA_ID.clear();
        ACTIVE_ULT_ARROW_ID.clear();
        ULT_ACTIVE_UNTIL_TICK.clear();
        ULT_PRIME_UNTIL.clear();
        ULT_CHARGING.clear();
        CLIENT_AIM_TARGETS.clear();
    }
}
