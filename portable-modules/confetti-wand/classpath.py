from pathlib import Path
import json

def libraries():
    prism=Path.home()/'.local/share/PrismLauncher'
    found=[]
    for meta in ['net.minecraft/1.21.1.json','net.neoforged/21.1.252.json']:
        for library in json.loads((prism/'meta'/meta).read_text())['libraries']:
            name=library['name'];parts=name.split(':')
            if parts[0]=='net.neoforged' and parts[1]=='neoforge':continue
            if len(parts)<3:continue
            artifact=library.get('downloads',{}).get('artifact')
            if not artifact:continue
            suffix='-'+parts[3] if len(parts)>3 else ''
            relative=artifact.get('path',f"{parts[0].replace('.','/')}/{parts[1]}/{parts[2]}/{parts[1]}-{parts[2]}{suffix}.jar")
            p=prism/'libraries'/relative
            if p.exists():found.append(p)
    return list(dict.fromkeys(found))
