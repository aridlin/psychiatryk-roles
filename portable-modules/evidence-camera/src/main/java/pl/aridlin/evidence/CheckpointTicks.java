package pl.aridlin.evidence;

import java.util.List;
import java.util.Comparator;
import java.util.stream.Stream;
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

    static CheckpointTicks capture(ServerLevel level, Recording recording) {
        var blocks = chunks(level, recording).flatMap(chunk -> blockTicks(chunk).getAll())
            .filter(tick -> inside(recording, tick)).limit(LIMIT + 1).toList();
        var fluids = chunks(level, recording).flatMap(chunk -> fluidTicks(chunk).getAll())
            .filter(tick -> inside(recording, tick)).limit(LIMIT + 1).toList();
        return blocks.size() + fluids.size() > LIMIT ? null : new CheckpointTicks(level.getGameTime(), blocks, fluids);
    }

    void restore(ServerLevel level, Recording recording) {
        chunks(level, recording).forEach(chunk -> {
            blockTicks(chunk).removeIf(tick -> inside(recording, tick));
            fluidTicks(chunk).removeIf(tick -> inside(recording, tick));
        });
        blocks.stream().sorted(Comparator.comparingLong(ScheduledTick::subTickOrder))
            .map(tick -> shift(level, tick)).forEach(level.getBlockTicks()::schedule);
        fluids.stream().sorted(Comparator.comparingLong(ScheduledTick::subTickOrder))
            .map(tick -> shift(level, tick)).forEach(level.getFluidTicks()::schedule);
    }

    private <T> ScheduledTick<T> shift(ServerLevel level, ScheduledTick<T> tick) {
        return new ScheduledTick<>(tick.type(), tick.pos(), level.getGameTime() + Math.max(1, tick.triggerTick() - time),
            tick.priority(), level.nextSubTickCount());
    }

    private static boolean inside(Recording recording, ScheduledTick<?> tick) {
        return recording.contains(Vec3.atCenterOf(tick.pos()));
    }

    private static Stream<LevelChunk> chunks(ServerLevel level, Recording recording) {
        var chunks = Stream.<LevelChunk>builder();
        for (int x = SectionPos.blockToSectionCoord(recording.center.getX() - recording.radius);
             x <= SectionPos.blockToSectionCoord(recording.center.getX() + recording.radius); x++) {
            for (int z = SectionPos.blockToSectionCoord(recording.center.getZ() - recording.radius);
                 z <= SectionPos.blockToSectionCoord(recording.center.getZ() + recording.radius); z++) {
                chunks.add(level.getChunk(x, z));
            }
        }
        return chunks.build();
    }

    private static LevelChunkTicks<Block> blockTicks(LevelChunk chunk) {
        return (LevelChunkTicks<Block>)chunk.getBlockTicks();
    }

    private static LevelChunkTicks<Fluid> fluidTicks(LevelChunk chunk) {
        return (LevelChunkTicks<Fluid>)chunk.getFluidTicks();
    }
}
