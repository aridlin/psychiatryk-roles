package pl.aridlin.evidence;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.Stream.Builder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;

record CheckpointTicks(long time, List<ScheduledTick<Block>> blocks, List<ScheduledTick<Fluid>> fluids) {
   private static final int LIMIT = 4096;

   static CheckpointTicks capture(ServerLevel var0, Recording var1) {
      List var2 = chunks(var0, var1).flatMap(var0x -> blockTicks(var0x).getAll()).filter(var1x -> inside(var1, (ScheduledTick<?>)var1x)).limit(4097L).toList();
      List var3 = chunks(var0, var1).flatMap(var0x -> fluidTicks(var0x).getAll()).filter(var1x -> inside(var1, (ScheduledTick<?>)var1x)).limit(4097L).toList();
      return var2.size() + var3.size() > 4096 ? null : new CheckpointTicks(var0.getGameTime(), var2, var3);
   }

   void restore(ServerLevel var1, Recording var2) {
      chunks(var1, var2).forEach(var1x -> {
         blockTicks(var1x).removeIf(var1xx -> inside(var2, var1xx));
         fluidTicks(var1x).removeIf(var1xx -> inside(var2, var1xx));
      });
      this.blocks
         .stream()
         .sorted(Comparator.comparingLong(ScheduledTick::subTickOrder))
         .map(var2x -> this.shift(var1, var2x))
         .forEach(var1.getBlockTicks()::schedule);
      this.fluids
         .stream()
         .sorted(Comparator.comparingLong(ScheduledTick::subTickOrder))
         .map(var2x -> this.shift(var1, var2x))
         .forEach(var1.getFluidTicks()::schedule);
   }

   private <T> ScheduledTick<T> shift(ServerLevel var1, ScheduledTick<T> var2) {
      return new ScheduledTick(
         var2.type(), var2.pos(), var1.getGameTime() + Math.max(1L, var2.triggerTick() - this.time), var2.priority(), var1.nextSubTickCount()
      );
   }

   private static boolean inside(Recording var0, ScheduledTick<?> var1) {
      return var0.contains(Vec3.atCenterOf(var1.pos()));
   }

   private static Stream<LevelChunk> chunks(ServerLevel var0, Recording var1) {
      Builder var2 = Stream.builder();

      for (int var3 = SectionPos.blockToSectionCoord(var1.center.getX() - var1.radius);
         var3 <= SectionPos.blockToSectionCoord(var1.center.getX() + var1.radius);
         var3++
      ) {
         for (int var4 = SectionPos.blockToSectionCoord(var1.center.getZ() - var1.radius);
            var4 <= SectionPos.blockToSectionCoord(var1.center.getZ() + var1.radius);
            var4++
         ) {
            var2.add(var0.getChunk(var3, var4));
         }
      }

      return var2.build();
   }

   private static LevelChunkTicks<Block> blockTicks(LevelChunk var0) {
      return (LevelChunkTicks<Block>)var0.getBlockTicks();
   }

   private static LevelChunkTicks<Fluid> fluidTicks(LevelChunk var0) {
      return (LevelChunkTicks<Fluid>)var0.getFluidTicks();
   }
}
