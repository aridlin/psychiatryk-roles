package pl.aridlin.psychiatryk.confetti;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.client.model.data.ModelData;

/** A small three-dimensional Minecraft build, drawn with the active resource pack. */
final class DoctorOfficeBuild {
    private record Piece(float x, float y, float z, BlockState state) {}
    private final List<Piece> pieces = new ArrayList<>();

    DoctorOfficeBuild() {
        var quartz = Blocks.SMOOTH_QUARTZ.defaultBlockState();
        var trim = Blocks.CYAN_TERRACOTTA.defaultBlockState();
        var glass = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        var white = Blocks.WHITE_CONCRETE.defaultBlockState();
        var gray = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        for (int x = -5; x < 5; x++) {
            for (int z = -3; z <= 2; z++) add(x, -1, z, (x + z) % 2 == 0 ? white : gray);
            for (int y = 0; y < 5; y++) {
                boolean window = x >= 2 && x <= 3 && y >= 2 && y <= 3;
                if (window) add(x, y, -3.15F, Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState());
                add(x, y, -3, window ? glass : y == 0 ? trim : quartz);
            }
        }

        var cabinet = Blocks.BIRCH_PLANKS.defaultBlockState();
        var counter = Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState();
        add(-5, 0, -2, Blocks.BARREL.defaultBlockState());
        add(-5, 1, -2, quartz);
        add(-4, 0, -2, cabinet);
        add(-4, 1, -2, quartz);
        add(-5, 2, -2, Blocks.FLOWER_POT.defaultBlockState());
        add(4, 0, -2, Blocks.CAULDRON.defaultBlockState());
        add(4, 1, -2, Blocks.TRIPWIRE_HOOK.defaultBlockState());
        add(-1, 0, .05F, Blocks.STRIPPED_BIRCH_WOOD.defaultBlockState());
        add(0, 0, .05F, cabinet);
        add(-1, 1, .05F, counter.setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        add(0, 1, .05F, counter.setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        add(.28F, 1.5F, .16F, Blocks.FLOWER_POT.defaultBlockState());
        var red = Blocks.RED_CONCRETE.defaultBlockState();
        add(-.5F, 3, -2.94F, red);
    }

    private void add(float x, float y, float z, BlockState state) { pieces.add(new Piece(x, y, z, state)); }

    void render(GuiGraphics graphics, int center, int floor, float unit) {
        var renderer = Minecraft.getInstance().getBlockRenderer();
        var buffer = graphics.bufferSource();
        var layer = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(center, floor, 4.0F * unit + 2);
        pose.scale(unit, -unit, unit);
        pose.mulPose(Axis.XP.rotationDegrees(16));
        Lighting.setupForEntityInInventory();
        for (Piece piece : pieces) {
            pose.pushPose();
            pose.translate(piece.x, piece.y, piece.z);
            renderer.renderSingleBlock(piece.state, pose, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, layer);
            pose.popPose();
        }
        buffer.endBatch(layer);
        Lighting.setupFor3DItems();
        pose.popPose();
    }
}
