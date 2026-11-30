package pl.aridlin.gravityanchor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AnchorFields {
   private static final Map<Level, AnchorFields.Active> LEVELS = new ConcurrentHashMap<>();
   private static final AnchorFields.Snapshot EMPTY = new AnchorFields.Snapshot(List.of(), List.of());

   static void add(AnchorBolt var0) {
      LEVELS.computeIfAbsent(var0.level(), var0x -> new AnchorFields.Active()).bolts.add(var0);
      invalidate(var0.level());
   }

   static void remove(AnchorBolt var0) {
      AnchorFields.Active var1 = LEVELS.get(var0.level());
      if (var1 != null) {
         var1.bolts.remove(var0);
         if (var1.bolts.isEmpty()) {
            LEVELS.remove(var0.level(), var1);
         } else {
            var1.updated = Long.MIN_VALUE;
         }
      }
   }

   static void invalidate(Level var0) {
      AnchorFields.Active var1 = LEVELS.get(var0);
      if (var1 != null) {
         var1.updated = Long.MIN_VALUE;
      }
   }

   static Set<AnchorBolt> bolts(Level var0) {
      AnchorFields.Active var1 = LEVELS.get(var0);
      return var1 == null ? Set.of() : var1.bolts;
   }

   static AnchorFields.Snapshot snapshot(Level var0) {
      AnchorFields.Active var1 = LEVELS.get(var0);
      if (var1 == null) {
         return EMPTY;
      } else {
         long var2 = var0.getGameTime();
         if (var1.updated == var2) {
            return var1.snapshot;
         } else {
            ArrayList<AnchorFields.Dome> var4 = new ArrayList<>();
            HashMap<UUID, AnchorFields.Point[]> var5 = new HashMap<>();

            for (AnchorBolt var7 : var1.bolts) {
               if (var7.latched() && !var7.isRemoved()) {
                  AnchorFields.Point var8 = new AnchorFields.Point(var7.fieldPosition(), Vec3.atLowerCornerOf(var7.face().getNormal()));
                  if (var7.index() < 0) {
                     var4.add(new AnchorFields.Dome(var7.group(), var8));
                  } else if (var7.index() <= 2) {
                     var5.computeIfAbsent(var7.group(), var0x -> new AnchorFields.Point[3])[var7.index()] = var8;
                  }
               }
            }

            HashMap<UUID, List<AnchorFields.Point>> var9 = new HashMap<>();
            var5.forEach((var1x, var2x) -> {
               if (var2x[0] != null && var2x[1] != null) {
                  var9.put(var1x, var2x[2] == null ? List.of(var2x[0], var2x[1]) : List.of(var2x));
               }
            });
            List<AnchorFields.Link> var10 = var1.snapshot.links();
            if (!var9.equals(var1.members)) {
               var10 = var9.entrySet()
                  .stream()
                  .sorted(Entry.comparingByKey())
                  .map(
                     var0x -> {
                        List<AnchorFields.Point> var1x = var0x.getValue();
                        boolean var2x = var1x.size() == 3;
                        return new AnchorFields.Link(
                           (UUID)var0x.getKey(),
                           var2x ? curve((AnchorFields.Point)var1x.get(0), (AnchorFields.Point)var1x.get(1), (AnchorFields.Point)var1x.get(2)) : var1x,
                           var2x
                        );
                     }
                  )
                  .toList();
               var1.members = var9;
            }

            var4.sort(Comparator.comparing(AnchorFields.Dome::group));
            var1.snapshot = new AnchorFields.Snapshot(List.copyOf(var4), var10);
            var1.updated = var2;
            return var1.snapshot;
         }
      }
   }

   static List<AnchorFields.Point> curve(AnchorFields.Point var0, AnchorFields.Point var1, AnchorFields.Point var2) {
      ArrayList var3 = new ArrayList(65);
      Vec3 var4 = var2.position.subtract(var0.position).scale(0.5);
      append(var3, var0, var1, var1.position.subtract(var0.position), var4, true);
      append(var3, var1, var2, var4, var2.position.subtract(var1.position), false);
      return List.copyOf(var3);
   }

   private static void append(List<AnchorFields.Point> var0, AnchorFields.Point var1, AnchorFields.Point var2, Vec3 var3, Vec3 var4, boolean var5) {
      for (int var6 = var5 ? 0 : 1; var6 <= 32; var6++) {
         double var7 = var6 / 32.0;
         double var9 = var7 * var7;
         double var11 = var7 * var9;
         Vec3 var13 = var1.position
            .scale(2.0 * var11 - 3.0 * var9 + 1.0)
            .add(var3.scale(var11 - 2.0 * var9 + var7))
            .add(var2.position.scale(-2.0 * var11 + 3.0 * var9))
            .add(var4.scale(var11 - var9));
         var0.add(new AnchorFields.Point(var13, slerp(var1.outward, var2.outward, var7 * var7 * (3.0 - 2.0 * var7), var3)));
      }
   }

   private static Vec3 slerp(Vec3 var0, Vec3 var1, double var2, Vec3 var4) {
      double var5 = Math.clamp(var0.dot(var1), -1.0, 1.0);
      if (var5 > 0.9999) {
         return var0;
      } else {
         Vec3 var7 = var1.subtract(var0.scale(var5)).normalize();
         if (var5 < -0.9999) {
            var7 = var4.subtract(var0.scale(var4.dot(var0))).normalize();
            if (var7.lengthSqr() == 0.0) {
               var7 = var0.cross(Math.abs(var0.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0)).normalize();
            }
         }

         double var8 = Math.acos(var5) * var2;
         return var0.scale(Math.cos(var8)).add(var7.scale(Math.sin(var8))).normalize();
      }
   }

   private static AABB boundsOf(List<AnchorFields.Point> var0) {
      AABB var1 = new AABB(((AnchorFields.Point)var0.getFirst()).position, ((AnchorFields.Point)var0.getFirst()).position);

      for (AnchorFields.Point var3 : var0) {
         var1 = var1.minmax(new AABB(var3.position, var3.position));
      }

      return var1.inflate(4.5);
   }

   static AnchorFields.Sample sample(Level var0, Vec3 var1, UUID var2) {
      AnchorFields.Snapshot var3 = snapshot(var0);
      double var4 = Double.POSITIVE_INFINITY;
      AnchorFields.Sample var6 = null;

      for (AnchorFields.Dome var8 : var3.domes) {
         Vec3 var9 = var1.subtract(var8.point.position);
         double var10 = var9.length();
         boolean var12 = var8.group.equals(var2);
         double var13 = Math.min(8.0 - var10, var9.dot(var8.point.outward) + 0.065);
         if (!(var13 < (var12 ? -0.8 : 0.0))) {
            AnchorFields.Sample var15 = new AnchorFields.Sample(var8.group, var8.point.outward.reverse(), false, var13);
            if (var12) {
               return var15;
            }

            double var16 = var10 / 8.0;
            if (var16 < var4) {
               var4 = var16;
               var6 = var15;
            }
         }
      }

      for (AnchorFields.Link var19 : var3.links) {
         if (var19.complete && var19.bounds.contains(var1)) {
            boolean var20 = var19.group.equals(var2);
            TunnelBridge.Pull var21 = var19.bridge.pullAt(var1);
            if (var21 != null) {
               double var11 = Math.sqrt(var21.distanceSquared());
               double var22 = 3.5 - var11;
               if (!(var22 < (var20 ? -0.8 : 0.0))) {
                  AnchorFields.Sample var23 = new AnchorFields.Sample(var19.group, var21.down(), true, var22);
                  if (var20) {
                     return var23;
                  }

                  double var24 = var11 / 3.5;
                  if (var24 < var4) {
                     var4 = var24;
                     var6 = var23;
                  }
               }
            }
         }
      }

      return var6;
   }

   private static final class Active {
      final Set<AnchorBolt> bolts = ConcurrentHashMap.newKeySet();
      long updated = Long.MIN_VALUE;
      AnchorFields.Snapshot snapshot = AnchorFields.EMPTY;
      Map<UUID, List<AnchorFields.Point>> members = Map.of();
   }

   record Dome(UUID group, AnchorFields.Point point) {
   }

   record Link(UUID group, List<AnchorFields.Point> curve, boolean complete, AABB bounds, TunnelBridge bridge) {
      Link(UUID var1, List<AnchorFields.Point> var2, boolean var3) {
         this(var1, var2, var3, AnchorFields.boundsOf(var2), var3 ? new TunnelBridge(var2) : null);
      }
   }

   record Point(Vec3 position, Vec3 outward) {
   }

   record Sample(UUID group, Vec3 down, boolean tunnel, double edge) {
   }

   record Snapshot(List<AnchorFields.Dome> domes, List<AnchorFields.Link> links) {
   }
}
