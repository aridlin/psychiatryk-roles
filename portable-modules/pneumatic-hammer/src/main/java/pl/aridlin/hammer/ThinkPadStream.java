package pl.aridlin.hammer;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;

/** Shared 12 Hz clock for the display frames and 24 kHz mono speaker packets. */
final class ThinkPadStream implements AutoCloseable {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final AudioFormat FORMAT = new AudioFormat(24_000, 16, 1, true, false);
    static final int WIDTH = 320, HEIGHT = 180, FPS = 12;
    private static final int PCM_BYTES = 4000, BUFFERED_FRAMES = 48;
    private static final long FILE_MAGIC = 0x5450414430303031L;
    private final ArrayBlockingQueue<Picture> pictures = new ArrayBlockingQueue<>(BUFFERED_FRAMES);
    private final ArrayBlockingQueue<byte[]> audio = new ArrayBlockingQueue<>(BUFFERED_FRAMES + 12);
    private final Thread worker;
    private volatile long startAt;
    private volatile int baseFrame;
    private volatile int duration;
    private volatile boolean done;
    private volatile boolean closed;
    private volatile boolean failed;
    private volatile DataInputStream input;
    private long startedNanos;
    private record Picture(int offset, NativeImage image) {}

    ThinkPadStream(ThinkPad.Playback playback) {
        worker = Thread.ofVirtual().name("ThinkPad media stream").start(() -> download(playback));
    }

    private record Relay(URI url, String token) {
        static Relay read() throws IOException {
            var props = new Properties();
            Path file = Path.of("config", "psychiatryk-video.properties");
            if (Files.isRegularFile(file)) {
                try (var reader = Files.newBufferedReader(file)) {
                    props.load(reader);
                }
            }
            String location = System.getProperty("psychiatryk.videoRelay", props.getProperty("relay", "http://127.0.0.1:8765"));
            URI uri = URI.create(location.replaceFirst("/+$", ""));
            String host = uri.getHost();
            if (host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getFragment() != null
                || !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme())
                && (host.equals("localhost") || host.equals("127.0.0.1"))))) {
                throw new IOException("Set a HTTPS video relay in config/psychiatryk-video.properties");
            }
            return new Relay(uri, props.getProperty("token", "").strip());
        }

        private HttpRequest request(String route, String video, String suffix) {
            var request = HttpRequest.newBuilder(URI.create(url + "/v1/" + route + "/" + video + suffix))
                .timeout(Duration.ofMinutes(12)).GET();
            if (!token.isEmpty()) request.header("Authorization", "Bearer " + token);
            return request.build();
        }

        private DataInputStream open(String route, String video, String suffix) throws IOException, InterruptedException {
            var response = HTTP.send(request(route, video, suffix), HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new IOException("Video relay returned HTTP " + response.statusCode());
            }
            return new DataInputStream(response.body());
        }
    }

    private void download(ThinkPad.Playback playback) {
        try {
            Relay relay = Relay.read();
            long available;
            try (var readiness = relay.open("ready", playback.video(), "")) {
                byte[] epoch = readiness.readNBytes(20);
                available = Long.parseLong(new String(epoch, java.nio.charset.StandardCharsets.US_ASCII));
            }
            startAt = Math.max(playback.startedAt(), available + 1200);
            long passed = Math.max(0, System.currentTimeMillis() - startAt);
            baseFrame = Math.toIntExact(Math.min(100_000_000, passed * FPS / 1000));
            try (var stream = relay.open("video", playback.video(), "?frame=" + baseFrame)) {
                input = stream;
                if (closed) return;
                if (stream.readLong() != FILE_MAGIC || stream.readInt() != WIDTH || stream.readInt() != HEIGHT) {
                    throw new IOException("Unrecognized video format");
                }
                duration = stream.readInt();
                if (duration < 0 || duration > 100_000_000) throw new IOException("Unrecognized frame count");
                for (int frame = 0; frame < duration && !closed; frame++) {
                    int length = stream.readInt();
                    if (length <= 0 || length > 512 * 1024) throw new IOException("Invalid video frame size");
                    byte[] jpeg = new byte[length];
                    byte[] pcm = new byte[PCM_BYTES];
                    stream.readFully(jpeg);
                    stream.readFully(pcm);
                    var picture = decode(jpeg);
                    boolean queued = false;
                    try {
                        pictures.put(new Picture(frame, picture));
                        queued = true;
                    } finally {
                        if (!queued) picture.close();
                    }
                    if (!audio.offer(pcm)) {
                        audio.poll(); // Continue updating the screen even when the sound category is muted.
                        audio.offer(pcm);
                    }
                }
            }
        } catch (IOException | RuntimeException error) {
            if (!closed) {
                failed = true;
                com.mojang.logging.LogUtils.getLogger().warn("ThinkPad stream failed: {}", error.toString());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            input = null;
            done = true;
        }
    }

    private static NativeImage decode(byte[] jpeg) throws IOException {
        var reader = javax.imageio.ImageIO.getImageReadersByFormatName("JPEG").next();
        try (var input = new javax.imageio.stream.MemoryCacheImageInputStream(new java.io.ByteArrayInputStream(jpeg))) {
            reader.setInput(input, true, true);
            if (reader.getWidth(0) != WIDTH || reader.getHeight(0) != HEIGHT) {
                throw new IOException("Unexpected video dimensions");
            }
            var rgb = reader.read(0).getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
            var image = new NativeImage(WIDTH, HEIGHT, false);
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    int color = rgb[y * WIDTH + x];
                    image.setPixelRGBA(x, y, (color & 0xFF00FF00) | ((color >> 16) & 0xFF) | ((color & 0xFF) << 16));
                }
            }
            return image;
        } finally {
            reader.dispose();
        }
    }

    boolean start() {
        if (startedNanos != 0 || failed || System.currentTimeMillis() < startAt
            || (pictures.size() < 5 && (!done || pictures.isEmpty()))) return false;
        int skip = (int)Math.min(pictures.size() - 1, Math.max(0, System.currentTimeMillis() - startAt) * FPS / 1000 - baseFrame);
        while (skip-- > 0) {
            Picture picture = pictures.poll();
            if (picture != null) picture.image.close();
            audio.poll();
        }
        // Retain the offset into this batch so a late listener joins the existing playback position.
        Picture first = pictures.peek();
        startedNanos = System.nanoTime() - (first == null ? 0 : first.offset * 1_000_000_000L / FPS);
        return true;
    }

    NativeImage picture() {
        if (startedNanos == 0) return null;
        long offset = (System.nanoTime() - startedNanos) * FPS / 1_000_000_000L;
        Picture picture;
        NativeImage latest = null;
        while ((picture = pictures.peek()) != null && picture.offset <= offset) {
            picture = pictures.poll();
            if (latest != null) latest.close();
            latest = picture.image;
        }
        return latest;
    }

    boolean failed() { return failed; }
    boolean ended() {
        return done && pictures.isEmpty() && (startedNanos == 0
            || System.nanoTime() - startedNanos >= duration * 1_000_000_000L / FPS);
    }

    AudioStream speaker() {
        return new AudioStream() {
            private byte[] current;
            private int cursor;
            private boolean stopped;

            @Override public AudioFormat getFormat() { return FORMAT; }

            @Override public ByteBuffer read(int size) throws IOException {
                var out = ByteBuffer.allocateDirect(size);
                try {
                    while (out.hasRemaining() && !stopped && !closed) {
                        if (current == null || cursor == current.length) {
                            current = done ? audio.poll() : audio.poll(250, TimeUnit.MILLISECONDS);
                            cursor = 0;
                            if (current == null) {
                                if (done || out.position() > 0) break;
                                out.put(new byte[Math.min(out.remaining(), PCM_BYTES)]);
                                break;
                            }
                        }
                        int count = Math.min(out.remaining(), current.length - cursor);
                        out.put(current, cursor, count);
                        cursor += count;
                    }
                    return out.flip();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IOException(error);
                }
            }

            @Override public void close() { stopped = true; }
        };
    }

    @Override public void close() {
        closed = true;
        worker.interrupt();
        var stream = input;
        if (stream != null) Thread.startVirtualThread(() -> {
            try { stream.close(); } catch (IOException ignored) { }
        });
        Picture queued;
        while ((queued = pictures.poll()) != null) queued.image.close();
        audio.clear();
    }
}
