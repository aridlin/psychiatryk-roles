package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

final class BarricadeGlazing extends RenderType {
    private static final RenderType PANE=create("pneumatic_hammer_glazing", DefaultVertexFormat.NEW_ENTITY,
        VertexFormat.Mode.QUADS, 8192, false, true, CompositeState.builder()
            .setTextureState(new TextureStateShard(HammerMod.id("textures/item/white.png"),false,false))
            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
            .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
            .createCompositeState(false));
    private static final MultiBufferSource.BufferSource PANES=MultiBufferSource.immediate(new ByteBufferBuilder(8192));
    private static boolean pending;

    private BarricadeGlazing() {
        super("pneumatic_hammer_glazing_factory",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,
            8192,false,true,()->{},()->{});
    }

    static VertexConsumer vertices() {
        pending=true;
        return PANES.getBuffer(PANE);
    }

    static void composite(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || !pending) return;
        // Flush the opaque custom models first. Panes depth-test against those models without writing depth.
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        PANES.endBatch(PANE);
        pending=false;
    }
}
