"""Vector assets: the launcher, monochrome and notification glyphs, the stroked colour alternates, Aurum, Zenith and
the desktop logo.svg."""

import re

from glyph import NEW, OLD_D, WIDTH, fmt

DRAWABLE = "androidApp/src/main/res/drawable"
# Where upstream's artwork puts the 30x32 glyph in its other coordinate systems.
G1000 = dict(scale=24.3, ox=128.65, oy=112.1)  # 1000-unit Aurum, Zenith and desktop logo
G1024 = dict(scale=21.4, ox=192.3, oy=164.2)  # 1024-unit Gradient sources and monochrome icon


def replace_once(pattern, repl, text):
    new, count = re.subn(pattern, repl, text, count=1)
    if count != 1:
        raise SystemExit(f"upstream's artwork changed: no match for {pattern!r}")
    return new


def logo_svg(color):
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 1000" width="1000" height="1000">\n'
        f'    <path d="{fmt(NEW, **G1000, digits=2)}"\n'
        f'          fill="none" stroke="{color}" stroke-width="{WIDTH * G1000["scale"]:g}"/>\n'
        "</svg>\n"
    )


def run(src, dest, work):
    # The 30x32 stroked glyphs: swap the path.
    for name, path in (
        ("ic_launcher_foreground.xml", fmt(NEW)),
        ("ic_launcher_monochrome.xml", fmt(NEW)),
        ("ic_notification.xml", fmt(NEW, 1, 2.2, 1.537)),
    ):
        rel = f"{DRAWABLE}/{name}"
        text = replace_once(r'android:pathData="[^"]*"', f'android:pathData="{path}"', (src / rel).read_text())
        (dest / rel).write_text(text)

    # Alternates that stroke upstream's 30x32 glyph unchanged, in their own colour (Deep Teal, Ember, Plus, ...).
    alternates = []
    for path_in in sorted((src / DRAWABLE).glob("app_icon_*.xml")):
        text = path_in.read_text()
        if f'android:pathData="{OLD_D}"' in text:
            rel = f"{DRAWABLE}/{path_in.name}"
            (dest / rel).write_text(text.replace(f'android:pathData="{OLD_D}"', f'android:pathData="{fmt(NEW)}"'))
            alternates.append(path_in.name.removeprefix("app_icon_").removesuffix("_adaptive_foreground.xml"))

    # Aurum and Zenith fill an outline of the glyph; the new glyph is a stroke of the same width instead.
    stroke_1000 = f'android:strokeWidth="{WIDTH * G1000["scale"]:g}"'
    path = fmt(NEW, **G1000, digits=2)
    for variant in ("aurum_dark", "aurum_light", "zenith_black", "zenith_white"):
        rel = f"{DRAWABLE}/app_icon_{variant}_foreground.xml"
        text = (src / rel).read_text()
        if '<aapt:attr name="android:fillColor">' in text:
            text = replace_once(
                r'<path android:pathData="[^"]*">',
                f'<path\n            android:fillColor="#00000000"\n            android:pathData="{path}"\n'
                f"            {stroke_1000}>",
                text,
            )
            text = replace_once(r'<aapt:attr name="android:fillColor">', '<aapt:attr name="android:strokeColor">', text)
        else:
            text = replace_once(
                r'android:fillColor="(#\w+)"\n(\s*)android:pathData="[^"]*"',
                rf'android:fillColor="#00000000"\n\2android:pathData="{path}"\n\2android:strokeColor="\1"\n'
                rf"\2{stroke_1000}",
                text,
            )
        (dest / rel).write_text(text)

    rel = f"{DRAWABLE}/app_icon_gradient_monochrome.xml"
    text = replace_once(
        r'<path android:fillColor="#FF000000" android:pathData="[^"]*"',
        f'<path android:fillColor="#00000000" android:strokeColor="#FF000000" '
        f'android:strokeWidth="{WIDTH * G1024["scale"]:g}" android:pathData="{fmt(NEW, **G1024, digits=2)}"',
        (src / rel).read_text(),
    )
    (dest / rel).write_text(text)

    (dest / "desktopApp/src/desktopMain/resources/logo.svg").write_text(logo_svg("#FEFEFE"))
    print(f"vectors: launcher, monochrome, notification, {', '.join(alternates)}, Aurum, Zenith and desktop logo.svg")
