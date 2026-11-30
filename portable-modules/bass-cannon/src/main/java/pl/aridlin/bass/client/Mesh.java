package pl.aridlin.bass.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Fixed geometry rendered through Minecraft's normal lit entity pipeline. */
final class Mesh {
    private record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, int color) {}
    private final List<Face> faces = new ArrayList<>();

    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        Vec3 normal = b.subtract(a).cross(c.subtract(a)).normalize();
        if (normal.lengthSqr() > .5) faces.add(new Face(a, b, c, d, normal, color));
    }

    Mesh box(double x, double y, double z, double right, double top, double back, int color) {
        Vec3 a = new Vec3(x, y, z), b = new Vec3(right, y, z);
        Vec3 c = new Vec3(right, top, z), d = new Vec3(x, top, z);
        Vec3 e = new Vec3(x, y, back), f = new Vec3(right, y, back);
        Vec3 g = new Vec3(right, top, back), h = new Vec3(x, top, back);
        quad(a, d, c, b, color);
        quad(e, f, g, h, color);
        quad(a, e, h, d, color);
        quad(b, c, g, f, color);
        quad(d, h, g, c, color);
        quad(a, b, f, e, color);
        return this;
    }

    private static Vec3 polar(double degrees, double x, double y, double z, double radiusX, double radiusY) {
        return new Vec3(x + Math.cos(degrees) * radiusX, y + Math.sin(degrees) * radiusY, z);
    }

    Mesh ring(double x, double y, double z, double nextZ, double xRadius, double yRadius,
              double nextXRadius, double nextYRadius, int sides, int color) {
        for (int i = 0; i < sides; i++) {
            double a = Math.PI * 2 * i / sides;
            double b = Math.PI * 2 * (i + 1) / sides;
            Vec3 p = polar(a, x, y, z, xRadius, yRadius);
            Vec3 q = polar(b, x, y, z, xRadius, yRadius);
            Vec3 r = polar(b, x, y, nextZ, nextXRadius, nextYRadius);
            Vec3 s = polar(a, x, y, nextZ, nextXRadius, nextYRadius);
            if (p.distanceToSqr(q) < 1e-12) quad(p, r, s, s, color);
            else quad(p, q, r, s, color);
        }
        return this;
    }

    Mesh extrude(double[][] outline, double z, double back, int color) {
        for (int i = 1; i + 1 < outline.length; i++) {
            Vec3 a = point(outline[0], z), b = point(outline[i], z), c = point(outline[i + 1], z);
            quad(a, c, b, b, color);
            a = point(outline[0], back);
            b = point(outline[i], back);
            c = point(outline[i + 1], back);
            quad(a, b, c, c, color);
        }
        for (int i = 0; i < outline.length; i++) {
            int next = (i + 1) % outline.length;
            quad(point(outline[i], z), point(outline[next], z), point(outline[next], back), point(outline[i], back), color);
        }
        return this;
    }

    private static Vec3 point(double[] xy, double z) {
        return new Vec3(xy[0], xy[1], z);
    }

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        for (Face face : faces) {
            vertex(out, pose, face, face.a, light, overlay);
            vertex(out, pose, face, face.b, light, overlay);
            vertex(out, pose, face, face.c, light, overlay);
            vertex(out, pose, face, face.d, light, overlay);
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Face face, Vec3 point, int light, int overlay) {
        out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z)
            .setColor(face.color | 0xff000000).setUv(.5f, .5f).setOverlay(overlay).setLight(light)
            .setNormal(pose, (float)face.normal.x, (float)face.normal.y, (float)face.normal.z);
    }
}
