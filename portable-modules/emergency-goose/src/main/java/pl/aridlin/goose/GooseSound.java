package pl.aridlin.goose;

import java.util.function.Supplier;
import net.minecraft.sounds.SoundEvent;

enum GooseSound {
    HONK("honk"), STEP("step"), FLUTTER("flutter"), SNATCH("snatch"), BREAD("bread");

    private final Supplier<SoundEvent> standard;
    private final Supplier<SoundEvent> privateAudio;

    GooseSound(String name) {
        standard = register(name);
        privateAudio = register("private_" + name);
    }

    SoundEvent event(boolean usePrivateAudio) { return (usePrivateAudio ? privateAudio : standard).get(); }

    private static Supplier<SoundEvent> register(String name) {
        return EmergencyGooseMod.SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(EmergencyGooseMod.id(name)));
    }
}
