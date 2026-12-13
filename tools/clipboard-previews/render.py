#!/usr/bin/env python3
"""Render clipboard previews and compare the full screens against reviewed PNGs."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parents[1]
OUTPUT = ROOT / "build/compose-previews"
BASELINES = TOOLS / "baselines"

HEADER = """<!doctype html>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Clipboard previews</title>
<style>
body { margin: 2rem auto; padding: 0 1rem; max-width: 900px; font: 16px system-ui;
       background: #eef0f4; color: #202633 }
nav { display: flex; flex-wrap: wrap; gap: .6rem 1rem }
a { color: #3b46a0 }
section { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem }
figure { margin: 0; min-width: 0 }
figcaption { margin-bottom: .5rem }
img { display: block; width: 100%; background: white; box-shadow: 0 1px 6px #17204022 }
h2 { margin: 2rem 0 .75rem; font-size: 1.2rem }
aside { display: grid; grid-template-columns: repeat(auto-fit,minmax(260px,1fr)); gap: 1rem }
</style>
<h1>Clipboard previews</h1>
<p>unstableDebug · Select a screenshot to see it at full resolution.</p>
"""


def figure(path, label):
    src = os.path.relpath(path, OUTPUT)
    return (f'<figure><figcaption>{label}</figcaption><a href="{src}">'
            f'<img loading="lazy" src="{src}" alt="{label}"></a></figure>')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--record", action="store_true", help="replace full-screen baselines")
    args = parser.parse_args()
    subprocess.run(["./gradlew", "-I", str(TOOLS / "init.gradle"), "composePreviewRender",
                    "--preview", "*Clipboard*"], cwd=ROOT, check=True)

    write_gallery(args.record)


def write_gallery(record):
    manifest = json.loads((OUTPUT / "previews.json").read_text())
    screens = {}
    components = []
    for preview in manifest["previews"]:
        name = preview["functionName"]
        if not name.startswith("Clipboard"):
            continue
        title = name.removeprefix("Clipboard").removeprefix("Browser").removesuffix("Preview")
        label = re.sub(r"(?<=[a-z])(?=[A-Z])", " ", title)
        for capture in preview["captures"]:
            path = OUTPUT / capture["renderOutput"]
            if not path.is_file():
                raise SystemExit(f"Missing render: {path}")
            warnings = path.with_suffix(".png.warnings.json")
            moving = warnings.exists() and json.loads(warnings.read_text()).get("unsettledCaptures")
            if name.startswith("ClipboardBrowser") or name == "ClipboardCleanupSelectedPreview":
                if moving and record:
                    raise SystemExit(f"Cannot record {name} while it is still animating")
                if name in screens:
                    raise SystemExit(f"Use a distinct function name for each screen: {name}")
                screens[name] = (label, path, moving)
            else:
                components.append(figure(path, label + (" · captured in motion" if moving else "")))

    missing = {p.stem for p in BASELINES.glob("*.png")} - screens.keys()
    if missing or not screens:
        raise SystemExit(f"Missing screens: {sorted(missing)}")
    if record:
        BASELINES.mkdir(exist_ok=True)
        for name, (_, path, _) in screens.items():
            shutil.copyfile(path, BASELINES / f"{name}.png")

    nav = []
    rows = []
    for name, (label, current, moving) in screens.items():
        baseline = BASELINES / f"{name}.png"
        nav.append(f'<a href="#{name}">{label}</a>')
        before = figure(baseline, "Baseline") if baseline.exists() else "<p>No baseline yet</p>"
        after = figure(current, "Current · captured in motion" if moving else "Current")
        rows.append(f'<h2 id="{name}">{label}</h2><section>{before}{after}</section>')
    gallery = OUTPUT / "clipboard.html"
    gallery.write_text(HEADER + "<nav>" + "".join(nav) + '<a href="#components">Components</a></nav>'
                       + "".join(rows) + '<h2 id="components">Components</h2><aside>'
                       + "".join(components) + "</aside>", encoding="utf-8")
    print(f"{len(screens)} screens, {len(components)} other previews · {gallery.as_uri()}")


if __name__ == "__main__":
    main()
