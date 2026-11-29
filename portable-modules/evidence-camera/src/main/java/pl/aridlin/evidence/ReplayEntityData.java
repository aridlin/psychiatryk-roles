package pl.aridlin.evidence;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import pl.aridlin.evidence.mixin.SyncedValues;

final class ReplayEntityData {
    private static final int MAX_BYTES = 12_288;

    static byte[] save(Entity actor) {
        var raw = Unpooled.buffer(128);
        try {
            var buf = new RegistryFriendlyByteBuf(raw, actor.registryAccess());
            for (var entry : ((SyncedValues)(Object)actor.getEntityData()).evidence$getItems()) {
                if (entry != null) entry.value().write(buf);
                if (buf.writerIndex() >= MAX_BYTES) return new byte[0];
            }
            buf.writeByte(255);
            byte[] result = new byte[buf.readableBytes()];
            buf.readBytes(result);
            return result;
        } catch (RuntimeException unavailable) {
            return new byte[0];
        } finally {
            raw.release();
        }
    }

    static List<SynchedEntityData.DataValue<?>> decode(Entity actor, byte[] data) {
        if (data.length == 0 || data.length > MAX_BYTES) return List.of();
        var raw = Unpooled.wrappedBuffer(data);
        try {
            var buf = new RegistryFriendlyByteBuf(raw, actor.registryAccess());
            var result = new ArrayList<SynchedEntityData.DataValue<?>>();
            var slots = ((SyncedValues)(Object)actor.getEntityData()).evidence$getItems();
            while (buf.isReadable()) {
                int id = buf.readUnsignedByte();
                if (id == 255) return result;
                var value = SynchedEntityData.DataValue.read(buf, id);
                if (id >= slots.length || slots[id] == null || slots[id].value().serializer() != value.serializer()) return List.of();
                result.add(value);
            }
            return List.of();
        } catch (RuntimeException incompatibleData) {
            return List.of();
        } finally {
            raw.release();
        }
    }
}
