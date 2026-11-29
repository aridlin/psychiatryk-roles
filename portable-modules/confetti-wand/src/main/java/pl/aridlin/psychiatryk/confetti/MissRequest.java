package pl.aridlin.psychiatryk.confetti;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
public record MissRequest() implements CustomPacketPayload {
    public static final MissRequest INSTANCE = new MissRequest();
    public static final Type<MissRequest> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ConfettiWandMod.ID,"miss"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MissRequest> CODEC = StreamCodec.unit(INSTANCE);
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
