package pl.aridlin.bass;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

final class BassBlast {
    static final int TRAVEL_TICKS = 12;
    private static final int MAX_PENDING = 128;
    private static final ArrayList<Wave> WAVES = new ArrayList<>();
    private static final ArrayList<MountedCharge> CHARGES = new ArrayList<>();
    private record MountedCharge(ServerLevel level, ServerPlayer owner, Entity scooter,
                                 SoundSample.Captured sample, ItemStack refund, Vec3 origin, long due) {}

    private enum Shape {
        THUMP(6, 1.75, 7, 1, 0), BURST(5.4, 1.6, 5, 3, 4), ROLL(8.5, 1.24, 6, 2, 7);

        final double reach;
        final float width, damage;
        final int count, spacing;

        Shape(double reach, double width, float damage, int count, int spacing) {
            this.reach = reach;
            this.width = (float)width;
            this.damage = damage;
            this.count = count;
            this.spacing = spacing;
        }

        static Shape forSound(SoundSample.Captured sample) {
            String path = sample.id().getPath();
            if (path.contains("horn") || path.contains("thunder") || path.contains("roar")) return ROLL;
            if (path.contains("chicken") || path.contains("step") || path.contains("parrot")) return BURST;
            return THUMP;
        }
    }

    private record Shot(ServerLevel level, ServerPlayer actor, Vec3 origin, Vec3 heading,
                        SoundSample.Captured sample, Shape shape, int scooter, Set<UUID> hit) {}

    private static final class Wave {
        final Shot shot;
        final long due;
        final boolean audio;
        boolean announced;
        double previous = -.2;

        Wave(Shot shot, long due, boolean audio) {
            this.shot = shot;
            this.due = due;
            this.audio = audio;
        }
    }

    static double progress(double age) {
        return 1 - Math.pow(1 - Math.clamp(age,0,1),1.6);
    }

    static double radius(double progress, float width) {
        return .29 + width * Math.clamp(progress,0,1);
    }

    static boolean armMounted(ServerPlayer owner, Entity scooter, SoundSample.Captured sample, ItemStack refund) {
        if (CHARGES.size() >= MAX_PENDING) return false;
        ServerLevel level = owner.serverLevel();
        Vec3 pos = scooter.position();
        CHARGES.add(new MountedCharge(level,owner,scooter,sample,refund,pos,level.getGameTime() + BoomboxEntity.WINDUP));
        PacketDistributor.sendToPlayersNear(level,null,pos.x,pos.y,pos.z,32,
            new BassNet.Motion(BassNet.Motion.ARM,scooter.getId(),pos,pos,BoomboxEntity.WINDUP));
        return true;
    }

    static boolean fire(ServerLevel level,ServerPlayer owner,Vec3 origin,Vec3 heading,SoundSample.Captured sample,int scooter) {
        if (WAVES.size() >= MAX_PENDING) return false;
        Shape shape = Shape.forSound(sample);
        long now = level.getGameTime();
        Shot shot = new Shot(level,owner,origin,heading,sample,shape,scooter,new HashSet<>());
        for (int i=0;i<shape.count && WAVES.size()<MAX_PENDING;i++) {
            WAVES.add(new Wave(shot,now + i*shape.spacing,i==0));
        }
        return true;
    }

    static void tick(ServerTickEvent.Post event) {
        dischargeMounts(event);
        var iterator = WAVES.iterator();
        while (iterator.hasNext()) {
            Wave wave = iterator.next();
            Shot shot = wave.shot;
            if (shot.level.getServer() != event.getServer() || shot.actor.isRemoved()) {
                iterator.remove();
                continue;
            }

            long age = shot.level.getGameTime() - wave.due;
            if (age < 0) continue;
            if (!wave.announced) {
                wave.announced = true;
                announce(wave);
            }
            if (age % 2 == 0 || age >= TRAVEL_TICKS) {
                double reached = progress(age/(double)TRAVEL_TICKS) * shot.shape.reach;
                sweep(wave,reached);
                wave.previous = reached;
            }
            if (age >= TRAVEL_TICKS) iterator.remove();
        }
    }

    private static void dischargeMounts(ServerTickEvent.Post event) {
        var iterator = CHARGES.iterator();
        while (iterator.hasNext()) {
            var charge = iterator.next();
            if (charge.level.getServer() != event.getServer()) {
                iterator.remove();
                continue;
            }
            if (charge.level.getGameTime() < charge.due) continue;
            iterator.remove();
            if (charge.scooter.isRemoved() || !charge.owner.isAlive() || charge.owner.isRemoved()
                || charge.scooter.level() != charge.level || charge.owner.level() != charge.level
                || !BoomboxUpgrade.mounted(charge.scooter)) {
                refund(charge);
                continue;
            }
            Vec3 heading = Vec3.directionFromRotation(0,charge.scooter.getYRot());
            Vec3 origin = charge.scooter.position().add(0,.70,0).add(heading.scale(.94));
            if (!fire(charge.level,charge.owner,origin,heading,charge.sample,charge.scooter.getId())) refund(charge);
        }
    }

    private static void refund(MountedCharge charge) {
        if (charge.refund.isEmpty()) return;
        if (!charge.owner.isRemoved() && charge.owner.isAlive()) {
            if (!charge.owner.addItem(charge.refund)) charge.owner.drop(charge.refund,false);
        } else {
            var p = charge.origin;
            charge.level.addFreshEntity(new ItemEntity(charge.level,p.x,p.y+.3,p.z,charge.refund));
        }
    }

    private static void announce(Wave wave) {
        Shot shot = wave.shot;
        Vec3 p = shot.origin;
        PacketDistributor.sendToPlayersNear(shot.level,null,p.x,p.y,p.z,32,
            new BassNet.Shot(p,shot.heading,shot.sample.id(),shot.sample.pitch(),
                (float)shot.shape.reach,shot.shape.width,wave.audio,shot.scooter));
    }

    private static void sweep(Wave wave,double reached) {
        Shot shot = wave.shot;
        var reach = shot.shape.reach;
        var area = new AABB(shot.origin.add(shot.heading.scale(wave.previous)),
                            shot.origin.add(shot.heading.scale(reached))).inflate(2.45);
        for (LivingEntity target : shot.level.getEntitiesOfClass(LivingEntity.class,area,LivingEntity::isAlive)) {
            if (target == shot.actor || target == shot.actor.getVehicle() || target.isSpectator()
                || shot.hit.contains(target.getUUID())
                || (target instanceof ServerPlayer player && !shot.actor.canHarmPlayer(player))) continue;
            Vec3 contact = target.getBoundingBox().getCenter();
            Vec3 delta = contact.subtract(shot.origin);
            double along = delta.dot(shot.heading);
            if (along < Math.max(-.08,wave.previous-.23) || along > reached+.16) continue;
            Vec3 lateral = delta.subtract(shot.heading.scale(along));
            double width = radius(along/reach,shot.shape.width) + Math.min(.33,target.getBbWidth()*.37);
            if (lateral.horizontalDistanceSqr() + lateral.y*lateral.y/.5625 > width*width) continue;
            var obstruction = shot.level.clip(new ClipContext(shot.origin,contact,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,shot.actor));
            if (obstruction.getType() != HitResult.Type.MISS) continue;
            float damage = shot.shape.damage * (1 - .48f * (float)Math.clamp(along/reach,0,1));
            if (target.hurt(shot.level.damageSources().playerAttack(shot.actor),damage)) {
                shot.hit.add(target.getUUID());
                target.knockback(.65,-shot.heading.x,-shot.heading.z);
            }
        }
    }

    static void stopping(ServerStoppingEvent event) {
        for (var charge : CHARGES) {
            if (charge.level.getServer() == event.getServer()) refund(charge);
        }
        CHARGES.clear();
    }

    static void stop(ServerStoppedEvent event) {
        WAVES.clear();
        CHARGES.clear();
    }
}
