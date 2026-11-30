#!/usr/bin/env python3
"""Embed the showcase item modules in Psychiatryk Roles."""
import argparse
import json
from pathlib import Path
import tomllib
from zipfile import ZipFile, ZIP_DEFLATED

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("roles", type=Path)
parser.add_argument("camera", type=Path)
parser.add_argument("output", type=Path)
parser.add_argument("--confetti", type=Path, required=True)
parser.add_argument("--hammer", type=Path)
parser.add_argument("--train", type=Path)
args = parser.parse_args()

metadata_path = "META-INF/jarjar/metadata.json"
manifest_path = "META-INF/neoforge.mods.toml"
modules = [
    (args.camera, "evidence_camera", "evidence-camera"),
    (args.confetti, "psychiatryk_confetti", "confetti-wand"),
]

if args.hammer is not None:
    modules.append((args.hammer, "pneumatic_hammer", "pneumatic-hammer"))

if args.train is not None:
    modules.append((args.train, "psychiatryk_train", "train-whistle"))

with ZipFile(args.roles) as roles:
    mod_ids = {mod["modId"] for mod in tomllib.loads(roles.read(manifest_path).decode())["mods"]}
    if "psychiatryk_roles" not in mod_ids:
        raise SystemExit("Expected a Psychiatryk Roles JAR.")
    metadata = json.loads(roles.read(metadata_path)) if metadata_path in roles.namelist() else {"jars": []}
    skip = {metadata_path}
    embedded = {}
    for module, mod_id, artifact in modules:
        if mod_id in mod_ids:
            raise SystemExit(f"The base already declares {mod_id} directly.")
        with ZipFile(module) as jar:
            mods = tomllib.loads(jar.read(manifest_path).decode())["mods"]
            version = next(mod["version"] for mod in mods if mod["modId"] == mod_id)
        path = f"META-INF/jarjar/{artifact}-{version}.jar"
        identifier = {"group": "pl.aridlin.psychiatryk", "artifact": artifact}
        skip.update(entry["path"] for entry in metadata["jars"] if entry["identifier"] == identifier)
        metadata["jars"] = [entry for entry in metadata["jars"] if entry["identifier"] != identifier]
        metadata["jars"].append({
            "identifier": identifier,
            "version": {"range": f"[{version}]", "artifactVersion": version},
            "path": path,
            "isObfuscated": False,
        })
        skip.add(path)
        embedded[path] = module.read_bytes()

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, "x", compression=ZIP_DEFLATED) as result:
        for entry in roles.infolist():
            if entry.filename not in skip:
                result.writestr(entry, roles.read(entry))
        result.writestr(metadata_path, json.dumps(metadata, indent=2) + "\n")
        for path, contents in embedded.items():
            result.writestr(path, contents)
