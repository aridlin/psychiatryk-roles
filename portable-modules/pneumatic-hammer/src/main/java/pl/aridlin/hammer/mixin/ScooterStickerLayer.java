package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.ScooterStickerArt;

@Pseudo
@Mixin(targets="pl.aridlin.kukirin.ScooterRenderer",remap=false)
abstract class ScooterStickerLayer {
    @Inject(method="drawPart",at=@At("TAIL"))
    private static void stamp$part(int part,@Coerce LivingEntity scooter,float partial,PoseStack pose,
                                   MultiBufferSource buffers,int light,VertexConsumer fallback,CallbackInfo info) {
        ScooterStickerArt.onPart(part,scooter,pose,buffers,light);
    }
}
