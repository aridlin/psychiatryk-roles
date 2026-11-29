package pl.aridlin.psychiatryk.confetti;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

public record WandEffect(UUID target, int stage, String name, Vec3 origin) implements CustomPacketPayload {
    public WandEffect(UUID target, int stage, String name) {
        this(target, stage, name, Vec3.ZERO);
    }
    public WandEffect {
        java.util.Objects.requireNonNull(target);
        java.util.Objects.requireNonNull(name);
        if (name.length() > 64) name = name.substring(0, 64);
    }
    public static final Type<WandEffect> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ConfettiWandMod.ID, "effect"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WandEffect> CODEC = new StreamCodec<>() {
        public WandEffect decode(RegistryFriendlyByteBuf b) { UUID target = b.readUUID();
            int stage = b.readVarInt();
            String name = b.readUtf(64);
            return new WandEffect(target, stage, name, stage == 2 ? new Vec3(b.readDouble(), b.readDouble(), b.readDouble()) : Vec3.ZERO); }
        public void encode(RegistryFriendlyByteBuf b, WandEffect v) { b.writeUUID(v.target); b.writeVarInt(v.stage); b.writeUtf(v.name, 64);
            if (v.stage == 2) {
                b.writeDouble(v.origin.x);
                b.writeDouble(v.origin.y);
                b.writeDouble(v.origin.z);
            }
        }
    };
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
