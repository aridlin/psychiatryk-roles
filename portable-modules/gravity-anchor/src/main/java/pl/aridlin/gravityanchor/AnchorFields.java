package pl.aridlin.gravityanchor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AnchorFields {
    private static final Map<Level, Active> LEVELS = new ConcurrentHashMap<>();

    private static final Snapshot EMPTY = new Snapshot(List.of(), List.of());

    private static final class Active {
        final Set<AnchorBolt> bolts = ConcurrentHashMap.newKeySet();
        long updated = Long.MIN_VALUE;
        Snapshot snapshot = EMPTY;
        Map<UUID, List<Point>> members = Map.of();
    }

    record Point(Vec3 position, Vec3 outward) {}
    record Dome(UUID group, Point point) {}
    record Link(UUID group, List<Point> curve, boolean complete, AABB bounds, TunnelBridge bridge) {
        Link(UUID group, List<Point> curve, boolean complete) {
            this(group, curve, complete, boundsOf(curve), complete ? new TunnelBridge(curve) : null);
        }
    }
    record Snapshot(List<Dome> domes, List<Link> links) {}
    record Sample(UUID group, Vec3 down, boolean tunnel, double edge) {}


    static void add(AnchorBolt bolt) {
        LEVELS.computeIfAbsent(bolt.level(), world -> new Active()).bolts.add(bolt);
        invalidate(bolt.level());
    }
    static void remove(AnchorBolt bolt) {
        var active = LEVELS.get(bolt.level());
        if (active == null) return;
        active.bolts.remove(bolt);
        if (active.bolts.isEmpty()) LEVELS.remove(bolt.level(), active);
        else active.updated = Long.MIN_VALUE;
    }
    static void invalidate(Level level) {
        var active = LEVELS.get(level);
        if (active != null) active.updated = Long.MIN_VALUE;
    }
    static Set<AnchorBolt> bolts(Level level) {
        var active = LEVELS.get(level);
        return active == null ? Set.of() : active.bolts;
    }

    static Snapshot snapshot(Level level) {
        var active = LEVELS.get(level);
        if (active == null) return EMPTY;
        long time = level.getGameTime();
        if (active.updated == time) return active.snapshot;
        var domes = new ArrayList<Dome>();
        var groups = new HashMap<UUID, Point[]>();
        for (AnchorBolt bolt : active.bolts) {
            if (!bolt.latched() || bolt.isRemoved()) continue;
            Point point = new Point(bolt.fieldPosition(), Vec3.atLowerCornerOf(bolt.face().getNormal()));
            if (bolt.index() < 0) domes.add(new Dome(bolt.group(), point));
            else if (bolt.index() <= 2) groups.computeIfAbsent(bolt.group(), ignored -> new Point[3])[bolt.index()] = point;
        }
        var members = new HashMap<UUID, List<Point>>();
        groups.forEach((group, points) -> {
            if (points[0] != null && points[1] != null)
                members.put(group, points[2] == null ? List.of(points[0], points[1]) : List.of(points));
        });
        var links = active.snapshot.links();
        if (!members.equals(active.members)) {
            links = members.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(entry -> {
                var points = entry.getValue();
                boolean complete = points.size() == 3;
                return new Link(entry.getKey(), complete ? curve(points.get(0), points.get(1), points.get(2)) : points, complete);
            }).toList();
            active.members = members;
        }
        domes.sort(java.util.Comparator.comparing(Dome::group));
        active.snapshot = new Snapshot(List.copyOf(domes), links);
        active.updated = time;
        return active.snapshot;
    }

    static List<Point> curve(Point a, Point b, Point c) {
        List<Point> curve = new ArrayList<>(65);
        Vec3 tangent = c.position.subtract(a.position).scale(.5);
        append(curve, a, b, b.position.subtract(a.position), tangent, true);
        append(curve, b, c, tangent, c.position.subtract(b.position), false);
        return List.copyOf(curve);
    }

    private static void append(List<Point> out, Point a, Point b, Vec3 aTangent, Vec3 bTangent, boolean includeStart) {
        for (int step = includeStart ? 0 : 1; step <= 32; step++) {
            double t = step / 32.0;
            double t2 = t * t, t3 = t * t2;
            Vec3 pos = a.position.scale(2 * t3 - 3 * t2 + 1)
                .add(aTangent.scale(t3 - 2 * t2 + t))
                .add(b.position.scale(-2 * t3 + 3 * t2))
                .add(bTangent.scale(t3 - t2));
            out.add(new Point(pos, slerp(a.outward, b.outward, t * t * (3 - 2 * t), aTangent)));
        }
    }

    private static Vec3 slerp(Vec3 a, Vec3 b, double t, Vec3 tangent) {
        double dot = Math.clamp(a.dot(b), -1, 1);
        if (dot > .9999) return a;
        Vec3 perpendicular = b.subtract(a.scale(dot)).normalize();
        if (dot < -.9999) {
            perpendicular = tangent.subtract(a.scale(tangent.dot(a))).normalize();
            if (perpendicular.lengthSqr() == 0) {
                perpendicular = a.cross(Math.abs(a.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
            }
        }
        double angle = Math.acos(dot) * t;
        return a.scale(Math.cos(angle)).add(perpendicular.scale(Math.sin(angle))).normalize();
    }

    private static AABB boundsOf(List<Point> points) {
        AABB bounds = new AABB(points.getFirst().position, points.getFirst().position);
        for (Point point : points) bounds = bounds.minmax(new AABB(point.position, point.position));
        return bounds.inflate(GravityAnchor.TUNNEL_RADIUS + 1);
    }

    static Sample sample(Level level, Vec3 position, UUID retained) {
        Snapshot snapshot = snapshot(level);
        double closest = Double.POSITIVE_INFINITY;
        Sample best = null;
        for (Dome dome : snapshot.domes) {
            Vec3 offset = position.subtract(dome.point.position);
            double distance = offset.length();
            boolean keep = dome.group.equals(retained);
            double edge = Math.min(GravityAnchor.RADIUS - distance, offset.dot(dome.point.outward) + .065);
            if (edge < (keep ? -.8 : 0)) continue;
            var sample = new Sample(dome.group, dome.point.outward.reverse(), false, edge);
            if (keep) return sample;
            double score = distance / GravityAnchor.RADIUS;
            if (score < closest) {
                closest = score;
                best = sample;
            }
        }
        for (Link tunnel : snapshot.links) {
            if (!tunnel.complete || !tunnel.bounds.contains(position)) continue;
            boolean keep = tunnel.group.equals(retained);
            List<Point> points = tunnel.curve;
            double distanceSquared = Double.POSITIVE_INFINITY;
            Vec3 down = null;
            for (int i = 1; i < points.size(); i++) {
                Point a = points.get(i - 1), b = points.get(i);
                Vec3 segment = b.position.subtract(a.position);
                double lengthSquared = segment.lengthSqr();
                if (lengthSquared < 1e-9) continue;
                double t = Math.clamp(position.subtract(a.position).dot(segment) / lengthSquared, 0, 1);
                Vec3 towardFloor = a.position.add(segment.scale(t)).subtract(position);
                double distance = towardFloor.lengthSqr();
                if (distance < distanceSquared) {
                    distanceSquared = distance;
                    Vec3 outward = a.outward.lerp(b.outward, t).normalize();
                    Vec3 tangentA = b.position.subtract(points.get(Math.max(0, i - 2)).position).normalize();
                    Vec3 tangentB = points.get(Math.min(points.size() - 1, i + 1)).position.subtract(a.position).normalize();
                    Vec3 tangent = tangentA.lerp(tangentB, t).normalize();
                    double slope = tangent.dot(outward);
                    // Follow the deck's pitch while keeping the anchor's pull on steep sections.
                    Vec3 floorUp = outward.subtract(tangent.scale(slope * (1 - slope * slope) * .65)).normalize();
                    Vec3 side = tangent.cross(floorUp).normalize();
                    double bank = Math.clamp(towardFloor.dot(side) * .095, -.28, .28);
                    down = floorUp.reverse().add(side.scale(bank)).normalize();
                }
            }
            double distance = Math.sqrt(distanceSquared);
            double edge = GravityAnchor.TUNNEL_RADIUS - distance;
            if (down == null || edge < (keep ? -.8 : 0)) continue;
            var sample = new Sample(tunnel.group, down, true, edge);
            if (keep) return sample;
            double score = distance / GravityAnchor.TUNNEL_RADIUS;
            if (score < closest) {
                closest = score;
                best = sample;
            }
        }
        return best;
    }
}
