package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

final class RivetDrive {
    static final int FULL_DEPTH = 30;
    private static final int VISIBLE_EMBEDDED = 24, VISIBLE_PENDING = 48;
    private static final String KEY = "PsychiatrykRivetDrive";

    private RivetDrive() {}

    record Mark(Vec3 point, Vec3 outward, int depth, int count) {
        boolean embedded() {
            return depth >= FULL_DEPTH;
        }

        Vec3 worldPoint(Vec3 origin, float yaw) {
            return origin.add(point.yRot(-yaw * Mth.DEG_TO_RAD));
        }

        Vec3 worldNormal(float yaw) {
            return outward.yRot(-yaw * Mth.DEG_TO_RAD);
        }
    }

    record Stroke(List<Mark> advanced, List<Mark> completed, int finishingCount) {}

    static List<Mark> read(Entity target) {
        var data = target.getPersistentData();
        return data.contains(KEY) ? decode(data.getList(KEY,10)) : List.of();
    }

    static Mark plant(LivingEntity target, Vec3 contact, Vec3 aim) {
        float yaw = target.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 outward = new Vec3(-aim.x,0,-aim.z).normalize();
        if (outward.lengthSqr() < .1) outward = Vec3.directionFromRotation(0,target.yBodyRot).scale(-1);
        return new Mark(contact.subtract(target.position()).yRot(yaw),outward.yRot(yaw),1,1);
    }

    static List<Mark> add(List<Mark> marks, Mark planted) {
        var result = new ArrayList<>(marks);
        for (int i=0;i<result.size();i++) {
            Mark existing = result.get(i);
            if (existing.depth()==1 && existing.point().distanceToSqr(planted.point())<.006
                && existing.outward().dot(planted.outward())>.9) {
                result.set(i,new Mark(existing.point(),existing.outward(),1,existing.count()+1));
                return result;
            }
        }
        result.add(planted);
        return result;
    }

    static Stroke advance(List<Mark> marks) {
        var advanced = new ArrayList<Mark>(marks.size());
        var completed = new ArrayList<Mark>();
        int count = 0;
        for (Mark mark : marks) {
            if (mark.embedded()) {
                advanced.add(mark);
                continue;
            }
            Mark next = new Mark(mark.point(),mark.outward(),mark.depth()+1,mark.count());
            if (next.embedded()) {
                completed.add(next);
                count += next.count();
            } else {
                advanced.add(next);
            }
        }
        return new Stroke(advanced,completed,count);
    }

    static void embed(List<Mark> marks, Mark finished) {
        int embedded = 0;
        int oldest = -1;
        for (int i=0;i<marks.size();i++) {
            Mark other = marks.get(i);
            if (!other.embedded()) continue;
            if (oldest < 0) oldest = i;
            embedded++;
            if (other.point().distanceToSqr(finished.point()) < .006) return;
        }
        if (embedded >= VISIBLE_EMBEDDED) marks.remove(oldest);
        marks.add(new Mark(finished.point(),finished.outward(),FULL_DEPTH,1));
    }

    static void save(LivingEntity target, List<Mark> marks) {
        if (marks.isEmpty()) target.getPersistentData().remove(KEY);
        else target.getPersistentData().put(KEY,encode(marks));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target,packet(target,marks));
    }

    static HammerNet.DrivenRivets packet(Entity target) {
        return packet(target,read(target));
    }

    private static HammerNet.DrivenRivets packet(Entity target, List<Mark> marks) {
        // Several rivets in one spot share a single mark plus a count. Bound the cosmetic packet only.
        var visible = new ArrayList<Mark>();
        marks.stream().filter(mark -> !mark.embedded()).limit(VISIBLE_PENDING).forEach(visible::add);
        marks.stream().filter(Mark::embedded).limit(VISIBLE_EMBEDDED).forEach(visible::add);
        var tag = new CompoundTag();
        tag.put("Marks",encode(visible));
        return new HammerNet.DrivenRivets(target.getId(),tag);
    }

    static List<Mark> decode(ListTag list) {
        var marks = new ArrayList<Mark>(list.size());
        for (int i=0;i<list.size();i++) {
            var item = list.getCompound(i);
            var p = new Vec3(item.getDouble("X"),item.getDouble("Y"),item.getDouble("Z"));
            var n = new Vec3(item.getDouble("NX"),0,item.getDouble("NZ")).normalize();
            int depth = Mth.clamp(item.getInt("Depth"),1,FULL_DEPTH);
            int count = Math.max(1,item.getInt("Count"));
            if (n.lengthSqr() > .1) marks.add(new Mark(p,n,depth,count));
        }
        return marks;
    }

    private static ListTag encode(List<Mark> marks) {
        var list = new ListTag();
        for (Mark mark : marks) {
            var item = new CompoundTag();
            item.putDouble("X",mark.point().x);
            item.putDouble("Y",mark.point().y);
            item.putDouble("Z",mark.point().z);
            item.putDouble("NX",mark.outward().x);
            item.putDouble("NZ",mark.outward().z);
            item.putInt("Depth",mark.depth());
            item.putInt("Count",mark.count());
            list.add(item);
        }
        return list;
    }
}
