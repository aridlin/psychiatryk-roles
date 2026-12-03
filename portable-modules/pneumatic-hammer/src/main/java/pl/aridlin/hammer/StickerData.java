package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

final class StickerData {
    static final int MAX_DECALS=16, MAX_WEAR=8, UNIT=255;
    static final int SEALED=0, UNCAPPED=1, STRAW=2;
    private static final String KEY="PsychiatrykStickers";

    record Decal(int id,int wear,Direction face,int u,int v,int angle,long loosenedAt) {
        Decal at(Direction face,int u,int v,int angle) {
            return new Decal(id,wear,face,Math.clamp(u,0,UNIT),Math.clamp(v,0,UNIT),Math.floorMod(angle,360),0);
        }

        Decal scuff() { return new Decal(id,Math.min(wear+1,MAX_WEAR),face,u,v,angle,loosenedAt); }
        Decal wet(long time) { return new Decal(id,wear,face,u,v,angle,time); }

        CompoundTag tag() {
            CompoundTag tag=new CompoundTag();
            tag.putShort("Design",(short)id);
            tag.putByte("Wear",(byte)wear);
            tag.putByte("Face",(byte)face.get3DDataValue());
            tag.putShort("U",(short)u);
            tag.putShort("V",(short)v);
            tag.putShort("Angle",(short)angle);
            if (loosenedAt>0) tag.putLong("LoosenedAt",loosenedAt);
            return tag;
        }

        static Decal read(CompoundTag tag) {
            return new Decal(tag.getShort("Design"),Math.clamp(tag.getByte("Wear"),0,MAX_WEAR),
                Direction.from3DDataValue(tag.getByte("Face")),Math.clamp(tag.getShort("U"),0,UNIT),
                Math.clamp(tag.getShort("V"),0,UNIT),Math.floorMod(tag.getShort("Angle"),360),tag.getLong("LoosenedAt"));
        }
    }

    static CompoundTag read(ItemStack stack) {
        CustomData custom=stack.get(DataComponents.CUSTOM_DATA);
        if (custom==null || !custom.contains(KEY)) return new CompoundTag();
        return custom.copyTag().getCompound(KEY);
    }

    static boolean present(ItemStack stack) {
        CustomData custom=stack.get(DataComponents.CUSTOM_DATA);
        return custom!=null && custom.contains(KEY);
    }

    static void update(ItemStack stack, Consumer<CompoundTag> change) {
        CompoundTag root=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        CompoundTag data=root.getCompound(KEY);
        change.accept(data);
        if (data.isEmpty()) root.remove(KEY);
        else root.put(KEY,data);
        if (root.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA,CustomData.of(root));
    }

    static List<Decal> list(ItemStack stack) {
        return present(stack) ? decode(read(stack).getList("Decals",Tag.TAG_COMPOUND)) : List.of();
    }

    static List<Decal> decode(ListTag list) {
        List<Decal> result=new ArrayList<>();
        for (int i=0;i<Math.min(MAX_DECALS,list.size());i++) {
            Decal decal=Decal.read(list.getCompound(i));
            if (StickerCatalog.valid(decal.id())) result.add(decal);
        }
        return result;
    }

    static ListTag encode(List<Decal> decals) {
        ListTag tags=new ListTag();
        decals.forEach(decal->tags.add(decal.tag()));
        return tags;
    }

    static void write(ItemStack stack,List<Decal> decals) {
        update(stack,tag->{ if (decals.isEmpty()) tag.remove("Decals"); else tag.put("Decals",encode(decals)); });
    }

    static Decal loose(ItemStack stack) {
        CompoundTag data=read(stack);
        if (!data.contains("Loose")) return null;
        Decal decal=Decal.read(data.getCompound("Loose"));
        return StickerCatalog.valid(decal.id()) ? decal : null;
    }

    static ItemStack looseStack(Decal decal,boolean sticky) {
        ItemStack stack=new ItemStack(StickerItems.STICKER.get());
        update(stack,data->{
            data.put("Loose",decal.at(Direction.SOUTH,UNIT/2,UNIT/2,0).tag());
            data.putBoolean("Sticky",sticky);
        });
        return stack;
    }

    static boolean sticky(ItemStack stack) { return read(stack).getBoolean("Sticky"); }
    static int prep(ItemStack stack) { return read(stack).getByte("Prep"); }
    static void prep(ItemStack stack,int state) { update(stack,tag->tag.putByte("Prep",(byte)state)); }
    static List<StickerCatalog.Print> sheet(ItemStack stack) {
        CompoundTag data=read(stack);
        return data.contains("Seed") ? StickerCatalog.roll(data.getLong("Seed"), sheetPool(data)) : List.of();
    }
    static int sheetPool(CompoundTag data) {
        int count = data.getInt("CatalogSize");
        if (count==StickerCatalog.FLAG_POOL) return count;
        return count == 0 ? StickerCatalog.LEGACY_COUNT : Math.clamp(count, StickerCatalog.LEGACY_COUNT, StickerCatalog.COUNT);
    }
    static boolean peeled(ItemStack stack,int index) { return (read(stack).getInt("Peeled") & 1<<index)!=0; }
    static void peel(ItemStack stack,int index) { update(stack,tag->tag.putInt("Peeled",tag.getInt("Peeled") | 1<<index)); }
}
