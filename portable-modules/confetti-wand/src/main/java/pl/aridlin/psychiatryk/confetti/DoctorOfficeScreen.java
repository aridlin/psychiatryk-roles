package pl.aridlin.psychiatryk.confetti;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;

/** A local, animated office vignette. No teleport, dimension, chunks or fake server entities. */
public final class DoctorOfficeScreen extends Screen {
    private static final float PREMISE_END = 2.15F;
    private static final float DIAGNOSIS_START = 2.65F;
    private static final float REACTION_START = 4.9F;
    private final DoctorOfficeBuild build = new DoctorOfficeBuild();
    private DeathScreen death;
    private Villager doctor;
    private RemotePlayer patient;
    private final long started;
    private boolean speechPlayed;
    private Button next;
    public DoctorOfficeScreen(DeathScreen death){super(Component.translatable("screen.psychiatryk_confetti.office"));this.death=death;started=System.nanoTime();}
    public void setDeathScreen(DeathScreen screen){death=screen;}
    private float elapsed(){return (System.nanoTime()-started)/1_000_000_000F;}
    @Override protected void init(){
        ClientLevel level = minecraft.level;
        if (level != null && minecraft.player != null && patient == null) {
            var player = minecraft.player;
            PlayerSkin skin = player.getSkin();
            var sceneProfile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), player.getGameProfile().getName());
            patient = new RemotePlayer(level, sceneProfile) {
                @Override public PlayerSkin getSkin() { return skin; }
                @Override public boolean isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart part) {
                    return player.isModelPartShown(part);
                }
            };
            for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) {
                if (slot.isArmor()) patient.setItemSlot(slot, player.getItemBySlot(slot).copy());
            }
            doctor = new Villager(EntityType.VILLAGER, level);
            doctor.setVillagerData(doctor.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
            doctor.setNoAi(true);
        }
        next=addRenderableWidget(Button.builder(Component.translatable("screen.psychiatryk_confetti.continue"),b->onClose()).bounds(width/2-65,height-27,130,20).build());
        next.active=elapsed()>2;
        if(!speechPlayed){speechPlayed=true;minecraft.getSoundManager().play(SimpleSoundInstance.forUI(ConfettiWandMod.DOCTOR.get(),1F));}
    }
    @Override public void tick(){if(next!=null)next.active=elapsed()>2;if(elapsed()>7.5F)onClose();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean shouldCloseOnEsc(){return elapsed()>2;}
    @Override public void onClose(){
        if(elapsed()<2)return;
        WandClient.finish();
        if(death==null && minecraft.player!=null && minecraft.player.isDeadOrDying())death=new DeathScreen(null,minecraft.level!=null&&minecraft.level.getLevelData().isHardcore());
        minecraft.setScreen(death);
    }
    @Override public void removed(){minecraft.getSoundManager().stop(ConfettiWandMod.id("doctor"),net.minecraft.sounds.SoundSource.MASTER);}
    // Screen.render calls renderBackground after our custom drawing. The default blurs that drawing.
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {}

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        float time = elapsed();
        graphics.fill(0, 0, width, height, 0xff172421);
        float scale = Math.min(width / 320F, Math.max(1, height - 32) / 180F);
        int left = Math.round((width - 320 * scale) / 2);
        int top = Math.round((height - 32 - 180 * scale) / 2);
        Office room = new Office(graphics, left, top, scale);
        graphics.enableScissor(room.x(0), room.y(0), room.x(320), room.y(180));
        build.render(graphics, room.x(160), room.y(147), 32 * scale);
        graphics.disableScissor();

        room.actor(patient, 92, 91, time >= REACTION_START ? -8 : 0);
        room.actor(doctor, 228, 269, (float) Math.sin(time * 4) * 3);

        if (time < PREMISE_END) {
            room.bubble(228, 12, "Sir, I'm sorry to", "inform you...");
        } else if (time >= DIAGNOSIS_START && time < REACTION_START) {
            room.bubble(228, 12, "You have AIDS.");
        } else if (time >= REACTION_START) {
            room.bubble(92, 12, "Wait, what?");
        }
        super.render(graphics, mouseX, mouseY, partial);
    }

    private final class Office {
        private final GuiGraphics graphics;
        private final int left, top;
        private final float scale;

        Office(GuiGraphics graphics, int left, int top, float scale) {
            this.graphics = graphics;
            this.left = left;
            this.top = top;
            this.scale = scale;
        }
        int x(int x) { return left + Math.round(x * scale); }
        int y(int y) { return top + Math.round(y * scale); }
        void actor(LivingEntity actor, int center, float yaw, float pitch) {
            if (actor == null) return;
            actor.yBodyRot = actor.yBodyRotO = yaw;
            actor.yHeadRot = actor.yHeadRotO = yaw;
            actor.setYRot(yaw);
            actor.setXRot(pitch);
            float size = 49 * scale;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 275 * scale);
            InventoryScreen.renderEntityInInventory(graphics, x(center), y(152), size,
                new org.joml.Vector3f(), new org.joml.Quaternionf().rotateZ((float) Math.PI),
                new org.joml.Quaternionf(), actor);
            graphics.pose().popPose();
        }

        void bubble(int center, int top, String... lines) {
            graphics.pose().pushPose();
            graphics.pose().translate(x(center), y(top), 330 * scale);
            // Scene-relative sizing in GUI coordinates; Minecraft applies the GUI scale once.
            graphics.pose().scale(scale, scale, 1);
            int halfWidth = 12;
            for (String line : lines) halfWidth = Math.max(halfWidth, (font.width(line) + 1) / 2 + 8);
            int bottom = 12 + lines.length * font.lineHeight;
            graphics.fill(-halfWidth + 2, 2, halfWidth + 2, bottom + 2, 0x75303e37);
            graphics.fill(-halfWidth, 0, halfWidth, bottom, 0xff324339);
            graphics.fill(-halfWidth + 1, 1, halfWidth - 1, bottom - 1, 0xfffffbee);
            for (int i = 0; i < 7; i++) {
                graphics.fill(-7 + i, bottom + i, 2, bottom + i + 1, 0xff324339);
                if (i < 5) graphics.fill(-6 + i, bottom + i - 1, 1, bottom + i, 0xfffffbee);
            }
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                graphics.drawString(font, line, -font.width(line) / 2, 6 + i * font.lineHeight, 0xff26362c, false);
            }
            graphics.pose().popPose();
        }
    }
}
