package pl.aridlin.hammer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

record SurveyPlan(BlockPos origin, Direction face, int width, int height, int depth) {
    static final int LIMIT = 8;
    static final double REACH = 12;

    static SurveyPlan between(BlockPos first, BlockPos last, Direction face, int depth) {
        Direction across = across(face);
        Direction down = down(face);
        BlockPos difference = last.subtract(first);
        if (coordinate(difference, face) != 0) return null;
        int u = coordinate(difference, across);
        int v = coordinate(difference, down);
        if (Math.abs(u) >= LIMIT || Math.abs(v) >= LIMIT || depth < 1 || depth > LIMIT) return null;
        return new SurveyPlan(first.relative(across, Math.min(0, u)).relative(down, Math.min(0, v)),
            face, Math.abs(u) + 1, Math.abs(v) + 1, depth);
    }

    private static int coordinate(BlockPos position, Direction direction) {
        return position.get(direction.getAxis()) * direction.getAxisDirection().getStep();
    }

    static Direction across(Direction face) {
        return face.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    static Direction down(Direction face) {
        return face.getAxis().isVertical() ? Direction.SOUTH : Direction.DOWN;
    }

    int area() { return width * height; }
    int size() { return area() * depth; }

    int row(int index) {
        return planarIndex(index) / width;
    }

    int column(int index) {
        int planar = planarIndex(index);
        int column = planar % width;
        return (planar / width & 1) == 0 ? column : width - 1 - column;
    }

    private int planarIndex(int index) {
        int planar = index % area();
        return (index / area() & 1) == 0 ? planar : area() - 1 - planar;
    }

    BlockPos block(int index) {
        return origin.relative(across(face), column(index)).relative(down(face), row(index))
            .relative(face.getOpposite(), index / area());
    }

    Vec3 point(int layer, double x, double y, double outward) {
        Vec3 center = origin.getCenter();
        return center.add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5 + outward - layer))
            .add(Vec3.atLowerCornerOf(across(face).getNormal()).scale(x - .5))
            .add(Vec3.atLowerCornerOf(down(face).getNormal()).scale(y - .5));
    }

    Vec3 approach(int index) {
        return point(index / area(), column(index) + .5, row(index) + .5, .47);
    }

    boolean canReach(Vec3 station) {
        if (origin.getCenter().distanceToSqr(station) > REACH * REACH) return false;
        for (int layer : new int[]{0, depth - 1}) {
            for (double x : new double[]{.5, width - .5}) {
                for (double y : new double[]{.5, height - .5}) {
                    if (point(layer, x, y, 0).distanceToSqr(station) > REACH * REACH) return false;
                }
            }
        }
        return true;
    }

    boolean contains(BlockPos position) {
        var offset = position.subtract(origin);
        int x = coordinate(offset, across(face));
        int y = coordinate(offset, down(face));
        int z = coordinate(offset, face.getOpposite());
        return x >= 0 && x < width && y >= 0 && y < height && z >= 0 && z < depth;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putLong("Origin", origin.asLong());
        tag.putInt("Face", face.get3DDataValue());
        tag.putInt("Width", width);
        tag.putInt("Height", height);
        tag.putInt("Depth", depth);
        return tag;
    }

    static SurveyPlan read(CompoundTag tag) {
        int width = tag.getInt("Width"), height = tag.getInt("Height"), depth = tag.getInt("Depth");
        int face = tag.getInt("Face");
        if (!tag.contains("Origin") || width < 1 || width > LIMIT || height < 1 || height > LIMIT
            || depth < 1 || depth > LIMIT || face < 0 || face >= 6) return null;
        return new SurveyPlan(BlockPos.of(tag.getLong("Origin")), Direction.from3DDataValue(face), width, height, depth);
    }
}
