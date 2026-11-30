package pl.aridlin.evidence;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ForkFields {
    private static final double R = ForkItem.RADIUS;
    private static final Map<Level, Map<UUID, Field>> FIELDS = new WeakHashMap<>();
    record Field(UUID id, Vec3 center, Anchor anchor, int victim, boolean dome, long start, long end) {}
    record Anchor(Vec3 contact, Vec3 outward, Vec3 offset, float impactYaw) {}

    record Packet(UUID id, Vec3 center, Anchor anchor, int left, int flags, int victim) implements CustomPacketPayload {
        static final Type<Packet> TYPE = new Type<>(EvidenceCamera.id("fork_field"));
        static final StreamCodec<RegistryFriendlyByteBuf, Vec3> POSITION = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
        private static final StreamCodec<RegistryFriendlyByteBuf, Anchor> ANCHOR = StreamCodec.composite(
            POSITION, Anchor::contact, POSITION, Anchor::outward,
            POSITION, Anchor::offset, ByteBufCodecs.FLOAT, Anchor::impactYaw, Anchor::new);
        static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Packet::id, POSITION, Packet::center, ANCHOR, Packet::anchor,
            ByteBufCodecs.VAR_INT, Packet::left, ByteBufCodecs.VAR_INT, Packet::flags, ByteBufCodecs.VAR_INT, Packet::victim, Packet::new);
        @Override public Type<Packet> type() { return TYPE; }
    }

    static void open(ServerLevel world, UUID id, LivingEntity target, Vec3 center, Vec3 contact, Vec3 outward, boolean dome) {
        long now = world.getGameTime();
        Anchor anchor = target == null ? new Anchor(contact, outward, Vec3.ZERO, 0)
            : new Anchor(contact, outward, contact.subtract(target.position()), target.yBodyRot);
        Field field = new Field(id, center, anchor, target == null ? -1 : target.getId(), dome, now, now + ForkItem.DURATION);
        store(world,field);
        broadcast(world,field,true);
    }

    private static synchronized void store(Level world, Field field) {
        FIELDS.computeIfAbsent(world, ignored -> new HashMap<>()).put(field.id,field);
    }

    static synchronized Collection<Field> active(Level world) {
        var fields=FIELDS.get(world);
        if (fields==null) return java.util.List.of();
        long tick=world.getGameTime();
        fields.values().removeIf(field -> field.end<=tick);
        return java.util.List.copyOf(fields.values());
    }

    static void receive(Level world, Packet msg) {
        if (msg.left <= 0) {
            remove(world, msg.id);
            return;
        }
        long now=world.getGameTime();
        store(world,new Field(msg.id,msg.center,msg.anchor,msg.victim,(msg.flags&1)!=0,now-ForkItem.DURATION+msg.left,now+msg.left));
    }

    private static synchronized Field remove(Level world, UUID id) {
        var fields = FIELDS.get(world);
        return fields == null ? null : fields.remove(id);
    }

    static void close(ServerLevel world, UUID id) {
        Field field = remove(world, id);
        if (field != null) {
            PacketDistributor.sendToPlayersInDimension(world, new Packet(id, field.center, field.anchor, 0, 0, -1));
        }
    }

    private static void broadcast(ServerLevel world,Field field,boolean first) {
        int flags=(field.dome?1:0)|(first&&field.victim>=0?2:0);
        PacketDistributor.sendToPlayersNear(world,null,field.center.x,field.center.y,field.center.z,48,
            new Packet(field.id,field.center,field.anchor,(int)(field.end-world.getGameTime()),flags,field.victim));
    }

    static void tick(ServerTickEvent.Post event) {
        ForkReturns.get(event.getServer()).deliver(event.getServer());
        for (ServerLevel world : event.getServer().getAllLevels()) {
            if (world.getGameTime()%20==0)
                for(Field field:active(world)) broadcast(world,field,false);
        }
    }

    public static Vec3 constrain(Entity actor, Vec3 from, Vec3 to) {
        return constrain(actor, from, to, false);
    }

    public static Vec3 constrainMove(Entity actor, Vec3 from, Vec3 to) {
        return constrain(actor, from, to, !actor.noPhysics && !actor.isSpectator());
    }

    public static boolean supportsActor(Entity actor) {
        Vec3 feet = actor.position();
        Vec3 below = feet.add(0, -.55, 0);
        // The server's flight check looks for blocks, so it needs to account for our virtual floor and shell.
        return !actor.noPhysics && !actor.isSpectator() && constrain(actor, feet, below).y > below.y + 1e-4;
    }

    private static Vec3 constrain(Entity actor, Vec3 from, Vec3 to, boolean collideWithFloor) {
        if (from.distanceToSqr(to)<1e-10 || actor.isRemoved() || !actor.isAddedToLevel()) return to;
        for(Field field:active(actor.level())){
            if(from.distanceToSqr(field.center)>(R+from.distanceTo(to)+2)*(R+from.distanceTo(to)+2)) continue;
            if(!field.dome){
                to=CaptureSessions.limitActorToShell(actor,field.center,R,false,null,from,to);
                continue;
            }
            Vec3 relative=from.subtract(field.center);
            boolean above = from.y>=field.center.y-1e-4;
            boolean inside = above && relative.lengthSqr() <= R*R;
            if(above && (inside || to.y>=field.center.y)){
                to=CaptureSessions.limitToShell(field.center,R+(inside?-.045:.045),inside,from,to);
            }
            boolean crossesFloor = above != (to.y>=field.center.y);
            if(!crossesFloor)continue;
            double t=(field.center.y-from.y)/(to.y-from.y);
            Vec3 cross=from.lerp(to,Math.clamp(t,0,1)).subtract(field.center);
            if(cross.horizontalDistanceSqr()<=R*R) {
                // Let the normal collision solver establish onGround for a downward landing.
                if (above && collideWithFloor && relative.horizontalDistanceSqr() < R * R) continue;
                to=new Vec3(to.x,field.center.y+(above?0:-.0005),to.z);
            }
        }
        return to;
    }

    public static java.util.List<VoxelShape> floors(Level world, Entity actor, AABB query) {
        if(actor==null||actor.isSpectator())return java.util.List.of();
        var shapes=new java.util.ArrayList<VoxelShape>();
        for(Field field:active(world)) {
            Vec3 floor=field.center;
            double x=actor.getX()-floor.x,z=actor.getZ()-floor.z;
            if(!field.dome||x*x+z*z>R*R||query.minY>floor.y||query.maxY<floor.y-.032)continue;
            double width=Math.sqrt(Math.max(0,R*R-z*z));
            double depth=Math.sqrt(Math.max(0,R*R-x*x));
            double x0=Math.max(query.minX,floor.x-width),x1=Math.min(query.maxX,floor.x+width);
            double z0=Math.max(query.minZ,floor.z-depth),z1=Math.min(query.maxZ,floor.z+depth);
            if(x1>x0&&z1>z0)shapes.add(Shapes.box(x0,floor.y-.032,z0,x1,floor.y,z1));
        }
        return shapes;
    }
}
