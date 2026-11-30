package pl.aridlin.bass;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

final class BoostedSound extends AbstractSoundInstance {
    BoostedSound(BassNet.Shot shot) {
        super(shot.sound(), SoundSource.BLOCKS, RandomSource.create(Double.doubleToLongBits(shot.origin().x)));
        x = shot.origin().x;
        y = shot.origin().y;
        z = shot.origin().z;
        volume = .87f;
        pitch = shot.pitch();
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        var event = super.resolve(manager);
        if (event != null && sound != SoundManager.EMPTY_SOUND && sound != SoundManager.INTENTIONALLY_EMPTY_SOUND) {
            sound = new Sound(sound.getLocation(), sound.getVolume(), sound.getPitch(), sound.getWeight(),
                Sound.Type.FILE, true, false, 24);
        }
        return event;
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound resolved, boolean loop) {
        return library.getStream(resolved.getPath(), false).thenApply(BoostedPcm::new);
    }

    private static final class BoostedPcm implements AudioStream {
        private final AudioStream original;
        private final AudioFormat format;
        private final double[] bass;
        private final double coefficient;
        private final int fadeBytes;
        private int bytesLeft;
        private int channel;

        private BoostedPcm(AudioStream original) {
            this.original = original;
            this.format = original.getFormat();
            this.bass = new double[format.getChannels()];
            this.coefficient = 1 - Math.exp(-2 * Math.PI * 145 / format.getSampleRate());
            this.bytesLeft = (int)(3.8 * format.getFrameRate()) * format.getFrameSize();
            this.fadeBytes = Math.max(1,(int)(.18*format.getFrameRate())*format.getFrameSize());
        }

        @Override public AudioFormat getFormat() {
            return format;
        }

        @Override public ByteBuffer read(int bytes) throws IOException {
            int want = Math.min(bytes, bytesLeft);
            if (want <= 0) return ByteBuffer.allocateDirect(0);
            ByteBuffer input = original.read(want);
            int length = Math.min(input.remaining(), want);
            length -= length % format.getFrameSize();
            bytesLeft -= length;
            if (length <= 0) return ByteBuffer.allocateDirect(0);
            ByteOrder order = format.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
            input.limit(input.position() + length);
            if (format.getSampleSizeInBits() != 16) return input;
            input.order(order);
            ByteBuffer result = ByteBuffer.allocateDirect(length).order(order);
            while (input.remaining() >= 2) {
                double sample = input.getShort() / 32768.0;
                bass[channel] += coefficient * (sample - bass[channel]);
                double driven = sample * 2.9 + bass[channel] * 5.25;
                double fade = Math.min(1,(bytesLeft + input.remaining()) / (double)fadeBytes);
                result.putShort((short)(Math.tanh(driven) * 29_000 * fade));
                channel = (channel + 1) % bass.length;
            }
            return result.flip();
        }

        @Override public void close() throws IOException {
            original.close();
        }
    }
}
