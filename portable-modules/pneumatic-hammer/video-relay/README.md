# ThinkPad video relay

The laptop shows the video on its Minecraft model and plays audio from the carrier or placed laptop. All clients watching the same laptop use its stored playback time and the relay's cache timestamp.

## Play

- Use the held ThinkPad in the air, paste a YouTube link into its address bar, and press Enter.
- Use on top of a solid block to set it down. Use the placed laptop to open its link bar. Sneak-use the laptop to pick it up again.
- Use the stop button to return the display to the mock Hyprland desktop.
- To decorate the chassis, hold the laptop in your offhand and apply a sticker like on any other item. The placed and picked-up laptop retains all decals.

## Run the relay

Requires Python 3, FFmpeg and yt-dlp. Start it on the machine that will cache and encode videos.

```sh
python3 relay.py --cache /path/to/thinkpad-cache
```

The default binds to loopback on port 8765. The client uses `http://127.0.0.1:8765` by default, so a client on that machine needs no extra configuration. For a shared relay, set `THINKPAD_VIDEO_TOKEN` on the process, keep its upstream private, and expose its `/v1/` routes through an HTTPS proxy with buffering disabled and a read timeout of at least 12 minutes. Configure each Minecraft client in `config/psychiatryk-video.properties`.

```properties
relay=https://videos.example.net
token=your-shared-relay-token
```

The relay supports public, downloadable YouTube videos. It prepares the first request before playback, then uses the cached 320×180 stream on later requests and seeks to the existing playback position. It does not import cookies or browser sessions. The cache uses one subdirectory per video ID. Remove old subdirectories while the relay is stopped if you need more disk space.

See the [yt-dlp documentation](https://github.com/yt-dlp/yt-dlp) and the [FFmpeg format documentation](https://ffmpeg.org/ffmpeg-formats.html).
