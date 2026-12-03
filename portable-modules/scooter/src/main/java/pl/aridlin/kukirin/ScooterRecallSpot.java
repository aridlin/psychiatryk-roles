package pl.aridlin.kukirin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

record ScooterRecallSpot(Vec3 position, int yaw) {
    static final double REACH = 12;
    static final double HALF_WIDTH = .43;
    static final double HALF_LENGTH = .88;
    static final double HEIGHT = 1.5;

    static ScooterRecallSpot aim(Player player) {
        Vec3 eye = player.getEyePosition();
        BlockHitResult hit = player.level().clip(new ClipContext(eye,
            eye.add(player.getLookAngle().scale(REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) return null;
        Vec3 point = hit.getLocation();
        // Keep the landing reticle stable under small changes in mouse aim.
        Vec3 snapped = new Vec3(snap(point.x), point.y, snap(point.z));
        int yaw = Math.floorMod(Math.round(Mth.wrapDegrees(player.getYRot()) / 90F) * 90, 360);
        return new ScooterRecallSpot(snapped, yaw);
    }

    private static double snap(double value) {
        return (Math.floor(value * 16) + .5) / 16;
    }

    Vec3 point(double across, double height, double forward) {
        return switch (yaw) {
            case 90 -> position.add(-forward, height, across);
            case 180 -> position.add(-across, height, -forward);
            case 270 -> position.add(forward, height, -across);
            default -> position.add(across, height, forward);
        };
    }

    AABB volume(double minX, double minZ, double maxX, double maxZ, double low, double high) {
        return new AABB(point(minX, low, minZ), point(maxX, high, maxZ));
    }

    AABB footprint() {
        return volume(-HALF_WIDTH, -HALF_LENGTH, HALF_WIDTH, HALF_LENGTH, .001, HEIGHT);
    }

    boolean available(Level level, Player player) {
        var box = footprint();
        if (!level.getWorldBorder().isWithinBounds(box)
            || box.minY < level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()
            || !level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                                  BlockPos.containing(box.maxX, box.maxY, box.maxZ))
            || player.getBoundingBox().intersects(box) || level.containsAnyLiquid(box)
            || !level.noCollision(null, box)) return false;
        // Aiming can snap from one stair tread to the other. Check the center again
        // before spawning, including after a source chunk finishes loading.
        return !level.noCollision(null, volume(-.12, -.12, .12, .12, -.035, 0));
    }
}
