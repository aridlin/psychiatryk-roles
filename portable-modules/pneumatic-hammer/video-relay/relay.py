#!/usr/bin/env python3
"""Serve ThinkPad video as indexed 12 fps JPEG frames with aligned 24 kHz mono PCM."""
import argparse
import hmac
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit

FPS = 12
PCM_BYTES = 4000
MAGIC = b'TPAD0001'
WIDTH, HEIGHT = 320, 180
LIMIT = 1024 ** 3


def jpeg_frames(stream):
    pending = bytearray()
    while chunk := stream.read(16384):
        pending.extend(chunk)
        while (end := pending.find(b'\xff\xd9')) >= 0:
            end += 2
            frame = bytes(pending[:end])
            del pending[:end]
            if not frame.startswith(b'\xff\xd8'):
                raise ValueError('Malformed JPEG from ffmpeg')
            yield frame
        if len(pending) > 512 * 1024:
            raise ValueError('JPEG exceeds the wire format limit')


def encode(source, directory):
    pcm_path = directory / 'audio.pcm'
    audio = subprocess.run(
        ['ffmpeg', '-nostdin', '-v', 'error', '-i', str(source), '-vn', '-ac', '1',
         '-ar', '24000', '-f', 's16le', str(pcm_path)],
        stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=600, check=False,
    )
    vf = ('fps=12,scale=320:180:force_original_aspect_ratio=decrease,'
          'pad=320:180:(ow-iw)/2:(oh-ih)/2')
    command = ['ffmpeg', '-nostdin', '-v', 'error', '-i', str(source), '-an', '-vf', vf,
               '-threads', '1', '-c:v', 'mjpeg', '-q:v', '7', '-f', 'image2pipe', 'pipe:1']
    with (directory / 'frames').open('wb') as data, (directory / 'offsets').open('wb') as index:
        pcm_file = pcm_path.open('rb') if audio.returncode == 0 else None
        with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as video:
            try:
                for frame in jpeg_frames(video.stdout):
                    if data.tell() + len(frame) + PCM_BYTES > LIMIT:
                        raise ValueError('Encoded video exceeds the cache size per video')
                    index.write(struct.pack('>Q', data.tell()))
                    data.write(struct.pack('>I', len(frame)))
                    data.write(frame)
                    data.write((pcm_file.read(PCM_BYTES) if pcm_file else b'').ljust(PCM_BYTES, b'\0'))
                if video.wait(timeout=20) != 0 or index.tell() == 0:
                    raise ValueError('Video encoding failed')
            finally:
                if video.poll() is None:
                    video.kill()
                if pcm_file:
                    pcm_file.close()
    pcm_path.unlink(missing_ok=True)


class Cache:
    def __init__(self, base, fixture):
        self.base = base
        self.fixture = fixture
        base.mkdir(parents=True, exist_ok=True)
        self.lock = threading.Lock()
        self.pending = {}
        self.slots = threading.BoundedSemaphore(2)

    def prepare(self, video):
        destination = self.base / video
        if (destination / 'offsets').is_file():
            return destination
        with self.lock:
            if len(self.pending) >= 8 and video not in self.pending:
                raise ValueError('Video relay is busy')
            future = self.pending.get(video)
            if future is None:
                from concurrent.futures import Future
                future = Future()
                self.pending[video] = future
                threading.Thread(target=self.build, args=(video, destination, future), daemon=True).start()
        return future.result(timeout=720)

    def build(self, video, destination, future):
        try:
            with self.slots, tempfile.TemporaryDirectory(prefix='.encode-', dir=self.base) as temp:
                work = Path(temp)
                result = work / 'result'
                result.mkdir()
                if self.fixture:
                    source = self.fixture
                else:
                    subprocess.run(
                        ['yt-dlp', '--ignore-config', '--no-playlist', '--quiet', '--no-progress',
                         '--socket-timeout', '12', '--retries', '2', '--max-filesize', '300M',
                         '-f', 'b[height<=480]/bv[height<=480]+ba/b[height<=720]',
                         '--merge-output-format', 'mkv', '-o', str(work / 'source.%(ext)s'),
                         'https://www.youtube.com/watch?v=' + video],
                        timeout=420, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                    )
                    source = next(work.glob('source.*'))
                encode(source, result)
                result.rename(destination)
            future.set_result(destination)
        except Exception as error:
            print(f'Video {video}: {type(error).__name__}', flush=True)
            future.set_exception(ValueError('This YouTube video could not be prepared'))
        finally:
            with self.lock:
                self.pending.pop(video, None)


class VideoHTTP(ThreadingHTTPServer):
    daemon_threads = True


class Serve(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(20)

    def do_GET(self):
        token = self.server.token
        if token and not hmac.compare_digest(self.headers.get('Authorization', ''), 'Bearer ' + token):
            self.send_error(401)
            return
        path = urlsplit(self.path)
        match = re.fullmatch(r'/v1/(ready|video)/([A-Za-z0-9_-]{11})', path.path)
        if not match:
            self.send_error(404)
            return
        kind, video = match.groups()
        try:
            start = int(parse_qs(path.query).get('frame', ['0'])[0])
            if not 0 <= start <= 100_000_000:
                raise ValueError('Invalid frame offset')
            directory = self.server.cache.prepare(video)
        except (ValueError, TimeoutError) as error:
            self.send_error(422, str(error))
            return
        index_path = directory / 'offsets'
        if kind == 'ready':
            ready = str(index_path.stat().st_mtime_ns // 1_000_000).encode('ascii')
            self.send_response(200)
            self.send_header('Content-Type', 'text/plain')
            self.send_header('Content-Length', str(len(ready)))
            self.end_headers()
            self.wfile.write(ready)
            return
        with index_path.open('rb') as index, (directory / 'frames').open('rb') as data:
            total = index_path.stat().st_size // 8
            start = min(total, start)
            offset = data.seek(0, os.SEEK_END)
            if start < total:
                index.seek(start * 8)
                offset, = struct.unpack('>Q', index.read(8))
            length = data.tell() - offset
            data.seek(offset)
            header = struct.pack('>8sIII', MAGIC, WIDTH, HEIGHT, total - start)
            self.send_response(200)
            self.send_header('Content-Type', 'application/octet-stream')
            self.send_header('Content-Length', str(len(header) + length))
            self.end_headers()
            try:
                self.wfile.write(header)
                shutil.copyfileobj(data, self.wfile, length=65536)
            except (BrokenPipeError, ConnectionResetError, TimeoutError):
                return


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--listen', default='127.0.0.1')
    parser.add_argument('--port', type=int, default=8765)
    parser.add_argument('--cache', type=Path, default=Path('video-cache'))
    parser.add_argument('--fixture', type=Path, help='Use a local video for isolated playback tests')
    args = parser.parse_args()
    secret = os.environ.get('THINKPAD_VIDEO_TOKEN', '')
    if args.listen not in ('127.0.0.1', 'localhost') and not secret:
        parser.error('THINKPAD_VIDEO_TOKEN is required on a non-loopback listener')
    with VideoHTTP((args.listen, args.port), Serve) as server:
        server.cache = Cache(args.cache.resolve(), args.fixture.resolve() if args.fixture else None)
        server.token = secret
        server.serve_forever()


if __name__ == '__main__':
    main()
