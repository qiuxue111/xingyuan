package com.mikutwinblades.core;

import com.mikutwinblades.accessory.MikuAccessorySyncHandler;
import com.mikutwinblades.accessory.MikuEquippedSlotResolver;
import com.mikutwinblades.entity.MikuBoomerangBladeEntity;
import com.mikutwinblades.entity.MikuLyricMeteorEntity;
import com.mikutwinblades.entity.MikuSonicRippleEntity;
import com.mikutwinblades.entity.MikuSoundDomainEntity;
import com.mikutwinblades.entity.MikuWaveBeamEntity;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.network.SoundDomainCuePayload;
import com.mikutwinblades.network.TwinStateSyncPayload;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModParticles;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import com.mikutwinblades.network.ModNetworking;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative server-side combat choreographer for Miku Twin Tang-Dao · 01 (Stage 1 & Stage 2):
 * - Left-Click (All Stages): Alternating crisp dual-blade melee slash combo (tempo-scaled!)
 * - Right-Click (Stage 1): Curved boomerang spinning-blade throw -> chain left blade on tap/hold
 * - Right-Click (Stage 2): Homing boomerang throws -> Hold (>=0.45s) & Release to converge both blades and fire Miku Wave Beam!
 * - Left + Right Click (Stage 2): Unfold Sound Domain (音之领域) — jumps song to vocal start & rains 3D glowing lyrics onto enemies!
 */
public final class MikuTwinCombatEngine {
    private static final double MELEE_CLEAVE_RANGE_S1 = 3.65;
    private static final double MELEE_CLEAVE_RANGE_S2 = 4.25;
    private static final float MELEE_SLASH_DAMAGE_S1 = 9.0F;
    private static final float MELEE_SLASH_DAMAGE_S2 = 14.5F;
    private static final float THROW_CLEAVE_DAMAGE = 6.5F;
    private static final long BEAM_COOLDOWN_TICKS = 22L;
    private static final long DOMAIN_COOLDOWN_TICKS = 60L; // 3s anti-double-cast debounce; domain lasts one full song!

    private static final class HandSlot {
        int phase = MikuTwinPhase.IN_HAND;
        int phaseTicks = 0;
        int seq = 0;
        int projectileEntityId = -1;
        Vec3 queuedAimDir = Vec3.ZERO;
    }

    private static final class PlayerState {
        final HandSlot right = new HandSlot();
        final HandSlot left = new HandSlot();
        long lastRightStartTick = -100L;
        long lastLeftStartTick = -100L;
        long lastMeleeTick = -100L;
        long lastBeamTick = -100L;
        long lastDomainTick = -400L;
        long lastLyricMeteorTick = -100L;
        boolean nextMeleeLeft = false;
        int queuedLeftTimer = 0;
        int weaponForm = MikuTwinBladesItem.FORM_TANGDAO;
        int activeDomainEntityId = -1;
        int lyricTargetIndex = 0;
        float tempoSpeed = 1.0F;
        float effectiveBpm = 125.0F;
        float liveEnergy = 0.45F;
        boolean musicPlaying = false;
        boolean dirty = false;
    }

    private static final Map<UUID, PlayerState> STATES = new ConcurrentHashMap<>();

    private MikuTwinCombatEngine() {
    }

    private static PlayerState stateOf(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), k -> new PlayerState());
    }

    public static boolean isValidHostileTarget(ServerPlayer owner, LivingEntity target) {
        if (target == null || target == owner || !target.isAlive() || target.isAlliedTo(owner)) {
            return false;
        }
        if (target instanceof OwnableEntity own && owner.getUUID().equals(own.getOwnerUUID())) {
            return false;
        }
        if (target instanceof AbstractVillager || target instanceof IronGolem) {
            return false;
        }
        return true;
    }

    public static void onMusicTempoSync(ServerPlayer player, float speedMultiplier, float effectiveBpm, float liveEnergy, boolean playing) {
        if (player == null) {
            return;
        }
        PlayerState st = stateOf(player);
        st.musicPlaying = playing;
        st.effectiveBpm = playing ? Mth.clamp(effectiveBpm, 60.0F, 240.0F) : 125.0F;
        st.liveEnergy = playing ? Mth.clamp(liveEnergy, 0.0F, 1.0F) : 0.45F;
        float next = playing ? MikuTwinPhase.clampTempoSpeed(speedMultiplier) : 1.0F;
        if (Math.abs(next - st.tempoSpeed) >= 0.015F) {
            st.tempoSpeed = next;
            st.dirty = true;
        }
    }

    public static float getPlayerEffectiveBpm(UUID playerUuid) {
        if (playerUuid == null) return 125.0F;
        PlayerState st = STATES.get(playerUuid);
        return (st != null && st.musicPlaying) ? st.effectiveBpm : 125.0F;
    }

    public static float getPlayerLiveEnergy(UUID playerUuid) {
        if (playerUuid == null) return 0.45F;
        PlayerState st = STATES.get(playerUuid);
        return (st != null && st.musicPlaying) ? st.liveEnergy : 0.45F;
    }

    public static boolean isPlayerMusicPlaying(UUID playerUuid) {
        if (playerUuid == null) return false;
        PlayerState st = STATES.get(playerUuid);
        return st != null && st.musicPlaying;
    }

    /** Toggles weapon transmutation form (Short Tang-Dao <-> Twin Leeks) on held weapon or Curios/Accessories/Helmet weapon! */
    public static void onToggleWeaponForm(ServerPlayer player, boolean preferAccessory) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        boolean holdingMiku = main.getItem() instanceof MikuTwinBladesItem;
        boolean hasEquippedMiku = MikuEquippedSlotResolver.hasMikuWeaponEquipped(player);

        int newForm = -1;
        if (preferAccessory && hasEquippedMiku) {
            newForm = MikuEquippedSlotResolver.toggleEquippedMikuForm(player);
            MikuAccessorySyncHandler.broadcastPlayerVisuals(player);
        } else if (holdingMiku) {
            int cur = MikuTwinBladesItem.getWeaponForm(main);
            newForm = (cur == MikuTwinBladesItem.FORM_TWIN_LEEKS)
                    ? MikuTwinBladesItem.FORM_TANGDAO
                    : MikuTwinBladesItem.FORM_TWIN_LEEKS;
            MikuTwinBladesItem.setWeaponForm(main, newForm);
            PlayerState st = stateOf(player);
            st.weaponForm = newForm;
            st.dirty = true;
            syncState(player, st);
        } else if (hasEquippedMiku) {
            newForm = MikuEquippedSlotResolver.toggleEquippedMikuForm(player);
            MikuAccessorySyncHandler.broadcastPlayerVisuals(player);
        } else {
            return;
        }

        if (player.level() instanceof ServerLevel sl) {
            Vec3 p = player.position().add(0.0, 1.15, 0.0);
            sl.sendParticles(ModParticles.MIKU_NOTE.get(), p.x, p.y, p.z, 10, 0.45, 0.35, 0.45, 0.08);
        }
    }

    /** Left-Click (Stage 1 ONLY): Crisp alternating dual-blade melee slash attack! Stage 2/3 use LMB for homing throw instead. */
    public static void onMeleeSlashInput(ServerPlayer player, boolean held) {
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        int tier = MikuTwinBladesItem.getTierOf(main);
        if (tier != 1) {
            return;
        }
        long now = player.level().getGameTime();
        PlayerState st = stateOf(player);
        st.weaponForm = MikuTwinBladesItem.getWeaponForm(main);

        int slashDur = MikuTwinPhase.meleeSlashTicks(st.tempoSpeed);
        if ((now - st.lastMeleeTick) < Math.max(3, slashDur - 1)) {
            return;
        }
        if (st.right.phase == MikuTwinPhase.CONVERGE_BEAM || st.right.phase == MikuTwinPhase.DOMAIN_CAST) {
            return;
        }

        // Prefer alternating hand, automatically falling back to whichever hand currently holds a blade!
        boolean tryLeft = st.nextMeleeLeft;
        boolean leftAvail = st.left.phase == MikuTwinPhase.IN_HAND;
        boolean rightAvail = st.right.phase == MikuTwinPhase.IN_HAND;
        if (!leftAvail && !rightAvail) {
            return;
        }
        boolean useLeft = tryLeft ? leftAvail : !rightAvail;
        st.nextMeleeLeft = !useLeft;
        st.lastMeleeTick = now;

        HandSlot slot = useLeft ? st.left : st.right;
        slot.phase = MikuTwinPhase.MELEE_SLASH;
        slot.phaseTicks = 0;
        slot.seq++;
        st.dirty = true;
        syncState(player, st);

        if (player.level() instanceof ServerLevel sl) {
            Vec3 aim = player.getLookAngle().normalize();
            double range = (tier >= 3) ? 4.65 : ((tier >= 2) ? MELEE_CLEAVE_RANGE_S2 : MELEE_CLEAVE_RANGE_S1);
            float damage = (tier >= 3) ? 18.5F : ((tier >= 2) ? MELEE_SLASH_DAMAGE_S2 : MELEE_SLASH_DAMAGE_S1);
            performArcCleave(player, sl, aim, useLeft, range, damage, 0.18);

            Vec3 notePos = computeNoteFlankPos(player, useLeft);
            sl.sendParticles(ModParticles.MIKU_NOTE.get(), notePos.x, notePos.y, notePos.z, 2, 0.14, 0.10, 0.14, 0.03);
        }
    }

    /** Right-Click (Stage 1 = Curved Boomerang, Stage 2 = Homing Boomerang!). */
    public static void onThrowInput(ServerPlayer player, boolean held) {
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof MikuTwinBladesItem)) {
            return;
        }
        long now = player.level().getGameTime();
        PlayerState st = stateOf(player);
        st.weaponForm = MikuTwinBladesItem.getWeaponForm(main);
        if (st.right.phase == MikuTwinPhase.CONVERGE_BEAM || st.right.phase == MikuTwinPhase.DOMAIN_CAST) {
            return;
        }

        int stagger = MikuTwinPhase.chainStaggerTicks(st.tempoSpeed);

        boolean rightReady = (st.right.phase == MikuTwinPhase.IN_HAND || st.right.phase == MikuTwinPhase.MELEE_SLASH)
                && (now - st.lastLeftStartTick) >= stagger
                && st.left.phase != MikuTwinPhase.WINDUP_THROW;
        if (rightReady) {
            beginWindup(player, st, false, now);
            return;
        }

        boolean rightOut = st.right.phase == MikuTwinPhase.WINDUP_THROW || st.right.phase == MikuTwinPhase.AIRBORNE;
        if (rightOut && (st.left.phase == MikuTwinPhase.IN_HAND || st.left.phase == MikuTwinPhase.MELEE_SLASH)) {
            if ((now - st.lastRightStartTick) >= stagger) {
                beginWindup(player, st, true, now);
            } else if (!held) {
                st.queuedLeftTimer = Math.max(4, stagger + 3);
            }
        }
    }

    /** Stage 2 Right-Click Release (after >= 0.45s hold): Recall both blades to hands & unleash Miku Wave Beam! */
    public static void onReleaseWaveBeam(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        int tier = MikuTwinBladesItem.getTierOf(main);
        if (tier < 2) {
            return;
        }
        if (!(player.level() instanceof ServerLevel sl)) {
            return;
        }
        long now = sl.getGameTime();
        PlayerState st = stateOf(player);
        if ((now - st.lastBeamTick) < BEAM_COOLDOWN_TICKS) {
            return;
        }
        st.lastBeamTick = now;
        st.queuedLeftTimer = 0;

        // Immediately recall any currently flying boomerang blades so BOTH blades converge right in front of hands!
        recallAirborneBlades(sl, st);

        st.right.phase = MikuTwinPhase.CONVERGE_BEAM;
        st.right.phaseTicks = 0;
        st.right.seq++;
        st.left.phase = MikuTwinPhase.CONVERGE_BEAM;
        st.left.phaseTicks = 0;
        st.left.seq++;
        st.dirty = true;
        syncState(player, st);

        Vec3 aim = player.getLookAngle().normalize();
        Vec3 muzzle = player.getEyePosition().add(aim.scale(0.95)).add(0.0, -0.22, 0.0);
        MikuWaveBeamEntity beam = MikuWaveBeamEntity.create(sl, player, muzzle, aim, tier >= 3 ? 16.5F : 13.5F);
        sl.addFreshEntity(beam);

        // Wide peripheral note sparks on beam release (weapon synthesized SFX removed per user preference)
        Vec3 flankR = computeNoteFlankPos(player, false);
        Vec3 flankL = computeNoteFlankPos(player, true);
        sl.sendParticles(ModParticles.MIKU_NOTE.get(), flankR.x, flankR.y, flankR.z, 5, 0.2, 0.16, 0.2, 0.07);
        sl.sendParticles(ModParticles.MIKU_NOTE.get(), flankL.x, flankL.y, flankL.z, 5, 0.2, 0.16, 0.2, 0.07);
    }

    /** Stage 3 Exclusive Left + Right Click: Unfold Sound Domain (音之领域) lasting one full song! */
    public static void onCastSoundDomain(ServerPlayer player, boolean hasLrc, int songDurationTicks) {
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (MikuTwinBladesItem.getTierOf(main) < 3) {
            return;
        }
        if (!(player.level() instanceof ServerLevel sl)) {
            return;
        }
        long now = sl.getGameTime();
        PlayerState st = stateOf(player);
        long remain = DOMAIN_COOLDOWN_TICKS - (now - st.lastDomainTick);
        if (remain > 0) {
            return;
        }
        st.lastDomainTick = now;
        st.queuedLeftTimer = 0;

        // Discard any old domain entity cleanly
        if (st.activeDomainEntityId >= 0 && sl.getEntity(st.activeDomainEntityId) instanceof MikuSoundDomainEntity oldDom) {
            oldDom.discard();
        }
        recallAirborneBlades(sl, st);

        int dur = (songDurationTicks > 0) ? songDurationTicks : MikuSoundDomainEntity.DEFAULT_DURATION_TICKS;
        MikuSoundDomainEntity domain = MikuSoundDomainEntity.create(sl, player, hasLrc, dur);
        sl.addFreshEntity(domain);
        st.activeDomainEntityId = domain.getId();
        st.lastLyricMeteorTick = now - 20L;

        st.right.phase = MikuTwinPhase.DOMAIN_CAST;
        st.right.phaseTicks = 0;
        st.right.seq++;
        st.left.phase = MikuTwinPhase.DOMAIN_CAST;
        st.left.phaseTicks = 0;
        st.left.seq++;
        st.dirty = true;
        syncState(player, st);

        // Notify caster client to start or seamlessly continue custom music for one full song!
        ModNetworking.sendToPlayer(player, new SoundDomainCuePayload(domain.getId(), domain.getMaxLifeTicks()));

        // Emit an immediate opening sonic ripple right under the player's feet as the domain unfolds!
        float openIntensity = Math.max(0.70F, st.liveEnergy);
        MikuSonicRippleEntity openRipple = MikuSonicRippleEntity.create(sl, player, domain.getDomainRadius(), openIntensity, 26);
        sl.addFreshEntity(openRipple);
    }

    /** Updates active Sound Domain exact song duration once async track finishes loading, or ends it cleanly when song finishes or is cancelled! */
    public static void onSyncSoundDomain(ServerPlayer player, int remainingTicks, boolean hasLrc, boolean endNow) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) {
            return;
        }
        PlayerState st = STATES.get(player.getUUID());
        if (endNow) {
            if (st != null && st.activeDomainEntityId >= 0) {
                Entity ent = sl.getEntity(st.activeDomainEntityId);
                if (ent instanceof MikuSoundDomainEntity domain) {
                    domain.discard();
                }
                st.activeDomainEntityId = -1;
            }
            // Failsafe: discard any Sound Domain entity in range owned by this player so no stray domain can remain!
            int ownerId = player.getId();
            for (MikuSoundDomainEntity dom : sl.getEntitiesOfClass(
                    MikuSoundDomainEntity.class,
                    player.getBoundingBox().inflate(96.0),
                    d -> d.isAlive() && d.getOwnerId() == ownerId)) {
                dom.discard();
            }
            return;
        }
        if (st == null || st.activeDomainEntityId < 0) {
            return;
        }
        Entity ent = sl.getEntity(st.activeDomainEntityId);
        if (!(ent instanceof MikuSoundDomainEntity domain) || !domain.isAlive()) {
            st.activeDomainEntityId = -1;
            return;
        }
        domain.updateLifetimeAndLrc(remainingTicks, hasLrc);
    }

    /** Paused per user request: Sound Domain now unleashes beat-frequency ground sonic ripples instead of falling lyrics. */
    public static void onLyricStrike(ServerPlayer player, String lyricText, int revealTicks) {
        // Intentionally disabled while Sound Domain uses beat-synced ground ripples + 360° audio visualizer
    }

    public static void spawnLyricMeteorInDomain(ServerPlayer owner, MikuSoundDomainEntity domain, String lyricText, int revealTicks) {
        if (!(owner.level() instanceof ServerLevel sl)) {
            return;
        }
        PlayerState st = stateOf(owner);
        domain.markLyricSpawned();

        float rad = domain.getDomainRadius();
        AABB box = new AABB(domain.position(), domain.position()).inflate(rad, 12.0, rad);
        List<LivingEntity> enemies = sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidHostileTarget(owner, e));
        enemies.sort(Comparator.comparingDouble(e -> e.distanceToSqr(owner)));

        LivingEntity chosen = null;
        Vec3 targetPos;
        if (!enemies.isEmpty()) {
            chosen = enemies.get(st.lyricTargetIndex % enemies.size());
            st.lyricTargetIndex++;
            targetPos = chosen.position().add(0.0, chosen.getBbHeight() * 0.35, 0.0);
        } else {
            Vec3 look = owner.getLookAngle();
            Vec3 horiz = new Vec3(look.x, 0.0, look.z);
            if (horiz.lengthSqr() < 1e-4) horiz = new Vec3(0.0, 0.0, 1.0);
            else horiz = horiz.normalize();
            Vec3 right = horiz.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
            double fwdDist = 6.0 + sl.random.nextDouble() * 6.0;
            double sideOff = (sl.random.nextDouble() - 0.5) * 8.0;
            targetPos = owner.position().add(horiz.scale(fwdDist)).add(right.scale(sideOff));
        }

        double skyOffX = (sl.random.nextDouble() - 0.5) * 2.6;
        double skyOffZ = (sl.random.nextDouble() - 0.5) * 2.6;
        Vec3 startPos = targetPos.add(skyOffX, 7.2 + sl.random.nextDouble() * 1.6, skyOffZ);

        MikuLyricMeteorEntity meteor = MikuLyricMeteorEntity.create(sl, owner, lyricText, startPos, targetPos, chosen, revealTicks);
        sl.addFreshEntity(meteor);
    }

    private static void recallAirborneBlades(ServerLevel sl, PlayerState st) {
        for (HandSlot slot : new HandSlot[]{st.right, st.left}) {
            if (slot.projectileEntityId >= 0) {
                Entity e = sl.getEntity(slot.projectileEntityId);
                if (e instanceof MikuBoomerangBladeEntity b && b.isAlive()) {
                    b.discard();
                }
                slot.projectileEntityId = -1;
            }
        }
    }

    private static void beginWindup(ServerPlayer player, PlayerState st, boolean isLeft, long now) {
        HandSlot slot = isLeft ? st.left : st.right;
        slot.phase = MikuTwinPhase.WINDUP_THROW;
        slot.phaseTicks = 0;
        slot.seq++;
        slot.projectileEntityId = -1;
        slot.queuedAimDir = player.getLookAngle().normalize();
        if (isLeft) {
            st.lastLeftStartTick = now;
            st.queuedLeftTimer = 0;
        } else {
            st.lastRightStartTick = now;
        }
        st.dirty = true;
        syncState(player, st);
    }

    public static void onBladeReturned(ServerPlayer owner, boolean isLeft, int entityId) {
        PlayerState st = STATES.get(owner.getUUID());
        if (st == null) {
            return;
        }
        HandSlot slot = isLeft ? st.left : st.right;
        if (slot.projectileEntityId != -1 && slot.projectileEntityId != entityId) {
            return;
        }
        slot.projectileEntityId = -1;
        if (slot.phase == MikuTwinPhase.CONVERGE_BEAM || slot.phase == MikuTwinPhase.DOMAIN_CAST) {
            return;
        }
        slot.phase = MikuTwinPhase.CATCHING;
        slot.phaseTicks = 0;
        slot.seq++;
        st.dirty = true;

        if (owner.level() instanceof ServerLevel sl) {
            Vec3 notePos = computeNoteFlankPos(owner, isLeft);
            sl.sendParticles(ModParticles.MIKU_NOTE.get(),
                    notePos.x, notePos.y, notePos.z, 4, 0.16, 0.12, 0.16, 0.04);
        }
        syncState(owner, st);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        int tier = MikuTwinBladesItem.getTierOf(main);
        if (tier <= 0 || !player.isAlive()) {
            resetIfNeeded(player, st);
            return;
        }

        long now = player.level().getGameTime();
        st.weaponForm = MikuTwinBladesItem.getWeaponForm(main);

        tickHand(player, st, false, tier);
        tickHand(player, st, true, tier);

        int stagger = MikuTwinPhase.chainStaggerTicks(st.tempoSpeed);
        if (st.queuedLeftTimer > 0) {
            st.queuedLeftTimer--;
            boolean rightOut = st.right.phase == MikuTwinPhase.WINDUP_THROW || st.right.phase == MikuTwinPhase.AIRBORNE;
            if (rightOut && st.left.phase == MikuTwinPhase.IN_HAND
                    && (now - st.lastRightStartTick) >= stagger) {
                beginWindup(player, st, true, now);
            }
        }

        if (st.dirty) {
            syncState(player, st);
            st.dirty = false;
        }
    }

    private static void tickHand(ServerPlayer player, PlayerState st, boolean isLeft, int tier) {
        HandSlot slot = isLeft ? st.left : st.right;
        if (slot.phase == MikuTwinPhase.IN_HAND) {
            return;
        }
        slot.phaseTicks++;

        int windupTotal = MikuTwinPhase.windupTotalTicks(st.tempoSpeed);
        int releaseTick = MikuTwinPhase.releaseTick(st.tempoSpeed);
        int flightTicks = MikuTwinPhase.boomerangFlightTicks(st.tempoSpeed);
        int catchTicks = MikuTwinPhase.catchTicks(st.tempoSpeed);
        int meleeTicks = MikuTwinPhase.meleeSlashTicks(st.tempoSpeed);

        if (slot.phase == MikuTwinPhase.WINDUP_THROW) {
            if (slot.phaseTicks == releaseTick) {
                launchBoomerang(player, st, slot, isLeft, flightTicks, tier >= 2);
            }
            if (slot.phaseTicks >= windupTotal) {
                slot.phase = MikuTwinPhase.AIRBORNE;
                slot.phaseTicks = 0;
                slot.seq++;
                st.dirty = true;
            }
        } else if (slot.phase == MikuTwinPhase.AIRBORNE) {
            boolean alive = slot.projectileEntityId >= 0
                    && player.level().getEntity(slot.projectileEntityId) instanceof MikuBoomerangBladeEntity b
                    && b.isAlive();
            if (!alive && slot.phaseTicks > 2) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.projectileEntityId = -1;
                slot.seq++;
                st.dirty = true;
            } else if (slot.phaseTicks > flightTicks + 22) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.projectileEntityId = -1;
                slot.seq++;
                st.dirty = true;
            }
        } else if (slot.phase == MikuTwinPhase.CATCHING) {
            if (slot.phaseTicks >= catchTicks) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.seq++;
                st.dirty = true;
            }
        } else if (slot.phase == MikuTwinPhase.MELEE_SLASH) {
            if (slot.phaseTicks >= meleeTicks) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.seq++;
                st.dirty = true;
            }
        } else if (slot.phase == MikuTwinPhase.CONVERGE_BEAM) {
            if (slot.phaseTicks >= MikuTwinPhase.CONVERGE_BEAM_TICKS) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.seq++;
                st.dirty = true;
            }
        } else if (slot.phase == MikuTwinPhase.DOMAIN_CAST) {
            if (slot.phaseTicks >= MikuTwinPhase.DOMAIN_CAST_TICKS) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.seq++;
                st.dirty = true;
            }
        }
    }

    private static void launchBoomerang(ServerPlayer player, PlayerState st, HandSlot slot, boolean isLeft, int flightTicks, boolean homing) {
        if (!(player.level() instanceof ServerLevel sl)) {
            return;
        }
        Vec3 aim = player.getLookAngle().normalize();
        Vec3 handPos = computeHandWorldPos(player, isLeft);
        Vec3 notePos = computeNoteFlankPos(player, isLeft);

        if (!homing) {
            performArcCleave(player, sl, aim, isLeft, 3.35, THROW_CLEAVE_DAMAGE, 0.25);
        }

        MikuBoomerangBladeEntity blade = new MikuBoomerangBladeEntity(ModEntities.BOOMERANG_BLADE.get(), sl);
        blade.configureLaunch(player, handPos, aim, isLeft, st.weaponForm, flightTicks, homing);
        sl.addFreshEntity(blade);
        slot.projectileEntityId = blade.getId();

        sl.sendParticles(ModParticles.MIKU_NOTE.get(),
                notePos.x, notePos.y, notePos.z,
                4, 0.16, 0.12, 0.16, 0.05);
    }

    private static void performArcCleave(ServerPlayer player, ServerLevel sl, Vec3 aim, boolean isLeft, double range, float damage, double minDot) {
        Vec3 eye = player.getEyePosition();
        AABB box = player.getBoundingBox().inflate(range);
        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidHostileTarget(player, e))) {
            Vec3 toTarget = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(eye);
            double dist = toTarget.length();
            if (dist > range || dist < 1e-4) {
                continue;
            }
            if (toTarget.normalize().dot(aim) < minDot) {
                continue;
            }
            target.invulnerableTime = 0;
            if (target.hurt(player.damageSources().playerAttack(player), damage)) {
                Vec3 hitPos = target.position().add(0, target.getBbHeight() * 0.55, 0);
                sl.sendParticles(ModParticles.MIKU_NOTE.get(), hitPos.x, hitPos.y, hitPos.z, 5, 0.25, 0.25, 0.25, 0.07);
            }
        }
    }

    public static Vec3 computeHandWorldPos(LivingEntity entity, boolean isLeft) {
        Vec3 eye = entity.getEyePosition();
        Vec3 look = entity.getLookAngle().normalize();
        Vec3 horizFwd = new Vec3(look.x, 0.0, look.z);
        if (horizFwd.lengthSqr() < 1e-5) {
            horizFwd = new Vec3(0.0, 0.0, 1.0);
        } else {
            horizFwd = horizFwd.normalize();
        }
        Vec3 right = horizFwd.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        double side = isLeft ? -0.38 : 0.38;
        return eye.add(right.scale(side)).add(look.scale(0.42)).add(0.0, -0.26, 0.0);
    }

    public static Vec3 computeNoteFlankPos(LivingEntity entity, boolean isLeft) {
        Vec3 eye = entity.getEyePosition();
        Vec3 look = entity.getLookAngle().normalize();
        Vec3 horizFwd = new Vec3(look.x, 0.0, look.z);
        if (horizFwd.lengthSqr() < 1e-5) {
            horizFwd = new Vec3(0.0, 0.0, 1.0);
        } else {
            horizFwd = horizFwd.normalize();
        }
        Vec3 right = horizFwd.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        double side = isLeft ? -0.94 : 0.94;
        return eye.add(right.scale(side)).add(look.scale(0.68)).add(0.0, -0.30, 0.0);
    }

    private static void resetIfNeeded(ServerPlayer player, PlayerState st) {
        boolean changed = false;
        for (HandSlot slot : new HandSlot[]{st.right, st.left}) {
            if (slot.phase != MikuTwinPhase.IN_HAND) {
                slot.phase = MikuTwinPhase.IN_HAND;
                slot.phaseTicks = 0;
                slot.projectileEntityId = -1;
                slot.seq++;
                changed = true;
            }
        }
        st.queuedLeftTimer = 0;
        if (changed) {
            syncState(player, st);
        }
    }

    private static void syncState(ServerPlayer player, PlayerState st) {
        TwinStateSyncPayload payload = new TwinStateSyncPayload(
                player.getId(),
                st.right.phase,
                st.left.phase,
                st.right.seq,
                st.left.seq,
                st.weaponForm,
                st.tempoSpeed
        );
        ModNetworking.sendToPlayersTrackingEntityAndSelf(player, payload);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }
}
