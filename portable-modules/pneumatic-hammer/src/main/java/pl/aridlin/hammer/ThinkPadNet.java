package pl.aridlin.hammer;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

final class ThinkPadNet {
    private ThinkPadNet() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Play.TYPE, Play.CODEC, (message, context) -> {
            if (context.player() instanceof ServerPlayer player) ThinkPad.select(player, message);
        });
    }

    record Play(int laptop, int slot, String link) implements CustomPacketPayload {
        static final Type<Play> TYPE = new Type<>(HammerMod.id("thinkpad_play"));
        static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of(
            (buf, message) -> {
                buf.writeVarInt(message.laptop);
                buf.writeVarInt(message.slot);
                buf.writeUtf(message.link, 300);
            }, buf -> new Play(buf.readVarInt(), buf.readVarInt(), buf.readUtf(300)));

        @Override public Type<Play> type() { return TYPE; }
    }
}
