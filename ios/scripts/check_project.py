"""Checks what plutil can't: that ids in the project resolve and the files it names exist. Run from ios/."""
import json, os, re, subprocess, sys

def plist(path):
    return json.loads(subprocess.check_output(["plutil", "-convert", "json", "-o", "-", path]))

project = plist("Rep.xcodeproj/project.pbxproj")
objects, errors, used = project["objects"], [], {project["rootObject"]}

def walk(owner, value):
    if isinstance(value, dict):
        for v in value.values(): walk(owner, v)
    elif isinstance(value, list):
        for v in value: walk(owner, v)
    elif isinstance(value, str) and re.fullmatch(r"[0-9A-F]{24}", value):
        used.add(value)
        if value not in objects: errors.append(f"{owner} points to missing {value}")

for key, o in objects.items():
    walk(key, {k: v for k, v in o.items() if k != "attributes"})
    if o["isa"] == "PBXFileSystemSynchronizedRootGroup" and not os.path.isdir(o["path"]): errors.append("no folder " + o["path"])
    if o["isa"] == "PBXFileReference" and o["sourceTree"] == "SOURCE_ROOT" and not os.path.exists(o["path"]): errors.append("no file " + o["path"])
    if o["isa"] == "XCLocalSwiftPackageReference" and not os.path.exists(o["relativePath"] + "/Package.swift"): errors.append("no package " + o["relativePath"])
    if o["isa"] == "XCBuildConfiguration":
        for k in ("INFOPLIST_FILE", "CODE_SIGN_ENTITLEMENTS"):
            f = o["buildSettings"].get(k)
            if f and not os.path.exists(f): errors.append("no file " + f)
errors += [f"unused object {k}" for k in objects if k not in used]

resources = {os.path.basename(o["path"]) for o in objects.values() if o["isa"] == "PBXFileReference"}
errors += [f"font not bundled: {f}" for f in plist("Config/Rep-Info.plist")["UIAppFonts"] if f not in resources]

for root, _, files in os.walk("Rep/Assets.xcassets"):
    if "Contents.json" not in files: errors.append("no Contents.json in " + root); continue
    for image in json.load(open(os.path.join(root, "Contents.json"))).get("images", []):
        if image.get("filename") not in files: errors.append(f"no image {image.get('filename')} in {root}")

print("\n".join(errors) or f"project: {len(objects)} objects, all references resolve")
sys.exit(bool(errors))
