package pl.aridlin.psychiatryk.confetti;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import com.mojang.math.Axis;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

public final class WandClient {
    private static long warningUntil, diagnosisUntil;
    private static String warning="";
    private static boolean sceneShown;
    private static final Map<UUID,Long> hidden = new HashMap<>();
    private static final Map<UUID, Bonk> bonks = new HashMap<>();
    private static final class Bonk {
        final long start = now();
        boolean sounded;
    }
    private static long now(){return System.nanoTime()/1_000_000;}
    public static void install(){
        ConfettiStrips.install();
        NeoForge.EVENT_BUS.addListener(WandClient::renderHeldWand);
        NeoForge.EVENT_BUS.addListener(WandClient::tickBonks);
        NeoForge.EVENT_BUS.addListener(WandClient::overlay);
        NeoForge.EVENT_BUS.addListener(WandClient::opening);
        NeoForge.EVENT_BUS.addListener(WandClient::miss);
        NeoForge.EVENT_BUS.addListener(WandClient::hide);
        NeoForge.EVENT_BUS.addListener(WandClient::logout);
    }
    public static void receive(WandEffect effect){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null)return;
        if(effect.stage()==0 || effect.stage()==3){
            warningUntil=now()+1500;
            warning=effect.target().equals(mc.player.getUUID())?"You've got AIDS!":effect.name()+" has got AIDS!";
            if (effect.stage() == 3) bonks.put(effect.target(), new Bonk());
            if(effect.target().equals(mc.player.getUUID())) {diagnosisUntil=now()+10_000;sceneShown=false;}
        } else if(effect.stage()==2){hidden.put(effect.target(),now()+1800);ConfettiStrips.burst(mc.level, effect.target(), effect.origin());}
        else if(effect.stage()==1 && effect.target().equals(mc.player.getUUID())){
            diagnosisUntil=now()+10_000;
            if(mc.screen instanceof DeathScreen death && !sceneShown){sceneShown=true;mc.setScreen(new DoctorOfficeScreen(death));}
            else if(!sceneShown){sceneShown=true;mc.setScreen(new DoctorOfficeScreen(null));}
        }
    }
    private static void miss(PlayerInteractEvent.LeftClickEmpty e){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player!=null && !mc.player.isSpectator() && mc.player.getMainHandItem().is(ConfettiWandMod.WAND.get()) && !mc.player.getCooldowns().isOnCooldown(ConfettiWandMod.WAND.get())) PacketDistributor.sendToServer(MissRequest.INSTANCE);
    }
    private static void opening(ScreenEvent.Opening e){
        if(e.getNewScreen() instanceof DeathScreen death && now()<diagnosisUntil){
            if(e.getCurrentScreen() instanceof DoctorOfficeScreen scene){scene.setDeathScreen(death);e.setCanceled(true);}
            else if(!sceneShown){sceneShown=true;e.setNewScreen(new DoctorOfficeScreen(death));}
        }
    }
    private static void hide(RenderLivingEvent.Pre<?,?> e){
        Long until=hidden.get(e.getEntity().getUUID());
        if(until!=null){if(now()<until)e.setCanceled(true);else hidden.remove(e.getEntity().getUUID());}
    }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut e){warningUntil=diagnosisUntil=0;hidden.clear();bonks.clear();sceneShown=false;}
    public static void finish(){diagnosisUntil=0;}
    private static void overlay(RenderGuiEvent.Post e){
        Minecraft mc=Minecraft.getInstance();if(mc.player==null)return;
        hidden.entrySet().removeIf(entry -> entry.getValue() < now());
        GuiGraphics g=e.getGuiGraphics();int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
        if(now()<warningUntil){
            g.pose().pushPose();float scale=Math.min(2F,(w-24F)/Math.max(1,mc.font.width(warning)));g.pose().translate(w/2F,h*.27F,0);g.pose().scale(scale,scale,1);
            rainbow(g,warning,-mc.font.width(warning)/2,0,now());g.pose().popPose();
        }
    }

    public static float bonkProgress(UUID player) {
        Bonk bonk = bonks.get(player);
        return bonk == null ? 1F : Math.min(1F, (now() - bonk.start) / 820F);
    }

    public static float rebound(float progress) {
        if (progress < .25F) return 0;
        if (progress < .56F) return smooth((progress - .25F) / .31F);
        return 1 - smooth((progress - .56F) / .44F);
    }

    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    private static void tickBonks(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (var entry : bonks.entrySet()) {
            Bonk bonk = entry.getValue();
            if (bonk.sounded || now() - bonk.start < 450) continue;
            bonk.sounded = true;
            var target = mc.level.getPlayerByUUID(entry.getKey());
            if (target != null) {
                mc.level.playLocalSound(target.getX(), target.getEyeY(), target.getZ(), ConfettiWandMod.BONK.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 1F, 1F, false);
            }
        }
        bonks.values().removeIf(bonk -> now() - bonk.start >= 820);
    }

    private static void renderHeldWand(RenderHandEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || event.getHand() != InteractionHand.MAIN_HAND
            || !event.getItemStack().is(ConfettiWandMod.WAND.get())) return;
        float t = bonkProgress(mc.player.getUUID());
        if (t >= 1) return;
        event.setCanceled(true);
        boolean left = mc.player.getMainArm() == HumanoidArm.LEFT;
        float side = left ? -1 : 1;
        float strike = rebound(t);
        float dip = t < .25F ? smooth(t / .25F) : 1 - strike;
        float recovery = t < .75F ? 0 : smooth((t - .75F) / .25F);
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(side * (.43F - .40F * strike), -.48F - .32F * dip + .42F * strike + .32F * recovery,
            -.86F + .32F * strike);
        pose.mulPose(Axis.ZP.rotationDegrees(29 + (18 - 29) * strike));
        pose.mulPose(Axis.XP.rotationDegrees(-12 - 42 * strike));
        pose.scale(.88F, .88F, .88F);
        mc.gameRenderer.itemInHandRenderer.renderItem(mc.player, event.getItemStack(), ItemDisplayContext.NONE,
            left, pose, event.getMultiBufferSource(), event.getPackedLight());
        pose.popPose();
    }

    static void rainbow(GuiGraphics g,String s,int x,int y,long time){
        var font=Minecraft.getInstance().font;
        for(int i=0;i<s.length();i++){String c=s.substring(i,i+1);int rgb=ConfettiWandMod.PALETTE[(i+(int)(time/90))%ConfettiWandMod.PALETTE.length];g.drawString(font,c,x,y,0xff000000|rgb,true);x+=font.width(c);}
    }
}
