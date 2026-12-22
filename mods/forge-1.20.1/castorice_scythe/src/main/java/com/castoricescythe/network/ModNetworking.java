package com.castoricescythe.network;

import com.castoricescythe.CastoriceScytheMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 1.20.1 SimpleChannel networking.
 * Replaces the NeoForge 1.21.1 CustomPacketPayload / RegisterPayloadHandlersEvent system.
 */
public final class ModNetworking {
    public static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CastoriceScytheMod.MOD_ID, "main"),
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
        CHANNEL.registerMessage(id++, CastoriceLockOnPayload.class, CastoriceLockOnPayload::encode, CastoriceLockOnPayload::decode, CastoriceLockOnPayload::handle);
        CHANNEL.registerMessage(id++, ButterflyStepPayload.class, ButterflyStepPayload::encode, ButterflyStepPayload::decode, ButterflyStepPayload::handle);
        CHANNEL.registerMessage(id++, ScytheSwingPayload.class, ScytheSwingPayload::encode, ScytheSwingPayload::decode, ScytheSwingPayload::handle);
        CHANNEL.registerMessage(id++, CastoriceUltPrimePayload.class, CastoriceUltPrimePayload::encode, CastoriceUltPrimePayload::decode, CastoriceUltPrimePayload::handle);
        CHANNEL.registerMessage(id++, NewbudSyncPayload.class, NewbudSyncPayload::encode, NewbudSyncPayload::decode, NewbudSyncPayload::handle);
    }

    /** C2S send helper. */
    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    /** S2C send helper (must only be called on the logical server with a ServerPlayer). */
    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}
