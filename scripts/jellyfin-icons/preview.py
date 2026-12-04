"""A sheet of every adaptive launcher icon, upstream's beside Finlist's, as a launcher shows them: background and
foreground at 108 dp, the centre 72 dp masked to a circle. Handles the subset of VectorDrawable these icons use."""

import base64
import subprocess
import xml.etree.ElementTree as ET

RES = "androidApp/src/main/res"
A = "{http://schemas.android.com/apk/res/android}"
AAPT = "{http://schemas.android.com/aapt}"
SIZE = 216  # px for the 72 dp a launcher shows


class Resources:
    def __init__(self, root):
        self.root = root / RES
        self.colors = {c.get("name"): c.text for c in ET.parse(self.root / "values/colors.xml").getroot().iter("color")}

    def find(self, kind, name):
        for folder in (kind, f"{kind}-nodpi", f"{kind}-anydpi-v26"):
            for ext in (".xml", ".webp", ".png"):
                path = self.root / folder / f"{name}{ext}"
                if path.exists():
                    return path
        raise FileNotFoundError(f"@{kind}/{name}")

    def colour(self, value):
        if value.startswith("@color/"):
            return self.colour(self.colors[value[7:]])
        if value == "@android:color/transparent":
            return "none", 0
        v = value.lstrip("#")
        return ("#" + v[2:], int(v[:2], 16) / 255) if len(v) == 8 else ("#" + v, 1)

    def gradient(self, el, gid):
        g = el.find(".//gradient")
        stops = ""
        for item in g.iter("item"):
            c, o = self.colour(item.get(A + "color"))
            stops += f'<stop offset="{item.get(A + "offset")}" stop-color="{c}" stop-opacity="{o}"/>'
        if g.get(A + "type") == "radial":
            return (
                f'<radialGradient id="{gid}" gradientUnits="userSpaceOnUse" cx="{g.get(A + "centerX")}" '
                f'cy="{g.get(A + "centerY")}" r="{g.get(A + "gradientRadius")}">{stops}</radialGradient>'
            )
        return (
            f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{g.get(A + "startX")}" '
            f'y1="{g.get(A + "startY")}" x2="{g.get(A + "endX")}" y2="{g.get(A + "endY")}">{stops}</linearGradient>'
        )

    def vector_body(self, el, defs):
        out = []
        for child in el:
            if child.tag == "group":
                px, py = float(child.get(A + "pivotX", 0)), float(child.get(A + "pivotY", 0))
                sx, sy = child.get(A + "scaleX", "1"), child.get(A + "scaleY", "1")
                tx, ty = child.get(A + "translateX", "0"), child.get(A + "translateY", "0")
                transform = f"translate({tx},{ty}) translate({px},{py}) scale({sx},{sy}) translate({-px},{-py})"
                out.append(f'<g transform="{transform}">{self.vector_body(child, defs)}</g>')
            elif child.tag == "path":
                attrs = [f'd="{child.get(A + "pathData")}"']
                for key, svg in (("fillColor", "fill"), ("strokeColor", "stroke")):
                    attr = child.find(f'{AAPT}attr[@name="android:{key}"]')
                    if attr is not None:
                        gid = f"g{len(defs)}"
                        defs.append(self.gradient(attr, gid))
                        attrs.append(f'{svg}="url(#{gid})"')
                    elif child.get(A + key):
                        c, o = self.colour(child.get(A + key))
                        attrs.append(f'{svg}="{c}" {svg}-opacity="{o}"')
                    else:
                        attrs.append(f'{svg}="none"')
                if child.get(A + "strokeWidth"):
                    attrs.append(f'stroke-width="{child.get(A + "strokeWidth")}"')
                out.append(f"<path {' '.join(attrs)}/>")
        return "".join(out)

    def layer(self, ref):
        """SVG drawing a drawable reference over a 108x108 box."""
        kind, name = ref.lstrip("@").split("/")
        path = self.find(kind, name)
        if path.suffix != ".xml":
            data = base64.b64encode(path.read_bytes()).decode()
            mime = "image/webp" if path.suffix == ".webp" else "image/png"
            return f'<image href="data:{mime};base64,{data}" width="108" height="108" preserveAspectRatio="none"/>'
        el = ET.parse(path).getroot()
        if el.tag == "inset":
            inset = float(el.get(A + "inset").rstrip("%")) / 100 * 108
            scale = (108 - 2 * inset) / 108
            return f'<g transform="translate({inset},{inset}) scale({scale})">{self.layer(el.get(A + "drawable"))}</g>'
        if el.tag == "shape":
            c, o = self.colour(el.find("solid").get(A + "color"))
            return f'<rect width="108" height="108" fill="{c}" fill-opacity="{o}"/>'
        if el.tag == "vector":
            vw, vh = el.get(A + "viewportWidth"), el.get(A + "viewportHeight")
            defs = []
            body = self.vector_body(el, defs)
            return (
                f'<svg width="108" height="108" viewBox="0 0 {vw} {vh}" preserveAspectRatio="none">'
                f'<defs>{"".join(defs)}</defs>{body}</svg>'
            )
        raise ValueError(f"unsupported drawable {path}")

    def icon(self, name, out):
        el = ET.parse(self.find("mipmap", name)).getroot()
        background = self.layer(el.find("background").get(A + "drawable"))
        foreground = self.layer(el.find("foreground").get(A + "drawable"))
        svg = (
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="{SIZE}" height="{SIZE}">'
            f'<defs><clipPath id="c"><circle cx="54" cy="54" r="36"/></clipPath></defs>'
            f'<g clip-path="url(#c)">{background}{foreground}</g></svg>'
        )
        out.with_suffix(".svg").write_text(svg)
        subprocess.run(["rsvg-convert", str(out.with_suffix(".svg")), "-o", str(out)], check=True)
        return str(out)


def run(src, dest, work):
    tiles = work / "launchers"
    tiles.mkdir(parents=True, exist_ok=True)
    upstream, finlist = Resources(src), Resources(dest)
    names = sorted(p.stem for p in (dest / RES / "mipmap-anydpi-v26").glob("ic_launcher*.xml"))
    pairs = []
    for name in names:
        pair = [upstream.icon(name, tiles / f"{name}_upstream.png"), finlist.icon(name, tiles / f"{name}_finlist.png")]
        tile = tiles / f"{name}.png"
        subprocess.run(["magick", *pair, "-background", "#2b2b2b", "-splice", "8x0", "+append", str(tile)], check=True)
        pairs.append(str(tile))
    sheet = work / "launchers.png"
    subprocess.run(
        ["magick", "montage", *pairs, "-tile", "4x", "-geometry", "+10+10", "-background", "#2b2b2b", str(sheet)],
        check=True,
    )
    print(f"preview: {sheet} (upstream left, Finlist right; in order {', '.join(names)})")
