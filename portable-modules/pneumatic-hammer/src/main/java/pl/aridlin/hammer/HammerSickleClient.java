package pl.aridlin.hammer;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

final class HammerSickleClient {
    private static final ResourceLocation FLAG=HammerMod.id("textures/gui/soviet_flag.png");
    private static final HashMap<UUID,Anthem> playing=new HashMap<>();
    private static long lastFrame;
    private static float opacity;

    private HammerSickleClient() {}

    static void install() {
        NeoForge.EVENT_BUS.addListener(HammerSickleClient::tick);
        NeoForge.EVENT_BUS.addListener(HammerSickleClient::overlay);
    }

    static boolean active(Player player) {
        var main=player.getMainHandItem();
        var off=player.getOffhandItem();
        return player.isAlive() && !player.isSpectator()
            && (main.is(HammerMod.SICKLE.get())&&HammerMod.isHammer(off)
                || off.is(HammerMod.SICKLE.get())&&HammerMod.isHammer(main));
    }

    private static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        playing.values().removeIf(anthem->{
            if (mc.level==null || mc.level!=anthem.player.level() || anthem.player.isRemoved() || !active(anthem.player)) {
                anthem.end();
                return true;
            }
            return false;
        });
        if (mc.level==null || mc.player==null) return;
        for (var player:mc.level.players()) {
            if (!active(player) || mc.player.distanceToSqr(player)>32*32 || playing.containsKey(player.getUUID())) continue;
            var anthem=new Anthem(player);
            playing.put(player.getUUID(),anthem);
            mc.getSoundManager().play(anthem);
        }
    }

    private static void overlay(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        long now=System.nanoTime();
        if (mc.level==null || mc.player==null) {
            opacity=0;
            lastFrame=now;
            return;
        }
        float seconds=lastFrame==0?0:Math.min(now-lastFrame,100_000_000L)/1_000_000_000F;
        lastFrame=now;
        opacity=net.minecraft.util.Mth.approach(opacity,active(mc.player)?.27F:0,seconds*(active(mc.player)?.047F:.27F));
        if (opacity<.001F || mc.options.hideGui) return;
        var gui=event.getGuiGraphics();
        int width=gui.guiWidth(), height=gui.guiHeight(), rendered=Math.max(height,(width+1)/2);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        gui.setColor(1,1,1,opacity);
        gui.blit(FLAG,(width-rendered*2)/2,(height-rendered)/2,rendered*2,rendered,0,0,600,300,600,300);
        gui.setColor(1,1,1,1);
        RenderSystem.disableBlend();
    }

    private static final class Anthem extends AbstractTickableSoundInstance {
        private final Player player;

        Anthem(Player player) {
            super(HammerMod.SOVIET_ANTHEM.get(),SoundSource.PLAYERS,RandomSource.create());
            this.player=player;
            volume=.78F;
            pitch=1;
            follow();
        }

        private void follow() {
            x=player.getX();
            y=player.getY()+.8;
            z=player.getZ();
        }

        void end() { stop(); }

        @Override public void tick() {
            if (player.isRemoved() || !active(player)) end();
            else follow();
        }
    }
}
