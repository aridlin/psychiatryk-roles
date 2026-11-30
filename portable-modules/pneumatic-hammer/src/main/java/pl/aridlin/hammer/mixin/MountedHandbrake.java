package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.HandbrakeArt;

@Pseudo
@Mixin(targets = "pl.aridlin.kukirin.ScooterRenderer", remap = false)
abstract class MountedHandbrake {
    @Inject(method = "render(Lpl/aridlin/kukirin/Scooter;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(value = "INVOKE", target =
            "Lpl/aridlin/kukirin/ScooterRocketVisual;draw(Lpl/aridlin/kukirin/Scooter;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"),
        require = 0)
    private void hammer$handbrake(@Coerce Entity scooter, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light, CallbackInfo info) {
        HandbrakeArt.mounted(scooter, pose, buffers, light);
    }
}
