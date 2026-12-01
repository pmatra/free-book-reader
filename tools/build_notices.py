import hashlib
import html
import io
import json
from pathlib import Path
import re
import sys
import zipfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
manifest, output = map(Path, sys.argv[1:])
output.mkdir(parents=True, exist_ok=True)
texts = {}
components = []

def add_text(label, raw):
    body = raw.decode("utf-8-sig", errors="replace").strip()
    if not body:
        return None
    key = hashlib.sha256(body.encode()).hexdigest()
    texts.setdefault(key, (label, body))
    return key

def licenses(archive, refs):
    names = set(archive.namelist())
    if {"third_party_licenses.json", "third_party_licenses.txt"} <= names:
        data = archive.read("third_party_licenses.txt")
        for name, span in json.loads(archive.read("third_party_licenses.json")).items():
            start, size = span["start"], span["length"]
            assert 0 <= start < start + size <= len(data), name
            refs.add((name, add_text(name, data[start:start + size])))
    for name in sorted(names):
        basename = name.rsplit("/", 1)[-1]
        if re.match(r"^(?:licen[sc]e|notice|copyright|copying)(?:$|[._-])", basename, re.I):
            if not name.endswith((".class", ".json")):
                key = add_text(basename, archive.read(name))
                if key:
                    refs.add((basename, key))
        elif name.endswith(".jar"):
            with zipfile.ZipFile(io.BytesIO(archive.read(name))) as jar:
                licenses(jar, refs)

apache = add_text("Apache License 2.0", (root / "licenses/Apache-2.0.txt").read_bytes())
for artifact in json.loads(manifest.read_text()):
    coordinate, path = artifact["id"], Path(artifact["path"])
    refs = set()
    pom_dir = path.parent.parent
    declared = []
    for pom in pom_dir.glob("*/*.pom"):
        for tag in ET.parse(pom).getroot().findall("{*}licenses/{*}license"):
            item = " ".join((tag.findtext("{*}name") or "", tag.findtext("{*}url") or "")).strip()
            if item and item not in declared:
                declared.append(item)
            if "apache" in item.lower() and "2" in item:
                refs.add(("Apache License 2.0", apache))
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as z:
            licenses(z, refs)
    components.append((coordinate, declared, sorted(refs)))
    print("LICENSE INVENTORY", coordinate, declared, len(refs))

def esc(value):
    return html.escape(value)

parts = ["<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width, initial-scale=1'>",
         "<title>Free Book Reader licenses</title><style>body{font:16px sans-serif;max-width:64em;margin:1em auto;padding:0 1em}pre{white-space:pre-wrap;overflow-wrap:anywhere}summary{padding:.6em 0}a{overflow-wrap:anywhere}</style>",
         "<h1>Licenses and notices</h1>"]
for title, file in [("Free Book Reader", "LICENSE"), ("Third-party notices", "THIRD_PARTY_NOTICES.md"), ("Read Aloud", "licenses/Read-Aloud-MIT.txt")]:
    parts.append(f"<h2>{title}</h2><pre>{esc((root/file).read_text())}</pre>")
parts.append("<h2>Bundled components</h2>")
for coordinate, declared, refs in sorted(components):
    parts.append(f"<details><summary>{esc(coordinate)}</summary><p>{esc(' / '.join(declared))}</p>")
    for label, key in refs:
        if key:
            parts.append(f'<div><a href="#n{key}">{esc(label)}</a></div>')
    parts.append("</details>")
for key, (title, body) in texts.items():
    parts.append(f'<section id="n{key}"><h3>{esc(title)}</h3><pre>{esc(body)}</pre></section>')
(output/"licenses.html").write_text("\n".join(parts), encoding="utf-8")
