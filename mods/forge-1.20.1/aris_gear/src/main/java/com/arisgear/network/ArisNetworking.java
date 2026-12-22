package com.arisgear.network;

import com.arisgear.ArisGearMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 1.20.1 SimpleChannel networking.
 *
 * NeoForge 1.21.1 used CustomPacketPayload + StreamCodec + RegisterPayloadHandlersEvent; Forge 1.20.1
 * uses the classic SimpleChannel with FriendlyByteBuf encode/decode and NetworkEvent.Context handlers.
 * The wire contents are identical to the original payloads (only the transport wrapper changed).
 */
public final class ArisNetworking {
    public static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArisGearMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static boolean registered;

    private ArisNetworking() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        int id = 0;
        // S2C (server -> client)
        CHANNEL.registerMessage(id++, ArisStateSyncPayload.class,
                ArisStateSyncPayload::encode, ArisStateSyncPayload::decode, ArisStateSyncPayload::handle);
        CHANNEL.registerMessage(id++, ArisSupernovaSyncPayload.class,
                ArisSupernovaSyncPayload::encode, ArisSupernovaSyncPayload::decode, ArisSupernovaSyncPayload::handle);
        CHANNEL.registerMessage(id++, ArisUltimateTrailPayload.class,
                ArisUltimateTrailPayload::encode, ArisUltimateTrailPayload::decode, ArisUltimateTrailPayload::handle);
        // C2S (client -> server)
        CHANNEL.registerMessage(id++, ArisToggleModePayload.class,
                ArisToggleModePayload::encode, ArisToggleModePayload::decode, ArisToggleModePayload::handle);
        CHANNEL.registerMessage(id++, ArisSupernovaActionPayload.class,
                ArisSupernovaActionPayload::encode, ArisSupernovaActionPayload::decode, ArisSupernovaActionPayload::handle);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendToPlayersTrackingEntityAndSelf(ServerPlayer player, Object message) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), message);
        }
    }
}
