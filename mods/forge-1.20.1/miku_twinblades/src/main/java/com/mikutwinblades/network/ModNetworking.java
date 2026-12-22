package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 1.20.1 SimpleChannel networking (replaces the NeoForge 1.21.1 CustomPacketPayload registration).
 * All 12 packets keep their original field order and wire format.
 * C2S: sendToServer(...); S2C: sendToPlayer(...) / sendToPlayersTrackingEntityAndSelf(...).
 */
public final class ModNetworking {
    public static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MikuTwinBladesMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static boolean registered;

    private ModNetworking() {
    }

    /** Called from the mod constructor (common setup) - no longer driven by a NeoForge payload registrar event. */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        int id = 0;
        // ---- Client -> Server ----
        CHANNEL.registerMessage(id++, ThrowInputPayload.class, ThrowInputPayload::encode, ThrowInputPayload::decode, ThrowInputPayload::handle);
        CHANNEL.registerMessage(id++, MeleeSlashPayload.class, MeleeSlashPayload::encode, MeleeSlashPayload::decode, MeleeSlashPayload::handle);
        CHANNEL.registerMessage(id++, ReleaseWaveBeamPayload.class, ReleaseWaveBeamPayload::encode, ReleaseWaveBeamPayload::decode, ReleaseWaveBeamPayload::handle);
        CHANNEL.registerMessage(id++, CastSoundDomainPayload.class, CastSoundDomainPayload::encode, CastSoundDomainPayload::decode, CastSoundDomainPayload::handle);
        CHANNEL.registerMessage(id++, SyncSoundDomainPayload.class, SyncSoundDomainPayload::encode, SyncSoundDomainPayload::decode, SyncSoundDomainPayload::handle);
        CHANNEL.registerMessage(id++, LyricStrikePayload.class, LyricStrikePayload::encode, LyricStrikePayload::decode, LyricStrikePayload::handle);
        CHANNEL.registerMessage(id++, MusicTempoSyncPayload.class, MusicTempoSyncPayload::encode, MusicTempoSyncPayload::decode, MusicTempoSyncPayload::handle);
        CHANNEL.registerMessage(id++, ToggleWeaponFormPayload.class, ToggleWeaponFormPayload::encode, ToggleWeaponFormPayload::decode, ToggleWeaponFormPayload::handle);
        // ---- Server -> Client ----
        CHANNEL.registerMessage(id++, TwinStateSyncPayload.class, TwinStateSyncPayload::encode, TwinStateSyncPayload::decode, TwinStateSyncPayload::handle);
        CHANNEL.registerMessage(id++, SoundDomainCuePayload.class, SoundDomainCuePayload::encode, SoundDomainCuePayload::decode, SoundDomainCuePayload::handle);
        CHANNEL.registerMessage(id++, DomainNoteSpawnPayload.class, DomainNoteSpawnPayload::encode, DomainNoteSpawnPayload::decode, DomainNoteSpawnPayload::handle);
        CHANNEL.registerMessage(id++, SyncAccessoryVisualPayload.class, SyncAccessoryVisualPayload::encode, SyncAccessoryVisualPayload::decode, SyncAccessoryVisualPayload::handle);
    }

    /** Replacement for NeoForge PacketDistributor.sendToServer. */
    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    /** Replacement for NeoForge PacketDistributor.sendToPlayer. */
    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    /** Replacement for NeoForge PacketDistributor.sendToPlayersTrackingEntityAndSelf. */
    public static void sendToPlayersTrackingEntityAndSelf(Entity entity, Object message) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), message);
    }

    /** Replacement for NeoForge PacketDistributor.sendToAllPlayers. */
    public static void sendToAllPlayers(Object message) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), message);
    }
}
