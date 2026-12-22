package com.modaoqianren.network;

import com.modaoqianren.ModaoQianrenMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 1.20.1 SimpleChannel networking (replaces NeoForge 1.21.1 CustomPacketPayload/StreamCodec registration).
 * Channel: {@code modao_qianren:main}, protocol version "1".
 */
public final class ModNetworking {
    public static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ModaoQianrenMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static boolean registered;

    private ModNetworking() {
    }

    /** Called from the mod constructor (common setup) before any packet can be sent. */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        int id = 0;
        CHANNEL.registerMessage(id++, LeftClickPrimePayload.class,
                LeftClickPrimePayload::encode, LeftClickPrimePayload::decode, LeftClickPrimePayload::handle);
        CHANNEL.registerMessage(id++, Stage2BurstPayload.class,
                Stage2BurstPayload::encode, Stage2BurstPayload::decode, Stage2BurstPayload::handle);
        CHANNEL.registerMessage(id++, BladeStateSyncPayload.class,
                BladeStateSyncPayload::encode, BladeStateSyncPayload::decode, BladeStateSyncPayload::handle);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToTrackingEntityAndSelf(Entity entity, Object message) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), message);
    }
}
