package pl.aridlin.hammer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class StickerConfirmScreen extends Screen {
    private final Runnable apply;
    private final Runnable cancel;
    private final boolean item;
    final BlockPos block;
    final StickerData.Decal decal;

    private StickerConfirmScreen(boolean item, BlockPos block, StickerData.Decal decal, Runnable apply, Runnable cancel) {
        super(Component.translatable("pneumatic_hammer.sticker.confirm"));
        this.item = item;
        this.block = block;
        this.decal = decal;
        this.apply = apply;
        this.cancel = cancel;
    }

    static StickerConfirmScreen item(Runnable apply, Runnable cancel) {
        return new StickerConfirmScreen(true, null, null, apply, cancel);
    }

    static void block(StickerNet.BlockPreview preview) {
        var client = net.minecraft.client.Minecraft.getInstance();
        if (client.level == null || !client.level.dimension().location().equals(preview.dimension())) return;
        var decals = StickerData.decode(preview.decal().getList("Decals", 10));
        if (decals.size() != 1) return;
        client.setScreen(new StickerConfirmScreen(false, preview.position(), decals.getFirst(),
            () -> PacketDistributor.sendToServer(new StickerNet.BlockApply(preview.token())), () -> {}));
    }

    boolean item() { return item; }

    @Override protected void init() {
        if (minecraft.player != null) minecraft.player.displayClientMessage(Component.empty(), true);
        int y = Math.min(height - 30, (int) (height * .81));
        addRenderableWidget(Button.builder(title, button -> {
            minecraft.setScreen(null);
            apply.run();
        }).bounds(width / 2 - 107, y, 104, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> {
            minecraft.setScreen(null);
            cancel.run();
        }).bounds(width / 2 + 3, y, 104, 20).build());
    }

    @Override public void onClose() {
        super.onClose();
        cancel.run();
        if (item) StickerHandling.escape();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {}
}
