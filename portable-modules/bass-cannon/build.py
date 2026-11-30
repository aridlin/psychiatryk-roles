#!/usr/bin/env python3
"""Offline Java 21 build against the verified cached NeoForge 21.1.252 development API."""
from pathlib import Path
import os, subprocess, zipfile, hashlib
from tempfile import TemporaryDirectory
ROOT=Path(__file__).resolve().parent
GAME=Path(os.environ.get('NEOFORGE_MAPPED_JAR',str(Path.home()/'.gradle/caches/neoformruntime/intermediate_results/sourcesAndCompiledWithNeoForge_4c48598f5f7b70a22bafd3aeedac6799feda458c_output.jar')))
if not GAME.exists(): raise SystemExit('Set NEOFORGE_MAPPED_JAR to a Minecraft 1.21.1 + NeoForge 21.1.252 mapped development jar.')
with zipfile.ZipFile(GAME) as z:
    if '21.1.252' not in z.read('META-INF/neoforge.mods.toml').decode(): raise SystemExit('Wrong cached NeoForge API version')
from classpath import libraries
libs=[GAME,*libraries()]
cp=os.pathsep.join(map(str,libs))
build=ROOT/'build'
build.mkdir(exist_ok=True)
sources=sorted((ROOT/'src/main/java').rglob('*.java'))
jar=build/'bass-cannon-1.1.2-neoforge-1.21.1.jar'
with TemporaryDirectory(prefix='compile-', dir=build) as directory:
    scratch=Path(directory)
    classes=scratch/'classes'
    classes.mkdir()
    args=['--release','21','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,sources)]
    arg_file=scratch/'javac.args'
    arg_file.write_text('\n'.join('"'+a.replace('\\','\\\\').replace('"','\\"')+'"' for a in args))
    subprocess.run(['javac','@'+str(arg_file)],check=True)
    staged=scratch/jar.name
    with zipfile.ZipFile(staged,'w',compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nImplementation-Title: Bass Cannon\nImplementation-Version: 1.1.2\n\n')
        for folder in [classes,ROOT/'src/main/resources']:
            for p in sorted(folder.rglob('*')):
                if p.is_file():
                    z.write(p,p.relative_to(folder).as_posix())
    staged.replace(jar)
print(jar)
print('SHA-256:',hashlib.sha256(jar.read_bytes()).hexdigest())
