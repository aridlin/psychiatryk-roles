package pl.aridlin.kukirin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

final class BundledMusic {
   private static final Map<String, String> TRACKS = Map.of(
      "Bossa Nova.wav", "Joth",
      "Moil.wav", "Ruskerdax",
      "Morning Coffee.wav", "HoliznaCC0"
   );

   private BundledMusic() {}

   static Set<String> names() { return TRACKS.keySet(); }

   static boolean contains(String filename) { return TRACKS.containsKey(filename); }

   static String title(String filename) {
      return filename.substring(0, filename.length() - 4) + " - " + TRACKS.get(filename);
   }

   static byte[] read(String filename) throws IOException {
      if (!contains(filename)) throw new IOException("Unknown bundled track");
      try (var stream = BundledMusic.class.getResourceAsStream("/data/goplanska_kukirin/music/" + filename)) {
         if (stream == null) throw new IOException("Missing bundled track");
         byte[] bytes = stream.readNBytes(ScooterMusic.MAX_BYTES + 1);
         if (bytes.length < 44 || bytes.length > ScooterMusic.MAX_BYTES
             || !new String(bytes, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
             || !new String(bytes, 8, 4, StandardCharsets.US_ASCII).equals("WAVE")) {
            throw new IOException("Invalid bundled WAV");
         }
         return bytes;
      }
   }
}
