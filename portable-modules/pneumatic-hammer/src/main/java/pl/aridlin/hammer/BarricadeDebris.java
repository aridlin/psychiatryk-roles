package pl.aridlin.hammer;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class BarricadeDebris extends Entity {
    static final double PIVOT_ABOVE_BASE = .125;
    private static final int LIFETIME = 20 * 12;
    private static final EntityDataAccessor<Integer> FACING = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> WINDOW = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> LAUNCHED_AT = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> REST_AT = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> PITCH_SPIN = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> YAW_SPIN = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> ROLL_SPIN = SynchedEntityData.defineId(BarricadeDebris.class, EntityDataSerializers.FLOAT);

    private Vec3 clientTarget;
    private int lerpSteps;
    private int bounces;

    BarricadeDebris(EntityType<? extends BarricadeDebris> type, Level level) {
        super(type, level);
    }

    void launch(Vec3 foot, Direction direction, boolean window, Vec3 hit, Vec3 velocity) {
        getEntityData().set(FACING, direction.get2DDataValue());
        getEntityData().set(WINDOW, window);
        getEntityData().set(LAUNCHED_AT, level().getGameTime());
        setPos(foot.add(0, midHeight() - PIVOT_ABOVE_BASE, 0));

        Vec3 lever = hit.subtract(foot);
        Vec3 normal = Vec3.ZERO.relative(direction, 1);
        Vec3 lateral = Vec3.ZERO.relative(direction.getClockWise(), 1);
        float edgeHit = (float)lever.dot(lateral);
        float sign = velocity.dot(normal) >= 0 ? -1 : 1;
        float offset = (float)(lever.y - midHeight());
        getEntityData().set(PITCH_SPIN, sign * (15 + offset * 11));
        getEntityData().set(YAW_SPIN, 6 + 23 * edgeHit);
        getEntityData().set(ROLL_SPIN, (3 + 16 * edgeHit) * sign);
        setDeltaMovement(velocity);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(FACING, Direction.SOUTH.get2DDataValue()).define(WINDOW, false)
            .define(LAUNCHED_AT, 0L).define(REST_AT, -1L)
            .define(PITCH_SPIN, -15F).define(YAW_SPIN, 6F).define(ROLL_SPIN, 3F);
    }

    Direction facing() { return Direction.from2DDataValue(getEntityData().get(FACING)); }
    boolean hasWindow() { return getEntityData().get(WINDOW); }
    double midHeight() { return (hasWindow() ? PocketBarricade.WINDOW_TOP : PocketBarricade.HEIGHT) * .5; }
    float tumblePitch() { return getEntityData().get(PITCH_SPIN); }
    float tumbleYaw() { return getEntityData().get(YAW_SPIN); }
    float tumbleRoll() { return getEntityData().get(ROLL_SPIN); }

    float spinTime(float partial) {
        long launched = getEntityData().get(LAUNCHED_AT);
        long rest = getEntityData().get(REST_AT);
        return Math.max(0, rest < 0 ? level().getGameTime() - launched + partial : rest - launched);
    }

    float restAge(float partial) {
        long rest = getEntityData().get(REST_AT);
        return rest < 0 ? 0 : Math.max(0, level().getGameTime() - rest + partial);
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        clientTarget = new Vec3(x, y, z);
        lerpSteps = Math.max(1, steps);
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (lerpSteps > 0) setPos(position().lerp(clientTarget, 1.0 / lerpSteps--));
            return;
        }
        if (tickCount >= LIFETIME) {
            discard();
            return;
        }
        if (getEntityData().get(REST_AT) >= 0) return;

        Vec3 falling = getDeltaMovement().add(0, -.087, 0);
        Vec3 before = position();
        move(MoverType.SELF, falling);
        Vec3 actual = position().subtract(before);

        boolean floor = verticalCollision && falling.y < 0;
        if (floor && bounces >= 2 && falling.horizontalDistance() < .24) {
            setDeltaMovement(Vec3.ZERO);
            getEntityData().set(REST_AT, level().getGameTime());
            HammerMod.sound(level(), position(), SoundEvents.IRON_TRAPDOOR_CLOSE, .48F, .77F);
            return;
        }
        if (floor) {
            bounces++;
            if (falling.y < -.12) {
                HammerMod.sound(level(), position(), SoundEvents.ANVIL_LAND,
                    (float)Math.min(.74, .36 + .24 * -falling.y), .79F + bounces * .11F);
            }
        } else if (horizontalCollision && falling.horizontalDistance() > .36) {
            HammerMod.sound(level(), position(), SoundEvents.IRON_GOLEM_DAMAGE, .50F, 1.1F);
        }

        double drag = floor ? .54 : .965;
        setDeltaMovement(
            bounceAxis(falling.x, actual.x) * drag,
            verticalCollision ? falling.y * (floor ? -.32 : -.25) : falling.y * .98,
            bounceAxis(falling.z, actual.z) * drag);
    }

    private static double bounceAxis(double velocity, double moved) {
        return Math.abs(velocity - moved) > 1e-5 ? velocity * -.42 : velocity;
    }

    @Override public boolean isPushable() { return false; }
    @Override public boolean isAttackable() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag data) {}
    @Override protected void addAdditionalSaveData(CompoundTag data) {}
}
