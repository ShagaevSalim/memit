"""Convert the supplied simple SVG strokes and embedded smiley to Android resources."""
from pathlib import Path
from xml.etree import ElementTree as ET
import base64
import re

root = Path(__file__).resolve().parents[1]
out = root / "android/app/src/main/res/drawable"
out.mkdir(parents=True, exist_ok=True)
ns = "{http://www.w3.org/2000/svg}"
for name in ("camera", "photos", "friends", "settings", "memit"):
    svg = ET.parse(root / "icons" / f"{name}.svg").getroot()
    _, _, width, height = map(float, svg.attrib["viewBox"].split())
    paths = []
    for path in svg.findall(f".//{ns}path"):
        a = path.attrib
        attrs = [f'android:pathData="{a["d"]}"']
        if "stroke" in a:
            attrs += [f'android:strokeColor="{a["stroke"]}"',
                      f'android:strokeWidth="{a.get("stroke-width", "1")}"',
                      'android:fillColor="@android:color/transparent"',
                      'android:strokeLineCap="round"',
                      'android:strokeLineJoin="round"']
        else:
            attrs.append(f'android:fillColor="{a.get("fill", "#26231E")}"')
        paths.append("    <path " + " ".join(attrs) + "/>")
    xml = (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" '
           f'android:width="{width:g}dp" android:height="{height:g}dp" '
           f'android:viewportWidth="{width:g}" android:viewportHeight="{height:g}">\n'
           + "\n".join(paths) + "\n</vector>\n")
    (out / f"ic_{name}_figma.xml").write_text(xml, encoding="utf-8")

smiley = (root / "icons/smiley.svg").read_text(encoding="utf-8")
match = re.search(r"data:image/png;base64,([A-Za-z0-9+/=]+)", smiley)
if match:
    (out / "smiley_figma.png").write_bytes(base64.b64decode(match.group(1)))
