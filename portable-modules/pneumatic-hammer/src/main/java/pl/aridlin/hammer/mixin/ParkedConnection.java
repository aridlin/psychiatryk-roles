package pl.aridlin.hammer.mixin;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.Handbrake;
import pl.aridlin.hammer.WinchHitStop;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ParkedConnection {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow private boolean clientVehicleIsFloating;
    private static final String MAIN_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hammer$ignoreTranslation(ServerboundMovePlayerPacket packet, CallbackInfo info) {
        if (WinchHitStop.frozen(player)) {
            info.cancel();
            return;
        }
        if (!Handbrake.parked(player)) return;
        float yaw = packet.getYRot(player.getYRot());
        float pitch = packet.getXRot(player.getXRot());
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            player.setYRot(Mth.wrapDegrees(yaw));
            player.setXRot(Mth.clamp(pitch, -90, 90));
        }
        info.cancel();
    }

    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void hammer$ignoreVehicleInput(ServerboundMoveVehiclePacket packet, CallbackInfo info) {
        if (Handbrake.parked(player.getRootVehicle())) info.cancel();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void hammer$allowAirParking(CallbackInfo info) {
        if (Handbrake.parked(player) || WinchHitStop.frozen(player)) clientIsFloating = false;
        if (Handbrake.parked(player.getRootVehicle())) clientVehicleIsFloating = false;
    }
}
