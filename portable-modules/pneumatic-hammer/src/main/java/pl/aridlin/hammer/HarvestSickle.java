package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class HarvestSickle extends SwordItem {
    HarvestSickle(Properties properties) { super(Tiers.IRON,properties); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var world=context.getLevel();
        var user=context.getPlayer();
        BlockPos at=context.getClickedPos();
        if (user==null || !cuttable(world.getBlockState(at))) return InteractionResult.PASS;
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (!(user instanceof ServerPlayer player) || !(world instanceof ServerLevel level) || !player.mayBuild()
            || player.getCooldowns().isOnCooldown(this)) return InteractionResult.FAIL;
        Direction forward=player.getDirection(), sideways=forward.getClockWise();
        ItemStack tool=context.getItemInHand();
        int harvested=0;
        for (int depth=0;depth<2;depth++) for (int column=-1;column<=1;column++) {
            BlockPos pos=at.relative(forward,depth).relative(sideways,column);
            if (player.distanceToSqr(pos.getCenter())>30 || !level.hasChunkAt(pos)) continue;
            if (cut(level,player,pos,tool)) harvested++;
        }
        if (harvested==0) return InteractionResult.FAIL;
        player.getCooldowns().addCooldown(this,12);
        tool.hurtAndBreak(1,player,context.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND?EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND);
        Vec3 sweep=at.getCenter().add(0,.15,0);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK,sweep.x,sweep.y,sweep.z,1,0,0,0,0);
        HammerMod.sound(level,sweep,SoundEvents.PLAYER_ATTACK_SWEEP,.68F,1.29F);
        return InteractionResult.CONSUME;
    }

    private static boolean cuttable(net.minecraft.world.level.block.state.BlockState state) {
        return state.getBlock() instanceof CropBlock || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN);
    }

    private static boolean cut(ServerLevel level,ServerPlayer player,BlockPos pos,ItemStack tool) {
        var state=level.getBlockState(pos);
        if (!cuttable(state) || !level.mayInteract(player,pos) || level.getBlockEntity(pos)!=null) return false;
        CropBlock crop=state.getBlock() instanceof CropBlock value?value:null;
        if (crop!=null && !crop.isMaxAge(state)) return false;
        if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,state,player)).isCanceled()) return false;
        if (crop==null) return level.destroyBlock(pos,!player.isCreative(),player);

        var drops=new ArrayList<>(Block.getDrops(state,level,pos,null,player,tool));
        ItemStack seed=crop.getCloneItemStack(level,pos,state);
        ItemStack planting=drops.stream().filter(drop -> ItemStack.isSameItem(drop,seed)).findFirst().orElse(ItemStack.EMPTY);
        var young=crop.getStateForAge(0);
        boolean replant=(player.isCreative() || !planting.isEmpty()) && young.canSurvive(level,pos);
        if (!level.setBlock(pos,replant?young:Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL)) return false;
        if (replant) planting.shrink(1);
        if (!player.isCreative() && level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS)) {
            for (var drop:drops) if (!drop.isEmpty()) Block.popResource(level,pos,drop);
        }
        return true;
    }

    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.sickle.harvest"));
    }
}
