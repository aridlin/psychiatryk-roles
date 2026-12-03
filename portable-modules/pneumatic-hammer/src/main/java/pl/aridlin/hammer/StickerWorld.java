package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.network.PacketDistributor;

final class StickerWorld extends SavedData {
    private static final String NAME="psychiatryk_sticker_faces";
    private static final int MAX_PER_CHUNK=1024;
    private record Pending(ServerLevel level, BlockPos position, ResourceLocation material, StickerData.Decal decal,
                           net.minecraft.world.InteractionHand hand, ItemStack stack, int token, long expires) {}
    private static final Map<ServerPlayer, Pending> PENDING = new java.util.WeakHashMap<>();
    private static int sequence;

    private static final Factory<StickerWorld> FACTORY=new Factory<>(StickerWorld::new,StickerWorld::load,null);

    record Entry(BlockPos pos,ResourceLocation block,List<StickerData.Decal> decals) {
        CompoundTag tag() {
            CompoundTag tag=new CompoundTag();
            tag.putLong("Pos",pos.asLong());
            tag.putString("Block",block.toString());
            tag.put("Decals",StickerData.encode(decals));
            return tag;
        }

        static Entry from(CompoundTag tag) {
            var id=ResourceLocation.tryParse(tag.getString("Block"));
            var decals=StickerData.decode(tag.getList("Decals",Tag.TAG_COMPOUND));
            return id==null || decals.isEmpty()?null:new Entry(BlockPos.of(tag.getLong("Pos")),id,List.copyOf(decals));
        }
    }

    private final Map<Long,Map<BlockPos,Entry>> chunks=new HashMap<>();

    static void install() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,StickerWorld::onPlace);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,StickerWorld::onDrops);
        NeoForge.EVENT_BUS.addListener(StickerWorld::watch);
        NeoForge.EVENT_BUS.addListener(StickerWorld::lift);
    }

    static StickerWorld get(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY,NAME); }

    static StickerWorld load(CompoundTag tag,HolderLookup.Provider lookup) {
        StickerWorld data=new StickerWorld();
        ListTag entries=tag.getList("Entries",Tag.TAG_COMPOUND);
        for (int i=0;i<entries.size();i++) {
            Entry entry=Entry.from(entries.getCompound(i));
            if (entry!=null) data.store(entry);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup) {
        ListTag entries=new ListTag();
        chunks.values().forEach(chunk->chunk.values().forEach(entry->entries.add(entry.tag())));
        tag.put("Entries",entries);
        return tag;
    }

    private static long key(BlockPos at) { return new ChunkPos(at).toLong(); }

    private Entry entry(BlockPos pos) {
        return chunks.getOrDefault(key(pos),Map.of()).get(pos);
    }

    private boolean store(Entry entry) {
        var chunk=chunks.computeIfAbsent(key(entry.pos()),id->new HashMap<>());
        if (chunk.size()>=MAX_PER_CHUNK && !chunk.containsKey(entry.pos())) return false;
        chunk.put(entry.pos(),entry);
        setDirty();
        return true;
    }

    private Entry remove(BlockPos pos) {
        long key=key(pos);
        var chunk=chunks.get(key);
        if (chunk==null) return null;
        Entry removed=chunk.remove(pos);
        if (removed!=null) setDirty();
        if (chunk.isEmpty()) chunks.remove(key);
        return removed;
    }

    private static ResourceLocation id(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()); }

    static boolean use(ServerPlayer player,UseOnContext context) {
        ServerLevel level=player.serverLevel();
        BlockPos at=context.getClickedPos().immutable();
        if (!player.getAbilities().mayBuild || !level.mayInteract(player,at)) return false;
        BlockState state=level.getBlockState(at);
        if (state.isAir() || state.getShape(level,at).isEmpty()) return false;
        StickerWorld data=get(level);
        var old=data.entry(at);
        var decals=new ArrayList<>(old==null||!id(state).equals(old.block())?List.of():old.decals());
        Direction face=context.getClickedFace();
        Vec3 point=context.getClickLocation().subtract(Vec3.atLowerCornerOf(at));
        int u=coord(faceU(face,point.x,point.z));
        int v=coord(faceV(face,point.y,point.z));
        ItemStack held=context.getItemInHand();
        ItemStack recovered=null;
        if (held.is(StickerItems.STICKER.get()) && StickerData.sticky(held)
            && decals.size()<StickerData.MAX_DECALS) {
            StickerData.Decal decal=StickerData.loose(held);
            if (decal==null) return false;
            if (!player.connection.hasChannel(StickerNet.BlockPreview.TYPE)) return false;
            var draft = decal.at(face,u,v,0);
            int token = ++sequence;
            PENDING.put(player,new Pending(level,at,id(state),draft,context.getHand(),held,token,level.getGameTime()+600));
            var tag = new CompoundTag();
            tag.put("Decals",StickerData.encode(List.of(draft)));
            PacketDistributor.sendToPlayer(player,new StickerNet.BlockPreview(level.dimension().location(),at,token,tag));
            return true;
        } else {
            int index=nearest(decals,face,u,v);
            if (index<0) return false;
            StickerData.Decal decal=decals.get(index);
            if (held.is(StickerItems.SCRAPER.get())) {
                decals.set(index,decal.scuff());
                HammerMod.sound(level,context.getClickLocation(),SoundEvents.GRINDSTONE_USE,.33F,1.46F);
            } else if (held.is(StickerItems.REMOVER.get()) && StickerData.prep(held)==StickerData.STRAW) {
                if (decal.loosenedAt()==0) {
                    decals.set(index,decal.wet(level.getGameTime()+StickerItems.WAIT));
                    StickerItems.spray(player,context.getClickLocation());
                    feedback(player, "soften");
                } else if (level.getGameTime()>=decal.loosenedAt()) {
                    recovered=StickerData.looseStack(decals.remove(index),false);
                    HammerMod.sound(level,context.getClickLocation(),SoundEvents.BOOK_PAGE_TURN,.8F,.67F);
                } else feedback(player, "soften");
            } else return false;
            if (decals.isEmpty()) data.remove(at);
            else data.store(new Entry(at,id(state),List.copyOf(decals)));
        }
        data.sync(level,at);
        if (recovered!=null) player.getInventory().placeItemBackInInventory(recovered);
        return true;
    }

    static void confirm(ServerPlayer player,int token) {
        var draft = PENDING.get(player);
        if (draft == null || draft.token != token) return;
        PENDING.remove(player);
        var level = player.serverLevel();
        var at = draft.position;
        if (level != draft.level || level.getGameTime() > draft.expires || player.isSpectator() || !player.mayBuild()
            || !player.canInteractWithBlock(at,0) || !level.mayInteract(player,at)) return;
        var held = player.getItemInHand(draft.hand);
        var actual = StickerData.loose(held);
        if (held != draft.stack || !StickerData.sticky(held) || actual == null || actual.id() != draft.decal.id()) return;
        var state = level.getBlockState(at);
        if (!id(state).equals(draft.material) || state.getShape(level,at).isEmpty()) return;
        var data = get(level);
        var existing = data.entry(at);
        var decals = new ArrayList<>(existing == null || !existing.block.equals(draft.material) ? List.of() : existing.decals);
        if (decals.size() >= StickerData.MAX_DECALS) return;
        decals.add(draft.decal);
        if (!data.store(new Entry(at,draft.material,List.copyOf(decals)))) return;
        held.consume(1,player);
        data.sync(level,at);
        HammerMod.sound(level,at.getCenter(),SoundEvents.BOOK_PAGE_TURN,.48F,1.3F);
    }

    private static void lift(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
            || !player.isShiftKeyDown() || !event.getItemStack().isEmpty() || player.isSpectator() || !player.mayBuild()) return;
        var level = player.serverLevel();
        var pos = event.getPos();
        if (!level.mayInteract(player,pos)) return;
        var data = get(level);
        var entry = data.entry(pos);
        if (entry == null || !id(level.getBlockState(pos)).equals(entry.block)) return;
        var hit = event.getHitVec();
        var face = hit.getDirection();
        var point = hit.getLocation().subtract(Vec3.atLowerCornerOf(pos));
        var decals = new ArrayList<>(entry.decals);
        int index = nearest(decals,face,coord(faceU(face,point.x,point.z)),coord(faceV(face,point.y,point.z)));
        if (index < 0 || decals.get(index).loosenedAt() == 0) return;
        if (level.getGameTime() < decals.get(index).loosenedAt()) feedback(player, "soften");
        else {
            var removed = decals.remove(index);
            if (decals.isEmpty()) data.remove(pos);
            else data.store(new Entry(pos,entry.block,List.copyOf(decals)));
            data.sync(level,pos);
            player.getInventory().placeItemBackInInventory(StickerData.looseStack(removed,false));
            HammerMod.sound(level,hit.getLocation(),SoundEvents.BOOK_PAGE_TURN,.8F,.67F);
        }
        event.setCancellationResult(net.minecraft.world.InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    private static void feedback(ServerPlayer player,String message) {
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.sticker."+message),true);
    }

    private static int nearest(List<StickerData.Decal> decals,Direction face,int u,int v) {
        int result=-1;
        double distance=63*63;
        for (int i=decals.size()-1;i>=0;i--) {
            StickerData.Decal decal=decals.get(i);
            if (decal.face()!=face) continue;
            double d=(decal.u()-u)*(decal.u()-u)+(decal.v()-v)*(decal.v()-v);
            if (d>=distance) continue;
            result=i;
            distance=d;
        }
        return result;
    }

    static float faceU(Direction face,double x,double z) {
        return (float)switch (face) {
            case EAST->1-z; case WEST->z; case NORTH->1-x; default->x;
        };
    }

    static float faceV(Direction face,double y,double z) {
        return (float)switch (face) {
            case UP->z; case DOWN->1-z; default->1-y;
        };
    }

    private static int coord(double value) { return Math.clamp((int)Math.round(value*255),0,255); }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer player)) return;
        // The placement hook exposes the pre-use stack while firing the event.
        ItemStack used=player.getMainHandItem();
        if (!(used.getItem() instanceof BlockItem item) || item.getBlock()!=event.getPlacedBlock().getBlock()) used=player.getOffhandItem();
        if (!(used.getItem() instanceof BlockItem item) || item.getBlock()!=event.getPlacedBlock().getBlock()) return;
        BlockPos at=event.getPos().immutable();
        var decals=List.copyOf(StickerData.list(used));
        BlockState placed=event.getPlacedBlock();
        // Wait until placement and other mods' cancellation have resolved.
        level.getServer().execute(()->{
            if (!level.getBlockState(at).is(placed.getBlock())) return;
            StickerWorld data=get(level);
            if (decals.isEmpty()) {
                if (data.remove(at)==null) return;
            } else if (!data.store(new Entry(at,id(placed),decals))) return;
            data.sync(level,at);
        });
    }

    private static void onDrops(BlockDropsEvent event) {
        ServerLevel level=event.getLevel();
        BlockPos at=event.getPos();
        StickerWorld data=get(level);
        Entry entry=data.remove(at);
        if (entry==null) return;
        data.sync(level,at);
        if (!entry.block().equals(id(event.getState()))
            || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS)) return;
        for (ItemEntity drop : List.copyOf(event.getDrops())) {
            ItemStack stack=drop.getItem();
            if (!stack.is(event.getState().getBlock().asItem())) continue;
            if (stack.getCount()>1) {
                ItemStack one=stack.split(1);
                StickerData.write(one,entry.decals());
                event.getDrops().add(new ItemEntity(level,at.getX()+.5,at.getY()+.5,at.getZ()+.5,one));
            } else StickerData.write(stack,entry.decals());
            return;
        }
        for (StickerData.Decal decal : entry.decals()) {
            event.getDrops().add(new ItemEntity(level,at.getX()+.5,at.getY()+.5,at.getZ()+.5,StickerData.looseStack(decal,false)));
        }
    }

    private static void watch(ChunkWatchEvent.Sent event) {
        StickerWorld data=get(event.getLevel());
        var values=data.chunks.getOrDefault(event.getPos().toLong(),Map.of()).values();
        if (values.isEmpty()) return;
        ListTag entries=new ListTag();
        values.forEach(entry->entries.add(entry.tag()));
        CompoundTag tags=new CompoundTag();
        tags.put("Entries",entries);
        PacketDistributor.sendToPlayer(event.getPlayer(),new StickerNet.Faces(event.getLevel().dimension().location(),
            event.getPos().toLong(),tags,true));
    }

    private void sync(ServerLevel level,BlockPos at) {
        CompoundTag tags=new CompoundTag();
        Entry entry=entry(at);
        if (entry!=null) tags.put("Entry",entry.tag());
        tags.putLong("Pos",at.asLong());
        PacketDistributor.sendToPlayersTrackingChunk(level,new ChunkPos(at),
            new StickerNet.Faces(level.dimension().location(),key(at),tags,false));
    }
}
