#!/usr/bin/env python3
"""Embed a built Evidence Camera module in Psychiatryk Roles using NeoForge Jar-in-Jar."""
import argparse
import json
from pathlib import Path
import tomllib
from zipfile import ZipFile, ZIP_DEFLATED

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("roles", type=Path)
parser.add_argument("camera", type=Path)
parser.add_argument("output", type=Path)
args = parser.parse_args()

metadata_path = "META-INF/jarjar/metadata.json"
manifest_path = "META-INF/neoforge.mods.toml"
identifier = {"group": "pl.aridlin.psychiatryk", "artifact": "evidence-camera"}

with ZipFile(args.roles) as roles, ZipFile(args.camera) as camera:
    roles_mods = tomllib.loads(roles.read(manifest_path).decode())["mods"]
    if not any(mod["modId"] == "psychiatryk_roles" for mod in roles_mods):
        raise SystemExit("Expected a Psychiatryk Roles JAR.")
    if any(mod["modId"] == "evidence_camera" for mod in roles_mods):
        raise SystemExit("The base already declares Evidence Camera directly.")
    camera_mods = tomllib.loads(camera.read(manifest_path).decode())["mods"]
    mod = next(mod for mod in camera_mods if mod["modId"] == "evidence_camera")
    version = mod["version"]
    camera_path = f"META-INF/jarjar/evidence-camera-{version}.jar"
    metadata = json.loads(roles.read(metadata_path)) if metadata_path in roles.namelist() else {"jars": []}
    replaced = {item["path"] for item in metadata["jars"] if item["identifier"] == identifier}
    metadata["jars"] = [item for item in metadata["jars"] if item["identifier"] != identifier]
    metadata["jars"].append({
        "identifier": identifier,
        "version": {"range": f"[{version}]", "artifactVersion": version},
        "path": camera_path,
        "isObfuscated": False,
    })
    skip = {metadata_path, camera_path, *replaced}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, "x", compression=ZIP_DEFLATED) as result:
        for entry in roles.infolist():
            if entry.filename not in skip:
                result.writestr(entry, roles.read(entry))
        result.writestr(metadata_path, json.dumps(metadata, indent=2) + "\n")
        result.writestr(camera_path, args.camera.read_bytes())
