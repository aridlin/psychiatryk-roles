package pl.aridlin.kukirin;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
@EventBusSubscriber(modid="goplanska_kukirin")
public final class ScooterEnchants {
 public static final String BOUND="GoplanskaBoundScooter",OWNER="GoplanskaScooterOwner";
 public static int level(Scooter scooter,String enchant){return scooter.cachedEnchantLevel(enchant);}

 public static boolean bound(ItemStack stack){var data=stack.get(DataComponents.CUSTOM_DATA);return data!=null&&data.getUnsafe().getBoolean(BOUND);}
 public static java.util.UUID owner(ItemStack stack){var data=stack.get(DataComponents.CUSTOM_DATA);if(data==null)return null;var tag=data.getUnsafe();return tag.hasUUID(OWNER)?tag.getUUID(OWNER):null;}
 public static void bind(ItemStack stack,ServerPlayer p){if(bound(stack)&&owner(stack)==null)CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putUUID(OWNER,p.getUUID()));}
 public static boolean owned(Scooter s,ServerPlayer p){return p.getUUID().equals(owner(s.getItemBySlot(EquipmentSlot.FEET)));}
 private record Recall(ScooterIndex.Entry entry, long expires, ResourceKey<Level> dimension,
                       ScooterRecallSpot spot) {}
 private static final Map<UUID, Recall> recalls = new HashMap<>();

 @SubscribeEvent
 public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
  recalls.remove(e.getEntity().getUUID());
  landings.remove(e.getEntity().getUUID());
 }

 private static boolean eligibleDrop(ItemEntity item, ServerPlayer player) {
  if (!item.getItem().is(Kukirin.ITEM.get()) || !player.getUUID().equals(owner(item.getItem()))) return false;
  var key = ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.withDefaultNamespace("loyalty"));
  return item.getItem().getEnchantmentLevel(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key)) > 0;
 }

 private static ItemStack recallItem(Entity entity, ServerPlayer player) {
  if (entity instanceof ItemEntity item && eligibleDrop(item, player)) return item.getItem();
  if (entity instanceof Scooter scooter && owned(scooter, player) && level(scooter, "loyalty") > 0
      && !scooter.isVehicle()) return scooter.getItemBySlot(EquipmentSlot.FEET);
  return ItemStack.EMPTY;
 }

 private static boolean deliver(Entity source, ServerPlayer player, ScooterRecallSpot spot) {
  var item = recallItem(source, player);
  if (item.isEmpty()) return false;
  if (spot != null) {
   var world = player.serverLevel();
   if (!validSpot(player, spot)) {
    recallMessage(player, "blocked");
    return false;
   }
   Scooter scooter = Kukirin.SCOOTER.get().create(world);
   if (scooter == null) return false;
   var pos = spot.position();
   scooter.moveTo(pos.x, pos.y, pos.z, spot.yaw(), 0);
   scooter.setItemSlot(EquipmentSlot.FEET, item.copyWithCount(1));
   if (!world.noCollision(scooter) || !world.addFreshEntity(scooter)) {
    recallMessage(player, "blocked");
    return false;
   }
   ScooterIndex.get(player.getServer()).track(scooter);
   if (player.connection.hasChannel(ScooterRecallArrival.TYPE)) {
    PacketDistributor.sendToPlayer(player, new ScooterRecallArrival(spot));
   }
  } else {
   var copy = item.copy();
   if (!player.getInventory().add(copy)) {
    if (source instanceof ItemEntity dropped) dropped.setItem(copy);
    player.displayClientMessage(Component.literal("Make room in your inventory first."), false);
    return false;
   }
   player.displayClientMessage(Component.literal(source instanceof ItemEntity
       ? "Scooter item recalled." : "Scooter recalled."), false);
  }
  ScooterIndex.get(player.getServer()).remove(source.getUUID());
  source.discard();
  return true;
 }

 private static boolean validSpot(ServerPlayer player, ScooterRecallSpot spot) {
  return player.isAlive() && !player.isSpectator() && !player.isPassenger()
      && player.getEyePosition().distanceToSqr(spot.position()) <= Math.pow(ScooterRecallSpot.REACH + .1, 2)
      && spot.available(player.level(), player);
 }

 private static void recallMessage(ServerPlayer player, String status) {
  player.displayClientMessage(Component.translatable("scooter.recall." + status), true);
 }

 private static ServerLevel sourceLevel(ServerPlayer player, ScooterIndex.Entry entry) {
  return player.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(entry.dimension())));
 }

 private static void retryRecall(ServerPlayer player) {
  var request = recalls.get(player.getUUID());
  if (request == null) return;
  if (request.spot() != null && (!player.level().dimension().equals(request.dimension())
      || !validSpot(player, request.spot()))) {
   recalls.remove(player.getUUID());
   recallMessage(player, "blocked");
   return;
  }
  var world = sourceLevel(player, request.entry());
  var entity = world == null ? null : world.getEntity(request.entry().id());
  if (entity != null) {
   recalls.remove(player.getUUID());
   if (recallItem(entity, player).isEmpty()) recallMessage(player, "unavailable");
   else deliver(entity, player, request.spot());
  } else if (player.getServer().getTickCount() > request.expires()) {
   recalls.remove(player.getUUID());
   recallMessage(player, "unavailable");
  }
 }

 private static int recall(ServerPlayer player, boolean aimed) {
  if (recalls.containsKey(player.getUUID())) {
   recallMessage(player, "calling");
   return 0;
  }
  ScooterRecallSpot spot = aimed ? ScooterRecallSpot.aim(player) : null;
  if (aimed && (spot == null || !validSpot(player, spot))) {
   recallMessage(player, "blocked");
   return 0;
  }
  Scooter found = null;
  double nearest = Double.MAX_VALUE;
  for (var world : player.getServer().getAllLevels()) {
   for (var entity : world.getAllEntities()) {
    if (entity instanceof ItemEntity item && eligibleDrop(item, player)) {
     return deliver(item, player, spot) ? 1 : 0;
    }
    if (entity instanceof Scooter scooter && !recallItem(scooter, player).isEmpty()) {
     double distance = world == player.level() ? scooter.distanceToSqr(player) : Double.MAX_VALUE / 2;
     if (distance < nearest) {
      nearest = distance;
      found = scooter;
     }
    }
   }
  }
  if (found != null) return deliver(found, player, spot) ? 1 : 0;

  for (var entry : ScooterIndex.get(player.getServer()).entries.values()) {
   if (!entry.owner().equals(player.getUUID()) || !entry.loyalty()) continue;
   var world = sourceLevel(player, entry);
   if (world == null) continue;
   // An already-loaded entry may point at an occupied scooter or a stale record.
   if (world.getEntity(entry.id()) != null || world.areEntitiesLoaded(new ChunkPos(entry.pos()).toLong())) continue;
   world.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(entry.pos()), 3, entry.pos());
   recalls.put(player.getUUID(), new Recall(entry, player.getServer().getTickCount() + 100,
       player.level().dimension(), spot));
   recallMessage(player, "calling");
   return 1;
  }
  recallMessage(player, "unavailable");
  return 0;
 }
 private record Landing(long until,int feather){}
 private static final java.util.Map<java.util.UUID,Landing> landings=new java.util.HashMap<>();
 @SubscribeEvent public static void fall(net.neoforged.neoforge.event.entity.living.LivingFallEvent e){if(!(e.getEntity() instanceof ServerPlayer p))return;var l=landings.get(p.getUUID());if(l!=null&&p.level().getGameTime()<=l.until())e.setDamageMultiplier(e.getDamageMultiplier()*Math.max(.2f,1-.2f*l.feather()));}
 // Pickup and dismantling discard the entity; chunk unload must keep its recall record.
 @SubscribeEvent public static void removed(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e){
  if(!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel world))return;
  var entity=e.getEntity();if(!(entity instanceof Scooter)&&!(entity instanceof net.minecraft.world.entity.item.ItemEntity))return;
  var reason=entity.getRemovalReason();if(reason==null)return;
  var index=ScooterIndex.get(world.getServer());
  if(reason.shouldDestroy())index.remove(entity.getUUID());
  else if(entity instanceof Scooter s)index.track(s);
  else if(entity instanceof net.minecraft.world.entity.item.ItemEntity item&&item.getItem().is(Kukirin.ITEM.get()))index.track(item);
 }
 @SubscribeEvent public static void protectDrop(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre e){if(!(e.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item)||item.level().isClientSide||!item.getItem().is(Kukirin.ITEM.get())||!bound(item.getItem()))return;item.setInvulnerable(true);item.setUnlimitedLifetime();if(item.tickCount%20==0)ScooterIndex.get(((net.minecraft.server.level.ServerLevel)item.level()).getServer()).track(item);var tag=item.getPersistentData();if(item.getY()<item.level().getMinBuildHeight()-16){var p=tag.contains("ScooterSafePos")?net.minecraft.core.BlockPos.of(tag.getLong("ScooterSafePos")):item.level().getSharedSpawnPos();item.teleportTo(p.getX()+.5,p.getY()+1,p.getZ()+.5);item.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}else if(item.onGround())tag.putLong("ScooterSafePos",item.blockPosition().asLong());}
 @SubscribeEvent public static void inventory(PlayerTickEvent.Post e){if(!(e.getEntity() instanceof ServerPlayer p))return;retryRecall(p);if(p.getVehicle() instanceof Scooter s)landings.put(p.getUUID(),new Landing(p.level().getGameTime()+40,level(s,"feather_falling")));else{var l=landings.get(p.getUUID());if(l!=null&&p.level().getGameTime()>l.until())landings.remove(p.getUUID());}for(int i=0;i<p.getInventory().getContainerSize();i++){var stack=p.getInventory().getItem(i);if(stack.is(Kukirin.ITEM.get()))bind(stack,p);}}
 @SubscribeEvent
 public static void commands(RegisterCommandsEvent event) {
  event.getDispatcher().register(Commands.literal("scooterstorage").executes(context -> {
   var player = context.getSource().getPlayerOrException();
   var scooter = ScooterStorage.target(player);
   if (scooter != null && ScooterStorage.open(scooter, player)) return 1;
   context.getSource().sendFailure(Component.literal("Ride or aim at a scooter upgraded with a chest."));
   return 0;
  }));
  event.getDispatcher().register(Commands.literal("scooterrecall")
      .executes(context -> recall(context.getSource().getPlayerOrException(), false))
      .then(Commands.literal("place").executes(context -> recall(context.getSource().getPlayerOrException(), true))));
 }
}
