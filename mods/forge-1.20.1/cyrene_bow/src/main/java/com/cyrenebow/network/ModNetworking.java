package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 1.20.1 SimpleChannel networking (replaces the NeoForge 1.21.1 CustomPacketPayload registration).
 * C2S: CastDomain / AimSync / TriggerStream / UltPrime.
 * S2C: RecollectionSync (HUD state).
 */
public final class ModNetworking {
    public static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CyreneBowMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static boolean registered;

    private ModNetworking() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        int id = 0;
        CHANNEL.registerMessage(id++, CastDomainPayload.class,
                CastDomainPayload::encode, CastDomainPayload::decode, CastDomainPayload::handle);
        CHANNEL.registerMessage(id++, CyreneAimSyncPayload.class,
                CyreneAimSyncPayload::encode, CyreneAimSyncPayload::decode, CyreneAimSyncPayload::handle);
        CHANNEL.registerMessage(id++, TriggerStreamPayload.class,
                TriggerStreamPayload::encode, TriggerStreamPayload::decode, TriggerStreamPayload::handle);
        CHANNEL.registerMessage(id++, CyreneUltPrimePayload.class,
                CyreneUltPrimePayload::encode, CyreneUltPrimePayload::decode, CyreneUltPrimePayload::handle);
        CHANNEL.registerMessage(id++, RecollectionSyncPayload.class,
                RecollectionSyncPayload::encode, RecollectionSyncPayload::decode, RecollectionSyncPayload::handle);
    }

    /** Client -> server (only call from the client side). */
    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    /** Server -> a single player. */
    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}
