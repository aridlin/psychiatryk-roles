package pl.aridlin.hammer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

final class ThinkPadScreen extends Screen {
    private final ThinkPad.Placed laptop;
    private final int slot;
    private EditBox address;
    private int x, y, w, h;
    private String message = "";

    ThinkPadScreen(ThinkPad.Placed laptop, int slot) {
        super(Component.literal("ThinkPad"));
        this.laptop = laptop;
        this.slot = slot;
    }

    private ItemStack item() {
        if (laptop != null) return laptop.isRemoved() ? ItemStack.EMPTY : laptop.laptop();
        return minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getInventory().getItem(slot);
    }

    @Override protected void init() {
        w = Math.min(544, Math.min(width - 36, (int)((height - 46) * 1.57F)));
        h = Math.round(w * 281F / 480F);
        x = (width - w) / 2;
        y = (height - h - 24) / 2;
        var state = ThinkPad.playback(item());
        int toolbar = y + scaleY(38);
        int start = x + scaleX(116);
        int end = x + scaleX(466);
        int controlW = 26;
        String previous = address == null
            ? state == null ? "" : "https://youtu.be/" + state.video() : address.getValue();
        address = addRenderableWidget(new EditBox(font, start, toolbar, Math.max(12, end - start - 2*controlW - 5),
            17, Component.literal("YouTube link")));
        address.setMaxLength(300);
        address.setValue(previous);
        address.setHint(Component.literal("Paste YouTube link"));
        address.setResponder(change -> message = "");
        addRenderableWidget(Button.builder(Component.literal("▶"), button -> play())
            .bounds(end - 2*controlW - 2, toolbar, controlW, 17)
            .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Play"))).build());
        addRenderableWidget(Button.builder(Component.literal("■"), button -> submit(""))
            .bounds(end - controlW, toolbar, controlW, 17)
            .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Stop"))).build());
        setInitialFocus(address);
    }

    private int scaleX(int value) { return Math.round(value * w / 480F); }
    private int scaleY(int value) { return Math.round(value * h / 281F); }

    private void play() {
        String id = ThinkPad.videoId(address.getValue());
        if (id == null) {
            message = "Paste a valid YouTube link";
            return;
        }
        submit(id);
    }

    private void submit(String link) {
        if (!ThinkPad.isLaptop(item())) return;
        PacketDistributor.sendToServer(new ThinkPadNet.Play(laptop == null ? -1 : laptop.getId(), slot, link));
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && address.isFocused()) {
            play();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void tick() {
        if (!ThinkPad.isLaptop(item()) || (laptop != null && (minecraft.player == null
            || minecraft.player.distanceToSqr(laptop) > 4.5 * 4.5))) onClose();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        // The laptop and its controls form one sharp surface. The world is dimmed in render().
    }


    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var textures = ThinkPadClient.textures(item());
        graphics.fill(0, 0, width, height, 0x7d080b13);
        graphics.fill(x-9, y-11, x+w+9, y+h+11, 0xff16171b);
        graphics.fill(x-8, y-10, x+w+8, y-9, 0xff41434a);
        graphics.fill(x+w/2-2, y-7, x+w/2+2, y-4, 0xff474b55);
        graphics.blit(textures.desktop(), x, y, w, h, 0, 0, 480, 281, 480, 281);
        int screenX = x + scaleX(118), screenY = y + scaleY(70);
        int screenW = scaleX(337), screenH = scaleY(190);
        if (textures.movie() != null) {
            graphics.blit(textures.movie(), screenX, screenY, screenW, screenH, 0, 0, 320, 180, 320, 180);
        }
        // Physical hinge and the first rows of keys stay visible below the open lid.
        graphics.fill(x+8,y+h+9,x+scaleX(90),y+h+14,0xff535660);
        graphics.fill(x+w-scaleX(90),y+h+9,x+w-8,y+h+14,0xff535660);
        graphics.fill(x-13,y+h+14,x+w+13,y+h+38,0xff212329);
        int stride = Math.max(7, w / 18);
        for (int col=0; col<16; col++) {
            int left = x + (w - stride*16)/2 + col*stride;
            graphics.fill(left,y+h+18,left+stride-2,y+h+26,0xff3a3b42);
            graphics.fill(left+1,y+h+28,left+stride-1,y+h+35,0xff35363b);
        }
        graphics.fill(x+w/2+1,y+h+27,x+w/2+6,y+h+32,0xffd03046);
        if (!message.isEmpty()) graphics.drawString(font,message,screenX+5,screenY+5,0xffffb29f,true);
        super.render(graphics, mouseX, mouseY, delta);
    }
}
