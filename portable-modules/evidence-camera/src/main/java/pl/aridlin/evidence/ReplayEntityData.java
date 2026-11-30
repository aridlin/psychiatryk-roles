package pl.aridlin.evidence;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData.DataItem;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.entity.Entity;
import pl.aridlin.evidence.mixin.SyncedValues;

final class ReplayEntityData {
   private static final int MAX_BYTES = 12288;

   static byte[] save(Entity var0) {
      ByteBuf var1 = Unpooled.buffer(128);

      try {
         RegistryFriendlyByteBuf var2 = new RegistryFriendlyByteBuf(var1, var0.registryAccess());

         for (DataItem var6 : ((SyncedValues)var0.getEntityData()).evidence$getItems()) {
            if (var6 != null) {
               var6.value().write(var2);
            }

            if (var2.writerIndex() >= 12288) {
               return new byte[0];
            }
         }

         var2.writeByte(255);
         byte[] var14 = new byte[var2.readableBytes()];
         var2.readBytes(var14);
         return var14;
      } catch (RuntimeException var11) {
         return new byte[0];
      } finally {
         var1.release();
      }
   }

   static List<DataValue<?>> decode(Entity var0, byte[] var1) {
      if (var1.length != 0 && var1.length <= 12288) {
         ByteBuf var2 = Unpooled.wrappedBuffer(var1);

         try {
            RegistryFriendlyByteBuf var3 = new RegistryFriendlyByteBuf(var2, var0.registryAccess());
            ArrayList var14 = new ArrayList();
            DataItem[] var5 = ((SyncedValues)var0.getEntityData()).evidence$getItems();

            while (var3.isReadable()) {
               short var6 = var3.readUnsignedByte();
               if (var6 == 255) {
                  return var14;
               }

               DataValue var7 = DataValue.read(var3, var6);
               if (var6 >= var5.length || var5[var6] == null || var5[var6].value().serializer() != var7.serializer()) {
                  return List.of();
               }

               var14.add(var7);
            }

            return List.of();
         } catch (RuntimeException var12) {
            return List.of();
         } finally {
            var2.release();
         }
      } else {
         return List.of();
      }
   }
}
