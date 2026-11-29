package pl.aridlin.evidence;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3f;

final class CapturePrank {
    private static final Map<UUID, Integer> DUE = new HashMap<>();
    private static final int[] COLORS = {0xff4b70, 0xff9d36, 0xffe34c, 0x6bea65, 0x4de0f3, 0x8d7bff, 0xf17cfc};
    private static final ResourceLocation FANFARE = ResourceLocation.fromNamespaceAndPath("psychiatryk_confetti", "fanfare");

    static void start(ServerPlayer player) {
        if (DUE.putIfAbsent(player.getUUID(), player.server.getTickCount() + 30) != null) return;
        var text = Component.empty();
        String line = "You've got AIDS!";
        for (int i = 0; i < line.length(); i++) {
            int color = COLORS[i % COLORS.length];
            text.append(Component.literal(line.substring(i, i + 1)).withStyle(style -> style.withColor(color).withBold(true)));
        }
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(2, 28, 8));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(text));
        var fanfare = BuiltInRegistries.SOUND_EVENT.getOptional(FANFARE).orElse(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
        player.serverLevel().playSound(null, player.blockPosition(), fanfare, SoundSource.PLAYERS, 1, 1);
    }

    static void tick(MinecraftServer server) {
        DUE.entrySet().removeIf(entry -> {
            if (server.getTickCount() < entry.getValue()) return false;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive()) return true;
            var level = player.serverLevel();
            for (int rgb : COLORS) {
                var tint = new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
                level.sendParticles(new DustParticleOptions(tint, 1.3f), player.getX(), player.getY(0.6), player.getZ(),
                    12, .5, .55, .5, .16);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1, 1.2f);
            return true;
        });
    }

    static void clear() {
        DUE.clear();
    }
}
