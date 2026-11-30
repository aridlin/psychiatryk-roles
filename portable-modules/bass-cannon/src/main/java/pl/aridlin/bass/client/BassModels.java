package pl.aridlin.bass.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

public final class BassModels {
    private static final ResourceLocation PAINT = ResourceLocation.parse("psychiatryk_bass:textures/model/paint.png");
    // Two-sided cutout handles the hollow rings and recessed cabinet drivers.
    private static final RenderType MATERIAL = RenderType.entityCutoutNoCull(PAINT);
    private static final int INK = 0x17242e, CAST = 0x30404c, STEEL = 0x8199a1, CHROME = 0xcddfdb;
    private static final int TEAL = 0x238f85, MINT = 0x54d8b1, BRASS = 0xce9860;
    private static final Mesh FRONT_JAW = jaw(.03, TEAL);
    private static final Mesh BACK_JAW = jaw(-.026, 0x247e79);
    private static final Mesh AXLE = new Mesh().ring(0, 0, -.089, .092, .055, .055, .055, .055, 12, INK)
        .ring(0, 0, -.101, -.085, 0, 0, .048, .048, 12, BRASS)
        .ring(0, 0, .082, .099, .046, .046, 0, 0, 12, BRASS)
        .box(-.031, -.009, -.104, .029, .009, -.097, CAST);
    private static final Mesh CABINET = cabinet();
    private static final Mesh POD = new Mesh()
        .box(.09,.09,.14,.91,.65,.87,0x17242e)
        .box(.055,.13,.17,.945,.59,.84,0x405662)
        .box(.09,.539,.135,.91,.614,.853,0x238f85)
        .box(.09,.106,.135,.91,.168,.853,0x537581)
        .box(.14,.040,.26,.86,.096,.78,0x25333a)
        .box(.13,.18,.081,.19,.54,.16,0x1d2b35)
        .box(.81,.18,.081,.87,.54,.16,0x1d2b35)
        .box(.14,.587,.094,.86,.625,.151,0x238f85)
        .box(.14,.106,.094,.86,.150,.151,0x238f85)
        .box(.19,.171,.066,.22,.196,.105,BRASS)
        .box(.78,.171,.066,.81,.196,.105,BRASS);
    private static final Mesh DRIVER_FRAME = driverFrame();
    private static final Mesh CONE = cone();
    private static final Mesh ROLLER = roller();
    private static final Mesh LED_OFF = lights(0x365861);
    private static final Mesh LED_PLATE = lights(0x9de9c1);
    private static final Mesh LED_CHARGE = lights(0xffb950);
    private static final Mesh LED_FIRE = lights(0xebffec);

    private BassModels() {}

    public static void scissors(PoseStack pose, MultiBufferSource buffers, int light, int overlay, float angle) {
        var out = buffers.getBuffer(MATERIAL);
        pose.pushPose();
        pose.translate(.5, .535, .506);
        // Stagger the blades along Z so the steel passes its opposite blade at closure.
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        BACK_JAW.draw(pose.last(), out, light, overlay);
        pose.popPose();
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(-angle));
        FRONT_JAW.draw(pose.last(), out, light, overlay);
        pose.popPose();
        AXLE.draw(pose.last(), out, light, overlay);
        pose.popPose();
    }

    private static Mesh jaw(double depth, int grip) {
        double[][] tang = {{-.036,-.185},{.054,-.174},{.062,.052},{.024,.361},{-.010,.418},{-.044,.045}};
        double[][] bevel = {{-.045,.010},{-.023,.042},{.024,.361},{-.010,.418}};
        var mesh = new Mesh().extrude(tang, depth-.020, depth+.020, STEEL)
            .extrude(bevel, depth-.023, depth-.019, CHROME);
        double cx = -.025, cy = -.273;
        for (double sign : new double[]{-1, 1}) {
            mesh.ring(cx, cy, depth + sign*.041, depth + sign*.061, .140, .166, .126, .153, 18, grip)
                .ring(cx, cy, depth + sign*.061, depth + sign*.059, .126, .153, .072, .098, 18, MINT)
                .ring(cx, cy, depth + sign*.059, depth, .072, .098, .065, .091, 18, CAST);
        }
        mesh.ring(cx, cy, depth-.042, depth+.042, .140, .166, .140, .166, 18, grip);
        return mesh;
    }

    private static Mesh cabinet() {
        var mesh = new Mesh().box(.095,.102,.174,.905,.613,.89,INK)
            .box(.07,.15,.17,.93,.56,.87,CAST)
            .box(.101,.151,.067,.899,.182,.17,0x25333d).box(.101,.525,.067,.899,.561,.17,0x25333d)
            .box(.101,.182,.067,.115,.525,.17,0x25333d).box(.887,.182,.067,.899,.525,.17,0x25333d)
            .box(.092,.559,.11,.908,.618,.894,TEAL)
            .box(.09,.10,.11,.91,.152,.892,0x546877)
            .box(.315,.613,.31,.685,.671,.668,0x52616a);
        for (double x : new double[]{.093,.847}) {
            for (double z : new double[]{.156,.755}) {
                mesh.box(x,.046,z,x+.075,.108,z+.103,0x18272d);
                mesh.box(x+.009,.044,z+.011,x+.065,.062,z+.090,0x10191b);
            }
        }
        for (double z : new double[]{.23,.33,.43,.53,.63,.73}) {
            mesh.box(.065,.274,z,.08,.482,z+.035,0x13242b);
            mesh.box(.92,.274,z,.936,.482,z+.035,0x13242b);
        }
        for (double x : new double[]{.119,.864}) {
            mesh.box(x,.506,.054,x+.018,.526,.067,BRASS);
            mesh.box(x,.197,.053,x+.018,.217,.066,BRASS);
        }
        // Sloped channel joins a broad, hollow hopper mouth to the twin teeth below.
        hopperWall(mesh,.294,.706,.30,.69,.671,.212,.788,.216,.778,.876,0x63747b);
        hopperWall(mesh,.208,.792,.212,.782,.876,.202,.798,.205,.789,.901,TEAL);
        hopperWall(mesh,.255,.745,.263,.727,.774,.208,.792,.212,.782,.875,0x22333a);
        mesh.box(.199,.878,.198,.801,.911,.246,0x87988e).box(.199,.878,.743,.801,.911,.797,0x87988e)
            .box(.199,.879,.246,.249,.909,.743,0x778b84).box(.75,.879,.246,.801,.909,.743,0x778b84)
            .box(.281,.663,.327,.718,.675,.666,0x121d22);
        return mesh;
    }

    private static void hopperWall(Mesh mesh, double x0,double x1,double z0,double z1,double y,
                                   double X0,double X1,double Z0,double Z1,double Y,int color) {
        Vec3Pair walls = new Vec3Pair(x0,x1,z0,z1,y,X0,X1,Z0,Z1,Y);
        for (int i=0;i<4;i++) {
            int next=(i+1)%4;
            mesh.quad(walls.bottom[i],walls.bottom[next],walls.top[next],walls.top[i],color);
        }
    }

    private static final class Vec3Pair {
        private final net.minecraft.world.phys.Vec3[] bottom,top;
        private Vec3Pair(double x0,double x1,double z0,double z1,double y,double X0,double X1,double Z0,double Z1,double Y) {
            bottom = corners(x0,x1,z0,z1,y);
            top = corners(X0,X1,Z0,Z1,Y);
        }
        private static net.minecraft.world.phys.Vec3[] corners(double x0,double x1,double z0,double z1,double y) {
            return new net.minecraft.world.phys.Vec3[]{
                new net.minecraft.world.phys.Vec3(x0,y,z0), new net.minecraft.world.phys.Vec3(x1,y,z0),
                new net.minecraft.world.phys.Vec3(x1,y,z1), new net.minecraft.world.phys.Vec3(x0,y,z1)};
        }
    }

    private static Mesh driverFrame() {
        return new Mesh().ring(0,0,.097,.034,.182,.182,.182,.182,24,CAST)
            .ring(0,0,.034,.017,.182,.182,.164,.164,24,STEEL)
            .ring(0,0,.017,.023,.164,.164,.145,.145,24,TEAL)
            .ring(0,0,.023,.044,.145,.145,.128,.128,24,INK);
    }

    private static Mesh cone() {
        return new Mesh().ring(0,0,.045,.112,.129,.129,.054,.054,24,0x223139)
            .ring(0,0,.112,.080,.054,.054,.043,.043,24,0x4f6469)
            .ring(0,0,.080,.066,.043,.043,0,0,24,0x1a292d);
    }

    private static Mesh roller() {
        var mesh = new Mesh()
            .ring(0,0,-.19,.19,.052,.052,.052,.052,12,STEEL)
            .ring(0,0,-.191,-.19,0,0,.052,.052,12,INK)
            .ring(0,0,.19,.191,.052,.052,0,0,12,INK);
        for (int i=0;i<8;i++) {
            double angle=i*Math.PI/4;
            double x=Math.cos(angle)*.059,y=Math.sin(angle)*.059;
            for (int j=0;j<5;j++) {
                double z=-.168+.069*j+(i%2)*.013;
                mesh.box(x-.011,y-.010,z,x+.012,y+.012,z+.033,j%2==0?CAST:TEAL);
            }
        }
        return mesh;
    }

    private static Mesh lights(int color) {
        var mesh = new Mesh();
        for (int i=0;i<5;i++) {
            double x=.38+i*.052;
            mesh.box(x,.533,.06,x+.028,.568,.069,color);
        }
        return mesh;
    }

    public static void mounted(PoseStack pose, MultiBufferSource buffers, int light, int overlay, float kick, int leds) {
        var out = buffers.getBuffer(MATERIAL);
        POD.draw(pose.last(),out,light,overlay);
        pose.pushPose();
        pose.translate(.5,.346,0);
        pose.scale(1.41f,1.41f,1);
        DRIVER_FRAME.draw(pose.last(),out,light,overlay);
        pose.translate(0,0,kick);
        CONE.draw(pose.last(),out,light,overlay);
        pose.popPose();
        if (leds > 0) lamp(leds).draw(pose.last(),out,LightTexture.FULL_BRIGHT,overlay);
    }

    private static Mesh lamp(int leds) {
        return switch (leds) {
            case 1 -> LED_PLATE;
            case 2 -> LED_CHARGE;
            case 3 -> LED_FIRE;
            default -> LED_OFF;
        };
    }

    public static void boombox(PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                                float coneKick, float rollerAngle, int leds, boolean fullCabinet) {
        var out = buffers.getBuffer(MATERIAL);
        if (fullCabinet) CABINET.draw(pose.last(),out,light,overlay);
        for (double side : new double[]{.28,.72}) {
            pose.pushPose();
            pose.translate(side,.334,0);
            DRIVER_FRAME.draw(pose.last(),out,light,overlay);
            pose.translate(0,0,coneKick);
            CONE.draw(pose.last(),out,light,overlay);
            pose.popPose();
        }
        for (int direction = -1; direction <= 1; direction += 2) {
            pose.pushPose();
            pose.translate(.5,.706,.497 + .080*direction);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.mulPose(Axis.ZP.rotationDegrees(rollerAngle*direction));
            ROLLER.draw(pose.last(),out,light,overlay);
            pose.popPose();
        }
        lamp(leds).draw(pose.last(),out,leds == 0 ? light : LightTexture.FULL_BRIGHT,overlay);
    }
}
