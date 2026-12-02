package pl.aridlin.hammer;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

final class StickerNet {
    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Action.TYPE,Action.CODEC,(message,context)->{
            if (context.player() instanceof ServerPlayer player) StickerItems.action(player,message);
        });
        registrar.playToClient(Faces.TYPE,Faces.CODEC,(message,context)->StickerClient.faces(message));
    }

    record Action(int operation,int source,int target,int index,int face,int u,int v,int angle) implements CustomPacketPayload {
        static final Type<Action> TYPE=new Type<>(HammerMod.id("sticker_action"));
        static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC=StreamCodec.of((buf,a)->{
            buf.writeByte(a.operation).writeByte(a.source).writeByte(a.target).writeByte(a.index)
                .writeByte(a.face).writeByte(a.u).writeByte(a.v).writeShort(a.angle);
        },buf->new Action(buf.readUnsignedByte(),buf.readUnsignedByte(),buf.readUnsignedByte(),buf.readUnsignedByte(),
            buf.readUnsignedByte(),buf.readUnsignedByte(),buf.readUnsignedByte(),buf.readShort()));
        @Override public Type<Action> type() { return TYPE; }
    }

    record Faces(ResourceLocation dimension,long chunk,CompoundTag tags,boolean full) implements CustomPacketPayload {
        static final Type<Faces> TYPE=new Type<>(HammerMod.id("sticker_faces"));
        static final StreamCodec<RegistryFriendlyByteBuf,Faces> CODEC=StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,Faces::dimension,ByteBufCodecs.VAR_LONG,Faces::chunk,
            ByteBufCodecs.COMPOUND_TAG,Faces::tags,ByteBufCodecs.BOOL,Faces::full,Faces::new);
        @Override public Type<Faces> type() { return TYPE; }
    }
}
