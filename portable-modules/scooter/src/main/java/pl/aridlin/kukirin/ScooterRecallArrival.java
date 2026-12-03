package pl.aridlin.kukirin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

record ScooterRecallArrival(double x, double y, double z, int yaw) implements CustomPacketPayload {
    static final Type<ScooterRecallArrival> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath("goplanska_kukirin", "recall_arrival"));
    private static final StreamCodec<RegistryFriendlyByteBuf, ScooterRecallArrival> CODEC = StreamCodec.of(
        (buf, message) -> {
            buf.writeDouble(message.x);
            buf.writeDouble(message.y);
            buf.writeDouble(message.z);
            buf.writeVarInt(message.yaw);
        },
        buf -> new ScooterRecallArrival(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarInt()));

    ScooterRecallArrival(ScooterRecallSpot spot) {
        this(spot.position().x, spot.position().y, spot.position().z, spot.yaw());
    }

    ScooterRecallSpot spot() {
        return new ScooterRecallSpot(new Vec3(x, y, z), yaw);
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC, (message, context) ->
            context.enqueueWork(() -> ScooterRecallKey.arrived(message.spot())));
    }

    @Override public Type<ScooterRecallArrival> type() {
        return TYPE;
    }
}
