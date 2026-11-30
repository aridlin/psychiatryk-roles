"""Insert the Bass Cannon module into a Psychiatryk Roles JAR."""
import argparse
import json
import tomllib
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

METADATA = 'META-INF/jarjar/metadata.json'
MODS = 'META-INF/neoforge.mods.toml'
ARTIFACT = {'group': 'pl.aridlin.psychiatryk', 'artifact': 'bass-cannon'}


def combine(source: Path, cannon: Path, destination: Path) -> None:
    with ZipFile(cannon) as module:
        if module.testzip() is not None:
            raise ValueError('The Bass Cannon JAR is corrupt')
        declared = tomllib.loads(module.read(MODS).decode())
        version = next((m['version'] for m in declared['mods'] if m['modId'] == 'psychiatryk_bass'), None)
        if not version:
            raise ValueError('The module does not declare psychiatryk_bass')
    with ZipFile(source) as base:
        declared = tomllib.loads(base.read(MODS).decode())
        ids = {m['modId'] for m in declared['mods']}
        if 'psychiatryk_roles' not in ids or 'psychiatryk_bass' in ids:
            raise ValueError('Expected a Roles JAR without Bass Cannon classes at its root')
        metadata = json.loads(base.read(METADATA)) if METADATA in base.namelist() else {'jars': []}
        embedded = metadata['jars']
        removed = {module['path'] for module in embedded if module['identifier'] == ARTIFACT}
        path = f'META-INF/jarjar/bass-cannon-{version}.jar'
        if path in base.namelist() and path not in removed:
            raise ValueError(f'The path {path} is already used by another module')
        metadata['jars'] = [module for module in embedded if module['identifier'] != ARTIFACT]
        metadata['jars'].append({'identifier': ARTIFACT, 'path': path,
            'version': {'range': f'[{version}]', 'artifactVersion': version}, 'isObfuscated': False})
        with ZipFile(destination, 'x', ZIP_DEFLATED) as result:
            for original in base.infolist():
                if original.filename != METADATA and original.filename not in removed:
                    result.writestr(original, base.read(original))
            result.write(cannon, path)
            result.writestr(METADATA, json.dumps(metadata, indent=2) + '\n')
    with ZipFile(destination) as result:
        if result.testzip() is not None or len(result.namelist()) != len(set(result.namelist())):
            raise ValueError('The combined JAR failed its archive check')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('roles', type=Path)
    parser.add_argument('cannon', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    combine(args.roles,args.cannon,args.output)
