package pl.aridlin.hammer;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

final class PipeHud {
    private static long starts;
    private static int streak;

    static void install() {
        NeoForge.EVENT_BUS.addListener(PipeHud::attack);
        NeoForge.EVENT_BUS.addListener(PipeHud::draw);
    }

    private static void attack(InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (!event.isAttack() || player == null || !player.getMainHandItem().is(HammerMod.RHYTHM_PIPE.get())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (!player.isSpectator() && !player.isUsingItem()) PacketDistributor.sendToServer(HammerNet.PipeAttack.INSTANCE);
    }

    static void action(HammerNet.Action action, long now) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        boolean owner = player.getUUID().equals(action.player());
        if (action.kind() == HammerNet.PIPE_CRIT) {
            if (owner || player.getId() == action.entity()) HammerShaders.pipeAccent(action.point(), now);
            return;
        }
        if (!owner) return;
        if (action.kind() == HammerNet.PIPE_START) {
            starts = now + PipeChart.COUNT_IN * 50_000_000L;
            streak = 0;
        } else if (action.kind() == HammerNet.PIPE_STOP) {
            clear();
        } else if (action.kind() == HammerNet.PIPE_STREAK) {
            streak = action.entity();
        }
    }

    static void clear() {
        starts = 0L;
        streak = 0;
    }

    private static void draw(RenderGuiEvent.Post event) {
        var client = Minecraft.getInstance();
        if (starts == 0L || client.player == null || !client.player.getMainHandItem().is(HammerMod.RHYTHM_PIPE.get())
            || client.options.hideGui) return;
        var gui = event.getGuiGraphics();
        int center = gui.guiWidth() / 2;
        int y = gui.guiHeight() - 79;
        long elapsed = (System.nanoTime() - starts) / 1_000_000L;
        var chart = PipeChart.BLACK_BETTY;
        var cue = chart.grade(elapsed);
        gui.fill(center - 59, y, center + 59, y + 22, 0xC3191716);
        gui.fill(center - 52, y + 10, center + 52, y + 11, 0xFF736758);
        gui.fill(center - 1, y + 2, center + 2, y + 17, cue == null ? 0xFFCFC5B9 : cue.accent() ? 0xFFFFB64A : 0xFFE9EEE1);
        long loop = Math.max(0, Math.floorDiv(elapsed, chart.period()));
        for (long cycle = Math.max(0, loop - 1); cycle <= loop + 1; cycle++) {
            for (var note : chart.cues()) {
                long difference = cycle * chart.period() + note.time() - elapsed;
                if (Math.abs(difference) > 550) continue;
                int x = center + (int)(difference * .091);
                int color = note.accent() ? 0xFFFBA94A : 0xFFABB1A8;
                gui.fill(x - 2, y + 6, x + 3, y + 15, color);
            }
        }
        for (int i = 0; i < 3; i++) {
            int x = center - 13 + 9 * i;
            gui.fill(x, y + 18, x + 7, y + 20, i < streak ? 0xFFFFB64A : 0xFF60564C);
        }
        if (streak == 3) gui.drawCenteredString(client.font,
            Component.translatable("pneumatic_hammer.rhythm_pipe.launch_ready"), center, y - 10, 0xFFFFC45B);
    }
}
