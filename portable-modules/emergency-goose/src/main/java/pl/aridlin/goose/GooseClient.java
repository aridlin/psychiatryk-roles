package pl.aridlin.goose;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;

final class GooseClient {
    private static final ModelLayerLocation LAYER = new ModelLayerLocation(EmergencyGooseMod.id("goose"), "main");
    private static final ResourceLocation TEXTURE = EmergencyGooseMod.id("textures/entity/goose.png");

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterLayerDefinitions e) -> e.registerLayerDefinition(LAYER, Model::layer));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerEntityRenderer(EmergencyGooseMod.GOOSE.get(), Renderer::new));
        bus.addListener(GooseClient::privatePack);
    }

    private static void privatePack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        Path root = FMLPaths.CONFIGDIR.get().resolve("emergency_goose/private-honks");
        try {
            Files.createDirectories(root.resolve("assets/emergency_goose/sounds/private"));
            Path metadata = root.resolve("pack.mcmeta");
            if (!Files.exists(metadata)) {
                try (var template = GooseClient.class.getResourceAsStream("/private-honks/pack.mcmeta")) {
                    if (template == null) return;
                    Files.copy(template, metadata);
                }
            }
        } catch (java.io.IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not prepare the Emergency Goose private resource pack", e);
            return;
        }
        event.addRepositorySource(consumer -> {
            var location = new PackLocationInfo("emergency_goose_private_honks",
                Component.translatable("pack.emergency_goose.private_honks"), PackSource.BUILT_IN, Optional.empty());
            var pack = Pack.readMetaAndCreate(location, new PathPackResources.PathResourcesSupplier(root),
                PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, true));
            if (pack != null) consumer.accept(pack);
        });
    }

    private static final class Renderer extends MobRenderer<EmergencyGoose, Model> {
        Renderer(EntityRendererProvider.Context context) {
            super(context, new Model(context.bakeLayer(LAYER)), .32F);
            addLayer(new RenderLayer<>(this) {
                @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, EmergencyGoose goose,
                    float stride, float strideAmount, float partial, float age, float yaw, float pitch) {
                    if (goose.carried().isEmpty()) return;
                    pose.pushPose();
                    getParentModel().head.translateAndRotate(pose);
                    pose.translate(0, -.042, -.38);
                    pose.mulPose(Axis.ZP.rotationDegrees(90));
                    pose.scale(.36F, .36F, .36F);
                    Minecraft.getInstance().getItemRenderer().renderStatic(goose.carried(), ItemDisplayContext.GROUND,
                        light, OverlayTexture.NO_OVERLAY, pose, buffers, goose.level(), goose.getId());
                    pose.popPose();
                }
            });
        }
        @Override public ResourceLocation getTextureLocation(EmergencyGoose goose) { return TEXTURE; }
    }

    private static final class Model extends EntityModel<EmergencyGoose> {
        private final ModelPart root, head, left, right, leftWing, rightWing;
        Model(ModelPart root) {
            this.root = root;
            head = root.getChild("head");
            left = root.getChild("left_leg");
            right = root.getChild("right_leg");
            leftWing = root.getChild("left_wing");
            rightWing = root.getChild("right_wing");
        }

        static LayerDefinition layer() {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -3, -4, 8, 6, 11)
                .texOffs(40, 0).addBox(-3, -2, 6, 6, 3, 4), PartPose.offset(0, 17, 0));
            root.addOrReplaceChild("left_wing", CubeListBuilder.create().texOffs(0, 20).addBox(0, -2, -4, 2, 4, 9), PartPose.offset(3.7F, 17, 1));
            root.addOrReplaceChild("right_wing", CubeListBuilder.create().texOffs(23, 20).addBox(-2, -2, -4, 2, 4, 9), PartPose.offset(-3.7F, 17, 1));
            root.addOrReplaceChild("neck", CubeListBuilder.create().texOffs(0, 34).addBox(-1.8F, -8, -2, 4, 10, 4), PartPose.offset(0, 16, -3));
            var head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(18, 36).addBox(-2.5F, -2.5F, -3, 5, 5, 5)
                .texOffs(44, 34).addBox(-1.7F, -.5F, -6, 3, 2, 4), PartPose.offset(0, 8, -4));
            head.addOrReplaceChild("helmet", CubeListBuilder.create().texOffs(68, 0).addBox(-3, -4, -3.5F, 6, 3, 6)
                .texOffs(68, 12).addBox(-3.4F, -1.8F, -5, 7, 1, 7), PartPose.ZERO);
            head.addOrReplaceChild("eyes", CubeListBuilder.create().texOffs(60, 26).addBox(-2.57F, -1, -2.5F, 1, 1, 1)
                .texOffs(60, 26).addBox(1.57F, -1, -2.5F, 1, 1, 1), PartPose.ZERO);
            for (int side : new int[]{-1, 1}) {
                root.addOrReplaceChild(side == 1 ? "left_leg" : "right_leg",
                    CubeListBuilder.create().texOffs(44, 45).addBox(-.6F, 0, -.6F, 1, 4, 1)
                        .texOffs(52, 45).addBox(-1.4F, 3.2F, -2.7F, 3, 1, 4),
                    PartPose.offset(side * 2.1F, 20, .7F));
            }
            return LayerDefinition.create(mesh, 96, 64);
        }

        @Override public void setupAnim(EmergencyGoose goose, float stride, float speed, float age, float yaw, float pitch) {
            float flap = !goose.onGround() && !goose.isPassenger() && !goose.isInWater()
                ? .50F + Mth.sin(age * 2.6F) * .52F : 0;
            leftWing.zRot = -flap;
            rightWing.zRot = flap;
            left.xRot = Mth.cos(stride * .78F) * 1.35F * speed;
            right.xRot = Mth.cos(stride * .78F + Mth.PI) * 1.35F * speed;
            head.yRot = Mth.clamp(yaw, -40, 40) * Mth.DEG_TO_RAD;
            head.xRot = Mth.clamp(pitch, -25, 25) * Mth.DEG_TO_RAD;
            head.y = 8 + Mth.cos(stride * 1.55F) * speed * .30F;
        }

        @Override public void renderToBuffer(PoseStack pose, VertexConsumer vertex, int light, int overlay, int color) {
            root.render(pose, vertex, light, overlay, color);
        }
    }
}
