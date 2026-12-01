package pl.aridlin.hammer;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MetaMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;

record PipeChart(int period, List<Note> notes, List<Cue> cues) {
    static final PipeChart BLACK_BETTY = read();
    static final int COUNT_IN = 8;
    static final int BEAT_WINDOW_MS = 103;
    static final int ACCENT_WINDOW_MS = 76;

    record Note(int time, int channel, int pitch, int velocity) {}
    record Cue(int time, boolean accent) {}
    record Timing(long index, boolean accent, long offset) {}

    Timing grade(long elapsed) {
        if (elapsed < -BEAT_WINDOW_MS) return null;
        long loop = Math.max(0, Math.floorDiv(elapsed, period));
        Timing best = null;
        for (long cycle = Math.max(0, loop - 1); cycle <= loop + 1; cycle++) {
            for (int i = 0; i < cues.size(); i++) {
                Cue cue = cues.get(i);
                long delta = elapsed - (cycle * period + cue.time());
                int limit = cue.accent() ? ACCENT_WINDOW_MS : BEAT_WINDOW_MS;
                if (Math.abs(delta) <= limit && (best == null
                    || Math.abs(delta) < Math.abs(best.offset())
                    || Math.abs(delta) == Math.abs(best.offset()) && cue.accent())) {
                    best = new Timing(cycle * cues.size() + i, cue.accent(), delta);
                }
            }
        }
        return best;
    }

    private static PipeChart read() {
        try (var stream = PipeChart.class.getResourceAsStream("/assets/pneumatic_hammer/music/black_betty_pipe.mid")) {
            if (stream == null) throw new IOException("Missing Black Betty pipe MIDI");
            Sequence midi = MidiSystem.getSequence(new BufferedInputStream(stream));
            if (midi.getDivisionType() != Sequence.PPQ || midi.getTracks().length != 1) {
                throw new InvalidMidiDataException("Expected a single PPQ track");
            }
            var track = midi.getTracks()[0];
            int tempo = 500000;
            long previous = 0;
            double milliseconds = 0;
            var notes = new ArrayList<Note>();
            var cues = new java.util.TreeMap<Integer, Boolean>();
            for (int i = 0; i < track.size(); i++) {
                var event = track.get(i);
                milliseconds += (event.getTick() - previous) * tempo / (1000.0 * midi.getResolution());
                previous = event.getTick();
                if (event.getMessage() instanceof MetaMessage meta && meta.getType() == 0x51) {
                    byte[] data = meta.getData();
                    tempo = ((data[0] & 255) << 16) | ((data[1] & 255) << 8) | (data[2] & 255);
                }
                if (event.getMessage() instanceof ShortMessage message
                    && message.getCommand() == ShortMessage.NOTE_ON && message.getData2() > 0) {
                    int time = (int)Math.round(milliseconds);
                    int channel = message.getChannel();
                    int velocity = message.getData2();
                    notes.add(new Note(time, channel, message.getData1(), velocity));
                    if (channel == 9) cues.putIfAbsent(time, false);
                    if (channel == 0 && velocity >= 90) cues.put(time, true);
                }
            }
            int period = (int)Math.round(milliseconds);
            if (period <= 0 || notes.isEmpty() || cues.isEmpty()) throw new InvalidMidiDataException("Empty rhythm chart");
            return new PipeChart(period, List.copyOf(notes),
                cues.entrySet().stream().map(entry -> new Cue(entry.getKey(), entry.getValue())).toList());
        } catch (IOException | InvalidMidiDataException failure) {
            throw new IllegalStateException("Could not load the Black Betty pipe chart", failure);
        }
    }
}
