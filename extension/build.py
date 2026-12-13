#!/usr/bin/env python3
"""Builds the Quado extension for every browser from one source (extension/src).

    python3 extension/build.py            -> extension/dist/
      quado-chrome-<v>.zip    Chrome Web Store (also installs in Brave, Vivaldi, Arc, Opera)
      quado-edge-<v>.zip      Edge Add-ons (the same build without the key; Edge gives its own id)
      quado-firefox-<v>.zip   Firefox Add-ons (event page background, sidebar instead of side panel)
      chrome/ and firefox/    unpacked, for "Load unpacked" and about:debugging while testing

The Chrome Web Store item keeps the id in manifest "key" when the first upload includes key.pem
(~/.config/quado/extension-key.pem, never in the repo); later uploads drop "key". Safari is built on
a Mac from the Firefox folder with `xcrun safari-web-extension-converter` (docs/browser-extension.md).
"""
import json, os, shutil, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
SRC, DIST = os.path.join(HERE, "src"), os.path.join(HERE, "dist")
base = json.load(open(os.path.join(SRC, "manifest.json")))
v = base["version"]

def tree(name, manifest):
    out = os.path.join(DIST, name)
    shutil.rmtree(out, ignore_errors=True)
    shutil.copytree(SRC, out, ignore=shutil.ignore_patterns("manifest.json"))
    json.dump(manifest, open(os.path.join(out, "manifest.json"), "w"), indent=2)
    return out

def zipped(folder, name):
    path = os.path.join(DIST, name)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for root, _, files in os.walk(folder):
            for f in sorted(files):
                full = os.path.join(root, f)
                z.write(full, os.path.relpath(full, folder))
    return path

os.makedirs(DIST, exist_ok=True)
chrome = dict(base)
tree("chrome", chrome)
store = {k: v2 for k, v2 in base.items() if k != "key"}
zipped(tree("chrome-store", store), f"quado-chrome-{v}.zip")
zipped(os.path.join(DIST, "chrome-store"), f"quado-edge-{v}.zip")

ff = {k: v2 for k, v2 in base.items() if k not in ("key", "side_panel")}
ff["background"] = {"scripts": ["background.js"]}
ff["permissions"] = [p for p in base["permissions"] if p != "sidePanel"]
ff["sidebar_action"] = {"default_panel": "panel.html", "default_title": "Quado today", "default_icon": "icons/icon32.png"}
ff["browser_specific_settings"] = {"gecko": {"id": "browser-extension@quadoai.com", "strict_min_version": "128.0",
                                              "data_collection_permissions": {"required": ["none"]}}}
zipped(tree("firefox", ff), f"quado-firefox-{v}.zip")
shutil.rmtree(os.path.join(DIST, "chrome-store"))
for f in sorted(os.listdir(DIST)): print(f)
