package pl.aridlin.kukirin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = "goplanska_kukirin", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ScooterRecallKey {
    public static final KeyMapping RECALL = new KeyMapping("key.goplanska_kukirin.recall",
        KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.goplanska_kukirin");

    private static ClientLevel world;
    private static boolean aiming;
    private static boolean keyHeld;
    private static ScooterRecallSpot preview;
    private static ScooterRecallSpot arrival;
    private static int arrivalTicks;

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(RECALL);
    }

    static void arrived(ScooterRecallSpot spot) {
        arrival = spot;
        arrivalTicks = 13;
    }

    @EventBusSubscriber(modid = "goplanska_kukirin", value = Dist.CLIENT)
    public static final class Tick {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            var game = Minecraft.getInstance();
            if (world != game.level) {
                world = game.level;
                aiming = false;
                arrival = null;
                arrivalTicks = 0;
                ScooterRecallProjection.clear();
            }
            if (arrivalTicks > 0) arrivalTicks--;
            if (game.player == null || game.screen != null || game.player.isPassenger()
                || game.player.isSpectator() || !game.player.isAlive()) aiming = false;
            boolean pressed = RECALL.consumeClick();
            while (RECALL.consumeClick()) { /* drain GLFW repeat events */ }
            boolean firstPress = pressed && !keyHeld;
            keyHeld = RECALL.isDown();
            if (firstPress && game.player != null && game.screen == null && game.getConnection() != null) {
                if (game.player.isShiftKeyDown() || !game.getConnection().hasChannel(ScooterRecallArrival.TYPE)) {
                    aiming = false;
                    game.getConnection().sendCommand("scooterrecall");
                } else if (aiming) {
                    var spot = ScooterRecallSpot.aim(game.player);
                    if (spot != null && spot.available(game.level, game.player)) {
                        aiming = false;
                        game.getConnection().sendCommand("scooterrecall place");
                        game.player.displayClientMessage(Component.empty(), true);
                    } else {
                        game.player.displayClientMessage(Component.translatable("scooter.recall.blocked"), true);
                    }
                } else if (!game.player.isPassenger() && !game.player.isSpectator()) {
                    aiming = true;
                    game.player.displayClientMessage(Component.translatable("scooter.recall.aim",
                        RECALL.getTranslatedKeyMessage(), RECALL.getTranslatedKeyMessage()), true);
                }
            }
            preview = aiming ? ScooterRecallSpot.aim(game.player) : null;
            if (preview == null && arrivalTicks <= 0) ScooterRecallProjection.clear();
        }
    }

    static ScooterRecallSpot preview() { return preview; }
    static ScooterRecallSpot arrival() { return arrivalTicks > 0 ? arrival : null; }
    static int arrivalTicks() { return arrivalTicks; }

    private ScooterRecallKey() {}
}
