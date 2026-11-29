package pl.aridlin.hammer;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class HammerNet {
    static final int SWING = 0, MOB = 1, GROUND = 2, GLASS = 3, MISS = 4, READY = 5;

    record Attack() implements CustomPacketPayload {
        static final Type<Attack> TYPE = new Type<>(HammerMod.id("attack"));
        static final StreamCodec<RegistryFriendlyByteBuf, Attack> CODEC = StreamCodec.unit(new Attack());
        @Override public Type<Attack> type() { return TYPE; }
    }

    record Action(UUID player, int kind, double x, double y, double z, int entity) implements CustomPacketPayload {
        static final Type<Action> TYPE = new Type<>(HammerMod.id("action"));
        static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Action::player, ByteBufCodecs.VAR_INT, Action::kind,
            ByteBufCodecs.DOUBLE, Action::x, ByteBufCodecs.DOUBLE, Action::y,
            ByteBufCodecs.DOUBLE, Action::z, ByteBufCodecs.VAR_INT, Action::entity, Action::new);
        @Override public Type<Action> type() { return TYPE; }
        Vec3 point() { return new Vec3(x, y, z); }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Attack.TYPE, Attack.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) HammerCombat.attack(player);
        });
        registrar.playToClient(Action.TYPE, Action.CODEC, (payload, context) -> HammerClient.receive(payload));
    }

    static void around(ServerPlayer player, int kind, Vec3 point, int entity) {
        PacketDistributor.sendToPlayersNear(player.serverLevel(), null, point.x, point.y, point.z, 48,
            new Action(player.getUUID(), kind, point.x, point.y, point.z, entity));
    }
}
