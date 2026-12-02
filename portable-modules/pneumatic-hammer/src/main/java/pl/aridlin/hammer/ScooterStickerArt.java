package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import java.io.DataInputStream;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class ScooterStickerArt {
    private static final ResourceLocation ITEM=ResourceLocation.parse("goplanska_kukirin:kukirin_scooter");
    private static final ResourceLocation GEOMETRY=ResourceLocation.parse("goplanska_kukirin:models/kukirin_g2.mesh");
    private static final ResourceLocation UV=ResourceLocation.parse("goplanska_kukirin:models/kukirin_g2.uvnorm");
    private static final ResourceLocation TEX=ResourceLocation.parse("goplanska_kukirin:textures/model/dyes/default.png");
    private static java.util.Optional<Surface> cached;

    private record Surface(float[][] parts,float[][] uv,StickerMesh mesh) {}

    private ScooterStickerArt() {}

    static boolean isScooter(ItemStack item) { return ITEM.equals(BuiltInRegistries.ITEM.getKey(item.getItem())); }
    static void invalidate() { cached=null; }

    private static Surface surface() {
        if (cached==null) cached=java.util.Optional.ofNullable(read());
        return cached.orElse(null);
    }

    static StickerMesh mesh() { return surface()==null?null:surface().mesh(); }

    private static Surface read() {
        var resources=Minecraft.getInstance().getResourceManager();
        if (resources.getResource(GEOMETRY).isEmpty()) return null;
        try (var vertices=new DataInputStream(resources.getResourceOrThrow(GEOMETRY).open());
             var uv=new DataInputStream(resources.getResourceOrThrow(UV).open())) {
            int[] size=new int[4];
            for (int i=0;i<4;i++) {
                size[i]=vertices.readInt();
                if (size[i]<0||size[i]>100_000) throw new IOException("Invalid scooter mesh size");
            }
            if (uv.readInt()!=0x4b553031) throw new IOException("Invalid scooter UV map");
            for (int count:size) if (uv.readInt()!=count) throw new IOException("Scooter mesh and UV map differ");
            float[][] positions=new float[4][], coordinates=new float[4][];
            var capture=new StickerMesh.Capture();
            for (int i=0;i<4;i++) {
                float[] part=positions[i]=new float[size[i]*12];
                float[] detail=coordinates[i]=new float[size[i]*15];
                for (int f=0;f<detail.length;f++) detail[f]=uv.readFloat();
                for (int j=0;j<size[i];j++) {
                    int base=j*12;
                    vertices.readInt(); // Paint is supplied by the existing textured variants.
                    for (int k=0;k<12;k++) part[base+k]=vertices.readFloat();
                    capture.triangle(point(part,base+3),point(part,base+6),point(part,base+9),
                        new Vec3(part[base],-part[base+1],-part[base+2]),i);
                }
            }
            return new Surface(positions,coordinates,capture.finish());
        } catch (IOException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not load the KuKirin sticker surface",error);
            return null;
        }
    }

    private static Vec3 point(float[] data,int at) { return new Vec3(.5+data[at],.5-data[at+1],.5-data[at+2]); }

    @SuppressWarnings("unused")
    public static void onPart(int part,LivingEntity scooter,PoseStack pose,MultiBufferSource buffers,int light) {
        ItemStack item=scooter.getItemBySlot(EquipmentSlot.FEET);
        if (!StickerData.present(item) || !isScooter(item)) return;
        StickerMesh mesh=mesh();
        if (mesh==null) return;
        pose.pushPose();
        pose.scale(1,-1,-1);
        pose.translate(-.5,-.5,-.5);
        StickerClient.drawMesh(pose,buffers,item,mesh,light,part);
        pose.popPose();
    }

    static boolean preview(ItemStack item,PoseStack pose,MultiBufferSource buffers,int light) {
        Surface surface=surface();
        if (surface==null) return false;
        PoseStack.Pose matrix=pose.last();
        var texture=texture(item);
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        for (int part=0;part<4;part++) {
            float[] positions=surface.parts()[part],uv=surface.uv()[part];
            for (int tri=0;tri<positions.length/12;tri++) for (int corner=0;corner<4;corner++) {
                int index=Math.min(corner,2), p=tri*12+3+index*3, t=tri*15+index*5;
                out.addVertex(matrix,positions[p],-positions[p+1],-positions[p+2]).setColor(-1)
                    .setUv(uv[t],uv[t+1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(matrix,uv[t+2],-uv[t+3],-uv[t+4]);
            }
        }
        pose.pushPose();
        pose.translate(-.5,-.5,-.5);
        StickerClient.drawMesh(pose,buffers,item,surface.mesh(),light,-1);
        pose.popPose();
        return true;
    }

    private static ResourceLocation texture(ItemStack item) {
        var data=item.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (data==null) return TEX;
        var tag=data.copyTag();
        if (!tag.contains("ScooterDye")) return TEX;
        int color=tag.getInt("ScooterDye");
        return color<0||color>15?TEX:ResourceLocation.parse("goplanska_kukirin:textures/model/dyes/"+
            net.minecraft.world.item.DyeColor.byId(color).getName()+".png");
    }
}
