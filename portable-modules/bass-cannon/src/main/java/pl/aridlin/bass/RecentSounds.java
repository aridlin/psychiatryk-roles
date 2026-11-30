package pl.aridlin.bass;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

final class RecentSounds {
    private static final int LIFETIME = 70;
    private static final int LIMIT = 192;
    private static final Map<ServerLevel, ArrayDeque<Heard>> SOUNDS = new WeakHashMap<>();

    record Heard(ResourceLocation sound, Vec3 point, long tick, float pitch) {}

    static void position(PlayLevelSoundEvent.AtPosition event) {
        remember(event, event.getPosition());
    }

    static void entity(PlayLevelSoundEvent.AtEntity event) {
        remember(event, event.getEntity().position());
    }

    private static void remember(PlayLevelSoundEvent event, Vec3 position) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSound() == null
            || event.getNewVolume() <= 0 || event.getSource() == SoundSource.MUSIC
            || event.getSource() == SoundSource.RECORDS || event.getSource() == SoundSource.VOICE) return;
        ResourceLocation id = event.getSound().value().getLocation();
        if (id.getNamespace().equals(BassMod.ID)) return;

        var sounds = SOUNDS.computeIfAbsent(level, ignored -> new ArrayDeque<>());
        long now = level.getGameTime();
        trim(sounds, now);
        if (sounds.size() >= LIMIT) sounds.removeFirst();
        sounds.addLast(new Heard(id, position, now, event.getNewPitch()));
    }

    private static void trim(ArrayDeque<Heard> sounds, long now) {
        while (!sounds.isEmpty() && now - sounds.getFirst().tick() > LIFETIME) sounds.removeFirst();
    }

    static Heard select(ServerPlayer player) {
        var sounds = SOUNDS.get(player.serverLevel());
        if (sounds == null) return null;
        long now = player.serverLevel().getGameTime();
        trim(sounds, now);
        Vec3 eye = player.getEyePosition();
        Vec3 aim = player.getLookAngle();
        Heard best = null;
        double lowestCost = Double.MAX_VALUE;
        for (Heard heard : sounds) {
            Vec3 relative = heard.point().subtract(eye);
            double along = relative.dot(aim);
            if (relative.lengthSqr() > 100 || along < -.6) continue;
            double offset = relative.subtract(aim.scale(Math.max(0, along))).length();
            if (offset > 2.1) continue;
            double cost = offset * 4 + along * .23 + (now - heard.tick()) * .050;
            if (cost < lowestCost) {
                best = heard;
                lowestCost = cost;
            }
        }
        if (best != null) sounds.remove(best);
        return best;
    }
}
