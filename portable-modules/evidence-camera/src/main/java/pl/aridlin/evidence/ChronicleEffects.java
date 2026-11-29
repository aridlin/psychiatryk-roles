package pl.aridlin.evidence;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

final class ChronicleEffects {
    private static final double TURN = Math.PI * 2;
    private static final String[] ZERO = {"111", "101", "101", "101", "111"};
    private static final String[] ONE = {"010", "110", "010", "010", "111"};

    private ChronicleEffects() {}

    static void draw(VertexConsumer out, PoseStack.Pose pose, Vec3 camera, Vec3 point, int radius,
                     double time, boolean frozen) {
        if (frozen) {
            drawIceCracks(out, pose, camera, point, radius, time);
            return;
        }
        launchFlare(out, pose, camera, point, radius, time);
        double travel = Math.max(0, (time - .085) / .915);
        double reach = radius * (.25 + .67 * (1 - Math.pow(1 - travel, 3.05)));
        double height = .10 + travel * 1.23;
        int alpha = (int)(248 * Math.pow(1 - time, .39));
        int border = alpha << 24 | 0xff8a42;
        int light = alpha << 24 | 0xffe2ad;
        for (int sector = 0; sector < 8; sector++) {
            double phase = sector * TURN / 8 - time * .43;
            arc(out, pose, point, phase, reach, height, border);
            arc(out, pose, point, phase + .23, reach * .83, height + .025, light);
            if (sector % 2 == 0) arc(out, pose, point, phase + .10, reach * 1.05, height - .63, border);
            double cluster = phase + .42;
            Vec3 normal = new Vec3(Math.cos(cluster), 0, Math.sin(cluster));
            Vec3 tangent = new Vec3(-normal.z, 0, normal.x);
            Vec3 glyphPoint = point.add(normal.scale(reach * .92)).add(0, height + .04, 0);
            for (int digit = 0; digit < 3; digit++) {
                glyph(out, pose, glyphPoint.add(tangent.scale((digit - 1) * .29)), tangent, normal,
                    ((sector * 7 + digit * 5) & 3) > 1 ? ZERO : ONE, light);
            }
        }
    }

    private static void launchFlare(VertexConsumer out, PoseStack.Pose pose, Vec3 camera, Vec3 point,
                                    int radius, double time) {
        if (time >= .64) return;
        Vec3 towardEye = camera.subtract(point).normalize();
        if (towardEye.lengthSqr() < .5) towardEye = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(towardEye.z, 0, -towardEye.x).normalize();
        if (side.lengthSqr() < .5) side = new Vec3(1, 0, 0);
        Vec3 up = towardEye.cross(side).normalize();
        double launch = Math.max(0, (time - .065) / .575);
        double ease = 1 - Math.pow(1 - launch, 2.9);
        double contraction = time < .065 ? .32 * (1 - time / .065) : 0;
        double outer = .38 + radius * .67 * ease + contraction;
        double inner = Math.max(.05, outer * (.28 + launch * .55));
        int strength = (int)(253 * Math.pow(1 - launch, 1.05));
        Vec3 core = point.add(towardEye.scale(.25));
        for (int spoke = 0; spoke < 14; spoke++) {
            double angle = spoke * TURN / 14 + time * .19;
            Vec3 arm = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 cross = side.scale(-Math.sin(angle)).add(up.scale(Math.cos(angle)));
            double tip = outer * (spoke % 2 == 0 ? 1 : .67);
            Vec3 a = core.add(arm.scale(inner));
            Vec3 b = core.add(arm.scale(tip));
            Vec3 elbow = a.lerp(b, .56).add(cross.scale(.12 + ease * .22));
            crackRibbon(out, pose, a, elbow, towardEye, .09, strength << 24 | 0xff903a);
            crackRibbon(out, pose, elbow, b, towardEye, .053, strength << 24 | 0xffeacc);
            if (spoke % 2 == 0) {
                Vec3 ember = b.add(cross.scale(.11)).add(arm.scale(.19));
                crackRibbon(out, pose, b, ember, towardEye, .065, strength << 24 | 0xf4edda);
            }
        }
        if (launch < .36) {
            double size = .12 + .49 * Math.sin(Math.min(1, launch * 2.2) * Math.PI);
            int white = (strength * 9 / 10) << 24 | 0xfff5d4;
            quad(out, pose, core.add(side.scale(size)), core.add(up.scale(size)),
                core.subtract(side.scale(size)), core.subtract(up.scale(size)), white);
        }
    }

    private static void arc(VertexConsumer out, PoseStack.Pose pose, Vec3 point, double angle,
                            double radius, double height, int color) {
        for (int i = 0; i < 5; i++) {
            double a = angle + i * .075;
            quad(out, pose, orbit(point, a, radius, height), orbit(point, a + .061, radius, height),
                orbit(point, a + .061, radius - .13, height), orbit(point, a, radius - .13, height), color);
        }
    }

    private static Vec3 orbit(Vec3 point, double angle, double radius, double height) {
        return point.add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    private static void glyph(VertexConsumer out, PoseStack.Pose pose, Vec3 origin, Vec3 tangent, Vec3 normal,
                              String[] bitmap, int color) {
        double size = .070;
        for (int row = 0; row < bitmap.length; row++) {
            for (int column = 0; column < 3; column++) {
                if (bitmap[row].charAt(column) != '1') continue;
                Vec3 cell = origin.add(tangent.scale((column - 1.5) * size)).add(normal.scale((row - 2.5) * size));
                Vec3 along = tangent.scale(size * .91), tall = normal.scale(size * .91);
                quad(out, pose, cell, cell.add(along), cell.add(along).add(tall), cell.add(tall), color);
            }
        }
    }

    private static void drawIceCracks(VertexConsumer out, PoseStack.Pose pose, Vec3 camera, Vec3 origin,
                                      int radius, double time) {
        Vec3 facing = camera.subtract(origin).normalize();
        if (facing.lengthSqr() < .5) return;
        Vec3 horizontal = new Vec3(facing.z, 0, -facing.x).normalize();
        if (horizontal.lengthSqr() < .5) horizontal = new Vec3(1, 0, 0);
        Vec3 vertical = horizontal.cross(facing).normalize();
        double spread = Math.min(1, time * 4.8);
        int alpha = (int)(255 * Math.pow(1 - time, .82));
        double surface = radius + .04;
        for (int arm = 0; arm < 9; arm++) {
            double angle = arm * TURN / 9 + .17;
            Vec3 trail = horizontal.scale(Math.cos(angle)).add(vertical.scale(Math.sin(angle)));
            Vec3 offset = horizontal.scale(-Math.sin(angle)).add(vertical.scale(Math.cos(angle)));
            Vec3 root = facing.add(horizontal.scale((arm % 3 - 1) * .19)).add(vertical.scale((arm % 2) * .12));
            Vec3 previous = surfacePoint(origin, root, surface);
            for (int segment = 1; segment <= 6; segment++) {
                double distance = segment * .157 * spread;
                double jagged = ((segment & 1) == 0 ? -.095 : .052) * spread * (arm % 3 + 1) * .69;
                Vec3 next = surfacePoint(origin, root.add(trail.scale(distance)).add(offset.scale(jagged)), surface);
                crackRibbon(out, pose, previous, next, facing, .063 + (6 - segment) * .008, alpha << 24 | 0xf1fcff);
                if (segment == 3 || segment == 5) {
                    Vec3 branch = surfacePoint(origin, root.add(trail.scale(distance + .11 * spread))
                        .add(offset.scale((jagged + (segment == 3 ? .24 : -.20)) * spread)), surface);
                    crackRibbon(out, pose, next, branch, facing, .033, (alpha * 3 / 4) << 24 | 0xaddef6);
                }
                previous = next;
            }
        }
    }

    private static Vec3 surfacePoint(Vec3 origin, Vec3 normal, double radius) {
        return origin.add(normal.normalize().scale(radius));
    }

    private static void crackRibbon(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b,
                                    Vec3 normal, double width, int color) {
        Vec3 sideways = b.subtract(a).cross(normal).normalize().scale(width);
        quad(out, pose, a.add(sideways), b.add(sideways), b.subtract(sideways), a.subtract(sideways), color);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertex(out, pose, a, color);
        vertex(out, pose, b, color);
        vertex(out, pose, c, color);
        vertex(out, pose, d, color);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, int color) {
        out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(color);
    }
}
