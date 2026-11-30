"""Author a seamless mechanical loop with a filtered CC0 metal recording and a motor bed."""
from pathlib import Path
import subprocess
import numpy as np

module = Path(__file__).resolve().parent
metal = module.parent/'pneumatic-hammer/src/main/resources/assets/pneumatic_hammer/sounds/strike_reverb.ogg'
rate = 44100
length = rate * 2
axis = np.arange(length) / rate
raw = subprocess.check_output(['ffmpeg','-v','error','-i',str(metal),'-af','highpass=f=110,lowpass=f=1300',
    '-ar',str(rate),'-ac','1','-f','f32le','-'])
recording = np.frombuffer(raw,np.float32)[:rate//5]
taper = np.sin(np.linspace(0,np.pi,len(recording)))**1.4
recording = recording * taper / max(.001,np.max(np.abs(recording)))
loop = .12*np.sin(2*np.pi*64*axis) + .082*np.sin(2*np.pi*127.5*axis)
loop *= 1+.19*np.sin(2*np.pi*9*axis)
for index in range(8):
    start = round(rate*(index/4 + [0,.019,.035,.006][index%4]))
    pts = (start + np.arange(len(recording))) % length
    loop[pts] += recording * (.25 if index%3 else .38)
loop = (.52*np.tanh(loop*1.9)).astype('<f4')
out = module/'src/main/resources/assets/psychiatryk_bass/sounds/grinder_loop.ogg'
subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(rate),'-ac','1','-i','-','-c:a','libvorbis','-q:a','5',str(out)],
    input=loop.tobytes(),check=True)
