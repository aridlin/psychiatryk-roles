#!/usr/bin/env python3
"""Offline Java 21 build against the verified cached NeoForge 21.1.252 development API."""
from pathlib import Path
import os, subprocess, zipfile, hashlib
ROOT=Path(__file__).resolve().parent
GAME=Path(os.environ.get('NEOFORGE_MAPPED_JAR',str(Path.home()/'.gradle/caches/neoformruntime/intermediate_results/sourcesAndCompiledWithNeoForge_4c48598f5f7b70a22bafd3aeedac6799feda458c_output.jar')))
if not GAME.exists(): raise SystemExit('Set NEOFORGE_MAPPED_JAR to a Minecraft 1.21.1 + NeoForge 21.1.252 mapped development jar.')
with zipfile.ZipFile(GAME) as z:
    if '21.1.252' not in z.read('META-INF/neoforge.mods.toml').decode(): raise SystemExit('Wrong cached NeoForge API version')
from classpath import libraries
CONFETTI=Path(os.environ.get('CONFETTI_WAND_JAR', ROOT.parent/'confetti-wand/build/psychiatryk-confetti-1.2.3-neoforge-1.21.1.jar'))
if not CONFETTI.is_file(): raise SystemExit('Build portable-modules/confetti-wand first or set CONFETTI_WAND_JAR.')
HAMMER=Path(os.environ.get('PNEUMATIC_HAMMER_JAR', ROOT.parent/'pneumatic-hammer/build/pneumatic-hammer-1.0.20-neoforge-1.21.1.jar'))
if not HAMMER.is_file(): raise SystemExit('Build the Pneumatic Hammer first or set PNEUMATIC_HAMMER_JAR.')
libs=[GAME,CONFETTI,HAMMER,*libraries()]
cp=os.pathsep.join(map(str,libs))
build=ROOT/'build'; classes=build/'classes';classes.mkdir(parents=True,exist_ok=True)
sources=sorted((ROOT/'src/main/java').rglob('*.java'))
args=['--release','21','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,sources)]
(build/'javac.args').write_text('\n'.join('"'+a.replace('\\','\\\\').replace('"','\\"')+'"' for a in args))
subprocess.run(['javac','@'+str(build/'javac.args')],check=True)
jar=build/'evidence-camera-0.2.16-neoforge-1.21.1.jar'
with zipfile.ZipFile(jar,'w',compression=zipfile.ZIP_DEFLATED) as z:
    z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nImplementation-Title: Evidence Camera\nImplementation-Version: 0.2.16\n\n')
    for folder in [classes,ROOT/'src/main/resources']:
        for p in sorted(folder.rglob('*')):
            if p.is_file():z.write(p,p.relative_to(folder).as_posix())
print(jar)
print('SHA-256:',hashlib.sha256(jar.read_bytes()).hexdigest())
