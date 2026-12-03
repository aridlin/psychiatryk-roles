package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/** The backing stays stationary while the lifted portion bends along the peel line. */
final class StickerPaper {
    record Curl(float x, float y, float amount) {
        static final Curl FLAT = new Curl(0, 1, 0);
    }

    private StickerPaper() {}

    static void draw(PoseStack pose, MultiBufferSource buffers, int id, float width, float height, Curl curl, int light) {
        int finish = StickerCatalog.finish(id);
        int cells = curl.amount == 0 ? (finish == 0 ? 1 : 6) : 10;
        float halfWidth = width / 2, halfHeight = height / 2;
        float extent = Math.abs(curl.x) * halfWidth + Math.abs(curl.y) * halfHeight;
        float atlasX = id % StickerClient.COLS * StickerClient.TW;
        float atlasY = (id % StickerClient.PAGE_SIZE) / StickerClient.COLS * StickerClient.TH;
        var vertices = buffers.getBuffer(StickerClient.printType(id));
        int brightness = Math.max(light, LightTexture.pack(7, 7));
        float angle = StickerClient.finishAngle(pose, 0, 0, 1);
        for (int row = 0; row < cells; row++) for (int col = 0; col < cells; col++) {
            for (int corner = 0; corner < 4; corner++) {
                float s = (col + (corner == 1 || corner == 2 ? 1F : 0F)) / cells;
                float t = (row + (corner < 2 ? 1F : 0F)) / cells;
                float x = s * width - halfWidth, y = halfHeight - t * height;
                float along = .5F + (x * curl.x + y * curl.y) / (extent * 2);
                float peeled = Math.max(0, along + curl.amount - 1);
                float bend = peeled * 2.3F;
                float recession = (bend - Mth.sin(bend)) * extent * .62F;
                float lift = (1 - Mth.cos(bend)) * extent * .63F;
                int tint = StickerClient.finishTint(finish, col, row, angle + bend * .13F);
                if (bend > .01F) {
                    int shade = (int)(15 * Mth.sin(bend));
                    tint = 0xff000000 | Math.max(0, ((tint >> 16) & 255) - shade) << 16
                        | Math.max(0, ((tint >> 8) & 255) - shade) << 8 | Math.max(0, (tint & 255) - shade);
                }
                vertices.addVertex(pose.last(), x - curl.x * recession, y - curl.y * recession, .001F + lift)
                    .setColor(tint)
                    .setUv((atlasX + s * (StickerClient.TW - 1) + .5F) / StickerClient.ATLAS_W,
                           (atlasY + t * (StickerClient.TH - 1) + .5F) / StickerClient.ATLAS_H)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(brightness)
                    .setNormal(pose.last(), -curl.x * Mth.sin(bend), -curl.y * Mth.sin(bend), Mth.cos(bend));
            }
        }
    }

    static float ease(float value) {
        float t = Mth.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
