package pl.aridlin.gravityanchor;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import gravitychanger.api.GravityChangerAPI;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class TunnelBridge {
    private static final double HALF_WIDTH = 1.30, THICKNESS = .13;
    private static final int LANES = 6;
    private static final ThreadLocal<Walk> WALK = new ThreadLocal<>();
    private static final Vec3 FLOOR_OFFSET = new Vec3(0, -.053, 0);
    private final List<Tile> tiles;

    private record Walk(Entity walker, Surface surface, double x, double z, boolean follow) {}
    private record Surface(double y) {
        VoxelShape collision(double x, double z) {
            return Shapes.box(x - .30, y - THICKNESS, z - .30, x + .30, y - .002, z + .30);
        }
    }

    record Tile(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 support, AABB box, VoxelShape collision, boolean rail, boolean ramp) {
        double heightAt(double x, double z) {
            double height = triangleHeight(a, b, c, x, z);
            return Double.isNaN(height) ? triangleHeight(a, c, d, x, z) : height;
        }

        private static double triangleHeight(Vec3 a, Vec3 b, Vec3 c, double x, double z) {
            double det = (b.z - c.z) * (a.x - c.x) + (c.x - b.x) * (a.z - c.z);
            if (Math.abs(det) < 1e-7) return Double.NaN;
            double u = ((b.z - c.z) * (x - c.x) + (c.x - b.x) * (z - c.z)) / det;
            double v = ((c.z - a.z) * (x - c.x) + (a.x - c.x) * (z - c.z)) / det;
            if (u < -1e-6 || v < -1e-6 || u + v > 1 + 1e-6) return Double.NaN;
            return a.y * u + b.y * v + c.y * (1 - u - v);
        }

        boolean exposed(Level level) {
            BlockPos pos = BlockPos.containing(support);
            if (!level.hasChunkAt(pos)) return false;
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (shape.isEmpty()) return true;
            for (AABB part : shape.toAabbs()) {
                if (part.contains(support.x - pos.getX(), support.y - pos.getY(), support.z - pos.getZ())) return false;
            }
            return true;
        }
    }

    TunnelBridge(List<AnchorFields.Point> curve) {
        var result = new ArrayList<Tile>();
        Vec3 lastSide = null;
        for (int i = 1; i < curve.size(); i++) {
            var a = curve.get(i - 1);
            var b = curve.get(i);
            Vec3 segment = b.position().subtract(a.position());
            double length = segment.length();
            if (length < 1e-6) continue;
            Vec3 tangent = segment.scale(1 / length);
            Vec3 side = tangent.cross(a.outward().add(b.outward())).normalize();
            if (side.lengthSqr() < 1e-6 && lastSide != null) {
                side = lastSide.subtract(tangent.scale(lastSide.dot(tangent))).normalize();
            }
            if (side.lengthSqr() < 1e-6) {
                side = tangent.cross(Math.abs(tangent.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
            }
            if (lastSide != null && lastSide.dot(side) < 0) side = side.reverse();
            if (lastSide == null) lastSide = side;
            int rows = (int) Math.ceil(length / .24);
            for (int row = 0; row < rows; row++) {
                double from = (double) row / rows, to = (double) (row + 1) / rows;
                Vec3 start = a.position().lerp(b.position(), from);
                Vec3 end = a.position().lerp(b.position(), to);
                Vec3 startSide = lastSide.lerp(side, from).normalize();
                Vec3 endSide = lastSide.lerp(side, to).normalize();
                Vec3 outward = a.outward().lerp(b.outward(), (from + to) * .5).normalize();
                boolean ramp = outward.y > .87 && Math.abs(tangent.y) <= .57;
                // Anchor bolts sit proud of the block face. Bring the floor down to the approach.
                Vec3 floorOffset = FLOOR_OFFSET.scale(Math.clamp((outward.y - .82) / .18, 0, 1));
                start = start.add(floorOffset);
                end = end.add(floorOffset);
                for (int lane = 0; lane < LANES; lane++) {
                    double left = -HALF_WIDTH + 2 * HALF_WIDTH * lane / LANES;
                    double right = -HALF_WIDTH + 2 * HALF_WIDTH * (lane + 1) / LANES;
                    result.add(tile(start.add(startSide.scale(left)), start.add(startSide.scale(right)),
                        end.add(endSide.scale(right)), end.add(endSide.scale(left)), outward, lane == 0 || lane == LANES - 1, ramp));
                }
            }
            lastSide = side;
        }
        tiles = List.copyOf(result);
    }

    List<Tile> tiles() { return tiles; }

    private static Tile tile(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 outward, boolean rail, boolean ramp) {
        Vec3 center = a.add(b).add(c).add(d).scale(.25);
        Vec3 back = outward.scale(-THICKNESS);
        AABB top = new AABB(a, b).minmax(new AABB(c, d));
        AABB box = top.minmax(top.move(back));
        return new Tile(a, b, c, d, center.add(outward.scale(-.11)), box, Shapes.create(box), rail, ramp);
    }

    private static boolean usesRamp(Entity entity) {
        return (entity instanceof Player || AnchorGravity.isScooter(entity)) && GravityChangerAPI.getGravityDirection(entity) == Direction.DOWN;
    }

    public static Vec3 followDeck(Entity entity, Vec3 movement) {
        if (!AnchorGravity.eligible(entity) || AnchorFields.snapshot(entity.level()).links().isEmpty()
            || !usesRamp(entity)) return movement;
        double x = entity.getX() + movement.x, z = entity.getZ() + movement.z;
        double feet = entity.getBoundingBox().minY;
        Surface next = surfaceAt(entity.level(), x, z, feet);
        double step = next == null ? Double.POSITIVE_INFINITY : next.y - feet;
        boolean follow = movement.y <= .01 && entity.onGround() && step >= -.35 && step <= .55;
        WALK.set(new Walk(entity, next, x, z, follow));
        // A falling player lands through the ordinary collision pass. Ground contact follows the ramp.
        if (!follow) return movement;
        return new Vec3(movement.x, step, movement.z);
    }

    public static void endWalk(Entity entity) {
        Walk walk = WALK.get();
        if (walk == null || walk.walker != entity) return;
        WALK.remove();
        if (walk.follow && Math.abs(entity.getX() - walk.x) < .01 && Math.abs(entity.getZ() - walk.z) < .01
            && Math.abs(entity.getBoundingBox().minY - walk.surface.y) < .006) {
            entity.setOnGround(true);
            entity.verticalCollisionBelow = true;
            Vec3 motion = entity.getDeltaMovement();
            if (motion.y < 0) entity.setDeltaMovement(motion.x, 0, motion.z);
            entity.fallDistance = 0;
        }
    }

    private static Surface surfaceAt(Level level, double x, double z, double feet) {
        Vec3 probe = new Vec3(x, feet, z);
        double closest = Double.POSITIVE_INFINITY;
        Surface result = null;
        for (AnchorFields.Link link : AnchorFields.snapshot(level).links()) {
            if (!link.complete() || !link.bounds().contains(probe)) continue;
            for (Tile tile : link.bridge().tiles()) {
                if (!tile.ramp || x < tile.box.minX || x > tile.box.maxX || z < tile.box.minZ || z > tile.box.maxZ) continue;
                double y = tile.heightAt(x, z);
                double gap = Math.abs(y - feet);
                if (gap < closest && tile.exposed(level)) {
                    closest = gap;
                    result = new Surface(y);
                }
            }
        }
        return result;
    }

    public static List<VoxelShape> collisions(Level level, Entity entity, AABB box) {
        if (!AnchorGravity.eligible(entity)) return List.of();
        var links = AnchorFields.snapshot(level).links();
        if (links.isEmpty()) return List.of();
        List<VoxelShape> result = new ArrayList<>();
        boolean ramp = usesRamp(entity);
        if (ramp) {
            Walk walk = WALK.get();
            Vec3 center = box.getCenter();
            boolean moving = walk != null && walk.walker == entity;
            double x = moving ? walk.x : center.x, z = moving ? walk.z : center.z;
            // A grounded move already follows this surface. Keep vanilla terrain collision,
            // but leave the ramp out of the sweep so it cannot block the player's horizontal motion.
            Surface surface = moving ? (walk.follow ? null : walk.surface) : surfaceAt(level, x, z, box.minY);
            if (surface != null && box.minY < surface.y + 1e-6 && box.maxY > surface.y - THICKNESS)
                result.add(surface.collision(x, z));
        }
        for (AnchorFields.Link link : links) {
            if (!link.complete() || !link.bounds().intersects(box)) continue;
            for (Tile tile : link.bridge().tiles()) {
                if (ramp && tile.ramp || !tile.box.intersects(box) || !tile.exposed(level)) continue;
                result.add(tile.collision);
            }
        }
        return result;
    }
}
