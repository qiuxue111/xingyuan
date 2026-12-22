package com.arisgear.compat;

import com.arisgear.ArisGearMod;
import com.arisgear.flight.ArisFlightController;
import com.arisgear.item.ArisRailgunItem;
import com.arisgear.item.ArisSupernovaRailgunItem;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative Chibi Armed Aris (`aris_chibi`) YSM morph controller.
 *
 * Behavior when YSM (`yes_steve_model`) is loaded:
 * - Equipping the full 4-piece Aris Armed Gear set automatically morphs the player into Chibi Armed Aris (`aris_chibi`),
 *   remembering their exact previous YSM model, texture, and hidden/visible state across logout, restart, and death.
 * - Breaking the full set automatically restores the player's previous YSM model cleanly.
 * - Pressing `[H]` (or `/arisgear morph [on|off]`) toggles morph at any time while wearing any Aris Gear piece or holding
 *   the Sword of Light Railgun, and lets players stay in their own model while keeping full 4-piece flight.
 * - Respects manual model changes made inside YSM's `Alt+Y` GUI (never fights the player or snaps them back).
 * - Handles YSM's asynchronous startup model loading with automatic retry and one-shot reload fallback.
 * - Completely inert with zero overhead when YSM is not installed.
 */
public final class ArisYsmMorphController {
    private static final String NBT_KEY = "aris_gear_ysm_morph";
    private static final String TAG_MORPHED = "morphed";
    private static final String TAG_AUTO_SUPPRESSED = "auto_suppressed";
    private static final String TAG_MANUAL_HOLD = "manual_hold";
    private static final String TAG_HAS_SNAPSHOT = "has_snapshot";
    private static final String TAG_PREV_MODEL = "prev_model";
    private static final String TAG_PREV_TEXTURE = "prev_texture";
    private static final String TAG_PREV_DISABLED = "prev_disabled";
    private static final String TAG_TEMP_VANILLA_SUPERNOVA = "temp_vanilla_supernova";

    private static final int RETRY_INTERVAL_TICKS = 20;
    private static final int RELOAD_TRIGGER_RETRY = 3;
    private static final int MAX_RETRIES = 12;
    private static final int MANUAL_OVERRIDE_CHECK_INTERVAL = 20;

    private static final DustParticleOptions CYAN_DUST = new DustParticleOptions(new Vector3f(0.22F, 0.88F, 1.00F), 1.10F);
    private static final DustParticleOptions WHITE_DUST = new DustParticleOptions(new Vector3f(0.95F, 0.99F, 1.00F), 0.90F);

    private static final class MorphState {
        boolean morphed = false;
        boolean autoSuppressed = false;
        boolean manualHold = false;

        boolean hasSnapshot = false;
        String prevModel = "default";
        String prevTexture = "-";
        boolean prevDisabled = false;
        boolean tempVanillaForSupernova = false;

        // Runtime-only async retry & grace timers
        boolean pendingApply = false;
        boolean triggeredAutoReload = false;
        int retryCooldown = 0;
        int retryCount = 0;
        int applyGraceTicks = 0;
        int verifyTickCounter = 0;
        boolean silentNextApply = false;
    }

    private static final Map<UUID, MorphState> STATES = new ConcurrentHashMap<>();

    private ArisYsmMorphController() {
    }

    public static boolean isMorphed(Player player) {
        if (player == null || !ArisYsmBridge.isYsmLoaded()) {
            return false;
        }
        MorphState st = STATES.get(player.getUUID());
        return st != null && st.morphed;
    }

    private static boolean isHoldingRailgun(Player player) {
        return player.getMainHandItem().getItem() instanceof ArisRailgunItem
                || player.getOffhandItem().getItem() instanceof ArisRailgunItem;
    }

    private static boolean isHoldingSupernova(Player player) {
        return player.getMainHandItem().getItem() instanceof ArisSupernovaRailgunItem
                || player.getOffhandItem().getItem() instanceof ArisSupernovaRailgunItem;
    }

    private static boolean hasAnyArisEquipment(Player player) {
        return ArisFlightController.hasAnyArmor(player) || isHoldingRailgun(player);
    }

    private static MorphState stateOf(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> loadFromPersistentData(player));
    }

    private static MorphState loadFromPersistentData(ServerPlayer player) {
        MorphState st = new MorphState();
        CompoundTag persistent = player.getPersistentData();
        if (persistent.contains(NBT_KEY, CompoundTag.TAG_COMPOUND)) {
            CompoundTag tag = persistent.getCompound(NBT_KEY);
            st.morphed = tag.getBoolean(TAG_MORPHED);
            st.autoSuppressed = tag.getBoolean(TAG_AUTO_SUPPRESSED);
            st.manualHold = tag.getBoolean(TAG_MANUAL_HOLD);
            st.hasSnapshot = tag.getBoolean(TAG_HAS_SNAPSHOT);
            st.prevModel = tag.getString(TAG_PREV_MODEL);
            st.prevTexture = tag.getString(TAG_PREV_TEXTURE);
            st.prevDisabled = tag.getBoolean(TAG_PREV_DISABLED);
            st.tempVanillaForSupernova = tag.getBoolean(TAG_TEMP_VANILLA_SUPERNOVA);
            if (st.prevModel.isBlank()) {
                st.prevModel = "default";
            }
        }
        return st;
    }

    private static void saveToPersistentData(ServerPlayer player, MorphState st) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG_MORPHED, st.morphed);
        tag.putBoolean(TAG_AUTO_SUPPRESSED, st.autoSuppressed);
        tag.putBoolean(TAG_MANUAL_HOLD, st.manualHold);
        tag.putBoolean(TAG_HAS_SNAPSHOT, st.hasSnapshot);
        tag.putString(TAG_PREV_MODEL, st.prevModel != null ? st.prevModel : "default");
        tag.putString(TAG_PREV_TEXTURE, st.prevTexture != null ? st.prevTexture : "-");
        tag.putBoolean(TAG_PREV_DISABLED, st.prevDisabled);
        tag.putBoolean(TAG_TEMP_VANILLA_SUPERNOVA, st.tempVanillaForSupernova);
        player.getPersistentData().put(NBT_KEY, tag);
    }

    /**
     * Extract bundled `aris_chibi` pack at HIGHEST priority right before YSM's own ServerAboutToStartEvent scan!
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        if (ArisYsmBridge.isYsmLoaded()) {
            ArisYsmBridge.ensureBundledModelInstalled(false);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer oldP && event.getEntity() instanceof ServerPlayer newP) {
            CompoundTag oldPersistent = oldP.getPersistentData();
            if (oldPersistent.contains(NBT_KEY, CompoundTag.TAG_COMPOUND)) {
                newP.getPersistentData().put(NBT_KEY, oldPersistent.getCompound(NBT_KEY).copy());
            }
            STATES.remove(newP.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ArisYsmBridge.isYsmLoaded()) {
            return;
        }
        MorphState st = loadFromPersistentData(player);
        st.applyGraceTicks = 40; // Allow YSM async login sync to settle before checking manual overrides
        STATES.put(player.getUUID(), st);

        // If player logged in while already morphed and still meets equipment requirement, keep morphed silently
        boolean fullSet = ArisFlightController.hasFullSet(player);
        boolean hasAny = hasAnyArisEquipment(player);
        if (!fullSet && !hasAny && st.morphed) {
            unmorphPlayer(player, st, true);
        } else if (fullSet && !st.autoSuppressed && !st.morphed) {
            st.silentNextApply = true;
            beginMorphAttempt(player, st);
        }
        // If player logged back in no longer holding Sword of Light after temporary Vanilla override, restore YSM Steve/Alex cleanly!
        if (st.tempVanillaForSupernova && !isHoldingSupernova(player)) {
            restoreYsmAfterSupernova(player, st);
        }
        ArisFlightController.forceSync(player);
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MorphState st = STATES.remove(player.getUUID());
            if (st != null) {
                saveToPersistentData(player, st);
            }
        }
    }

    public static void toggleMorph(ServerPlayer player) {
        if (!ArisYsmBridge.isYsmLoaded()) {
            player.displayClientMessage(Component.translatable("message.aris_gear.ysm_not_loaded"), true);
            return;
        }
        MorphState st = stateOf(player);
        boolean active = st.morphed || st.pendingApply;
        setMorph(player, !active);
    }

    public static void setMorph(ServerPlayer player, boolean enable) {
        if (!ArisYsmBridge.isYsmLoaded()) {
            player.displayClientMessage(Component.translatable("message.aris_gear.ysm_not_loaded"), true);
            return;
        }
        MorphState st = stateOf(player);
        boolean fullSet = ArisFlightController.hasFullSet(player);
        boolean hasAny = hasAnyArisEquipment(player);

        if (enable) {
            if (!hasAny) {
                player.displayClientMessage(Component.translatable("message.aris_gear.morph_need_gear"), true);
                return;
            }
            st.autoSuppressed = false;
            st.manualHold = !fullSet;
            st.silentNextApply = false;
            if (!st.morphed) {
                beginMorphAttempt(player, st);
            } else {
                // Re-assert in case model wasn't visible
                if (!ArisYsmBridge.isPlayerShowingArisChibi(player)) {
                    ArisYsmBridge.applyArisChibiModel(player);
                }
                player.displayClientMessage(Component.translatable("message.aris_gear.ysm_morph_on"), true);
            }
        } else {
            st.autoSuppressed = fullSet;
            st.manualHold = false;
            st.pendingApply = false;
            st.retryCount = 0;
            st.retryCooldown = 0;
            if (st.morphed) {
                unmorphPlayer(player, st, false);
            } else {
                saveToPersistentData(player, st);
                player.displayClientMessage(Component.translatable("message.aris_gear.ysm_morph_off"), true);
            }
        }
        ArisFlightController.forceSync(player);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player) || !ArisYsmBridge.isYsmLoaded()) {
            return;
        }
        if (player.isSpectator()) {
            return;
        }

        MorphState st = stateOf(player);
        boolean fullSet = ArisFlightController.hasFullSet(player);
        boolean hasAny = hasAnyArisEquipment(player);

        if (!fullSet && st.autoSuppressed) {
            st.autoSuppressed = false;
            saveToPersistentData(player, st);
        }
        if (!hasAny && st.manualHold) {
            st.manualHold = false;
            saveToPersistentData(player, st);
        }

        boolean shouldMorph = fullSet ? !st.autoSuppressed : st.manualHold;

        if (shouldMorph) {
            if (!st.morphed && !st.pendingApply) {
                st.silentNextApply = false;
                beginMorphAttempt(player, st);
            } else if (st.pendingApply) {
                tickPendingApply(player, st);
            } else {
                // Already morphed: periodically check if player manually switched to another model in YSM Alt+Y GUI
                if (st.applyGraceTicks > 0) {
                    st.applyGraceTicks--;
                } else if (++st.verifyTickCounter >= MANUAL_OVERRIDE_CHECK_INTERVAL) {
                    st.verifyTickCounter = 0;
                    Optional<ArisYsmBridge.YsmModelSnapshot> live = ArisYsmBridge.readPlayerYsmModel(player);
                    if (live.isPresent() && !live.get().isArisChibi()) {
                        // Player manually chose a different model in YSM UI — yield politely without fighting them!
                        st.morphed = false;
                        st.hasSnapshot = false;
                        if (fullSet) {
                            st.autoSuppressed = true;
                        }
                        st.manualHold = false;
                        saveToPersistentData(player, st);
                        ArisFlightController.forceSync(player);
                    }
                }
            }
        } else {
            if (st.pendingApply) {
                st.pendingApply = false;
                st.retryCount = 0;
                st.retryCooldown = 0;
            }
            if (st.morphed) {
                unmorphPlayer(player, st, false);
            }
        }

        // Auto-yield YSM Steve/Alex skin -> Vanilla Steve/Alex while holding Sword of Light: Supernova so
        // players get the full Vanilla two-handed shoulder-cradle arm animation (does NOT touch anime YSM models!).
        tickSupernovaVanillaSteveOverride(player, st);
    }

    private static void tickSupernovaVanillaSteveOverride(ServerPlayer player, MorphState st) {
        boolean holdingSupernova = isHoldingSupernova(player);
        // Never interfere when morphed into `aris_chibi` (which has its own native two-handed YSM arm animation!)
        if (st.morphed || st.pendingApply) {
            if (st.tempVanillaForSupernova) {
                st.tempVanillaForSupernova = false;
                saveToPersistentData(player, st);
            }
            return;
        }
        if (holdingSupernova) {
            if (!st.tempVanillaForSupernova) {
                Optional<ArisYsmBridge.YsmModelSnapshot> live = ArisYsmBridge.readPlayerYsmModel(player);
                if (live.isPresent() && !live.get().disabled() && live.get().isYsmSteveOrAlex()) {
                    ArisYsmBridge.setYsmDisabled(player, true);
                    st.tempVanillaForSupernova = true;
                    saveToPersistentData(player, st);
                }
            }
        } else if (st.tempVanillaForSupernova) {
            restoreYsmAfterSupernova(player, st);
        }
    }

    private static void restoreYsmAfterSupernova(ServerPlayer player, MorphState st) {
        Optional<ArisYsmBridge.YsmModelSnapshot> live = ArisYsmBridge.readPlayerYsmModel(player);
        // Only re-enable YSM if player is still on Steve/Alex (respect manual switches to other models!)
        if (live.isPresent() && live.get().disabled() && live.get().isYsmSteveOrAlex()) {
            ArisYsmBridge.setYsmDisabled(player, false);
        }
        st.tempVanillaForSupernova = false;
        saveToPersistentData(player, st);
    }

    private static void beginMorphAttempt(ServerPlayer player, MorphState st) {
        capturePreviousModelSnapshotIfNeeded(player, st);
        if (ArisYsmBridge.applyArisChibiModel(player)) {
            onMorphSucceeded(player, st);
            return;
        }

        // YSM may still be asynchronously loading models right after world start -> schedule bounded retry
        st.pendingApply = true;
        st.retryCount = 1;
        st.retryCooldown = RETRY_INTERVAL_TICKS;
        st.triggeredAutoReload = false;
        saveToPersistentData(player, st);
    }

    private static void tickPendingApply(ServerPlayer player, MorphState st) {
        if (--st.retryCooldown > 0) {
            return;
        }
        if (ArisYsmBridge.applyArisChibiModel(player)) {
            onMorphSucceeded(player, st);
            return;
        }

        st.retryCount++;
        if (st.retryCount == RELOAD_TRIGGER_RETRY && !st.triggeredAutoReload && player.getServer() != null) {
            st.triggeredAutoReload = true;
            ArisGearMod.LOGGER.info("[ArisGear YSM] Model '{}' not yet loaded in YSM; re-checking pack and triggering silent /ysm model reload.",
                    ArisYsmBridge.ARIS_MODEL_ID);
            ArisYsmBridge.triggerYsmReload(player.getServer(), false);
        }

        if (st.retryCount >= MAX_RETRIES) {
            st.pendingApply = false;
            st.retryCount = 0;
            st.manualHold = false;
            if (ArisFlightController.hasFullSet(player)) {
                st.autoSuppressed = true;
            }
            saveToPersistentData(player, st);
            player.displayClientMessage(Component.translatable("message.aris_gear.ysm_morph_pending_reload"), false);
            ArisFlightController.forceSync(player);
        } else {
            st.retryCooldown = RETRY_INTERVAL_TICKS;
        }
    }

    private static void onMorphSucceeded(ServerPlayer player, MorphState st) {
        st.morphed = true;
        st.pendingApply = false;
        st.retryCount = 0;
        st.retryCooldown = 0;
        st.applyGraceTicks = 30;
        st.verifyTickCounter = 0;
        boolean silent = st.silentNextApply;
        st.silentNextApply = false;
        saveToPersistentData(player, st);

        if (!silent) {
            spawnMorphVfx(player, true);
            player.displayClientMessage(Component.translatable("message.aris_gear.ysm_morph_on"), true);
        }
        ArisFlightController.forceSync(player);
    }

    private static void unmorphPlayer(ServerPlayer player, MorphState st, boolean silent) {
        Optional<ArisYsmBridge.YsmModelSnapshot> live = ArisYsmBridge.readPlayerYsmModel(player);
        // Only overwrite the player's model if they are still on `aris_chibi`
        if (live.isEmpty() || live.get().isArisChibi()) {
            ArisYsmBridge.restorePlayerModel(player, st.prevModel, st.prevTexture, st.prevDisabled);
        }

        st.morphed = false;
        st.pendingApply = false;
        st.retryCount = 0;
        st.retryCooldown = 0;
        st.hasSnapshot = false;
        saveToPersistentData(player, st);

        if (!silent) {
            spawnMorphVfx(player, false);
            player.displayClientMessage(Component.translatable("message.aris_gear.ysm_morph_off"), true);
        }
        ArisFlightController.forceSync(player);
    }

    private static void capturePreviousModelSnapshotIfNeeded(ServerPlayer player, MorphState st) {
        if (st.hasSnapshot) {
            return;
        }
        Optional<ArisYsmBridge.YsmModelSnapshot> live = ArisYsmBridge.readPlayerYsmModel(player);
        if (live.isPresent() && !live.get().isArisChibi()) {
            ArisYsmBridge.YsmModelSnapshot snap = live.get();
            st.prevModel = (snap.modelId() == null || snap.modelId().isBlank()) ? "default" : snap.modelId();
            st.prevTexture = (snap.textureId() == null || snap.textureId().isBlank()) ? "-" : snap.textureId();
            // If YSM was only temporarily disabled for Sword of Light Vanilla hands, remember the real enabled state!
            st.prevDisabled = snap.disabled() && !st.tempVanillaForSupernova;
            st.hasSnapshot = true;
        } else if (live.isEmpty()) {
            st.prevModel = "default";
            st.prevTexture = "-";
            st.prevDisabled = false;
            st.hasSnapshot = true;
        }
    }

    private static void spawnMorphVfx(ServerPlayer player, boolean morphIn) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        double cx = player.getX();
        double cy = player.getY() + 0.9;
        double cz = player.getZ();

        int rings = morphIn ? 24 : 14;
        double radius = morphIn ? 0.85 : 0.65;
        for (int i = 0; i < rings; i++) {
            double angle = (Math.PI * 2.0 * i) / rings;
            double ox = Math.cos(angle) * radius;
            double oz = Math.sin(angle) * radius;
            double oy = (i % 3 - 1) * 0.35;
            level.sendParticles(CYAN_DUST, cx + ox, cy + oy, cz + oz, 1, 0.04, 0.08, 0.04, 0.01);
            if ((i & 1) == 0) {
                level.sendParticles(WHITE_DUST, cx + ox * 0.65, cy + oy + 0.15, cz + oz * 0.65, 1, 0.03, 0.06, 0.03, 0.01);
            }
        }
        level.sendParticles(ParticleTypes.END_ROD, cx, cy + 0.25, cz, morphIn ? 18 : 8, 0.35, 0.65, 0.35, 0.06);
        if (morphIn) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, cx, cy + 0.45, cz, 14, 0.42, 0.55, 0.42, 0.10);
            level.playSound(null, cx, cy, cz, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.58F, 1.55F);
            level.playSound(null, cx, cy, cz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.72F, 1.45F);
        } else {
            level.playSound(null, cx, cy, cz, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.48F, 1.35F);
        }
    }
}
