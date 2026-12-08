#!/usr/bin/env python3
"""Cuts the CATACLYSM trailer from the filmed scenes, the original score and the mod's own sound effects."""
import os, subprocess
from PIL import Image, ImageDraw, ImageFont, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.join(HERE, "raw2")
WORK = os.path.join(HERE, "work")
SND = "/home/claude/cataclysm/src/main/resources/assets/cataclysmx/sounds"
W, H, FPS = 1920, 1080, 30
BAR_H = 138  # 2.39:1 letterbox
os.makedirs(WORK, exist_ok=True)

ANTON = "/usr/share/fonts/truetype/google-fonts/ofl/anton/Anton-Regular.ttf"
LIGHT = "/usr/share/fonts/opentype/inter/Inter-Light.otf"
THIN = "/usr/share/fonts/opentype/inter/Inter-ExtraLight.otf"


def run(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode:
        print(" ".join(cmd))
        print(r.stderr[-3000:])
        raise SystemExit(1)


# ------------------------------------------------------------------ picture segments
# (kind, source, in, out)  kind: clip | black | title
SEGMENTS = [
    ("black", None, 0, 2.2),
    ("clip", "scene0", 0.0, 7.0),      # 2.2  overture
    ("clip", "scene1", 1.0, 5.51),     # 9.2  bunker corridor
    ("clip", "scene2", 0.5, 3.93),     # 13.71 the silo door opens (build)
    ("title", None, 0, 2.26),          # 17.14 drop: CATACLYSM
    ("clip", "scene2", 3.9, 10.0),     # 19.4 looking down the shaft, ignition, launch
    ("clip", "scene3", 0.6, 11.6),     # 25.5 destruction
    ("clip", "scene4", 1.5, 4.0),      # 36.5 smoke screen
    ("clip", "scene5", 1.0, 5.9),      # 39.0 elevator
    ("clip", "scene6", 0.0, 17.81),    # 43.9 the nuke (flash on the drop at 44.57)
    ("words", None, 0, 3.43),          # 61.71 four words on the beat
    ("outro", None, 0, 14.0),          # 65.14 end title
]
FADE_IN = {1: 1.4}
FADE_OUT = {9: 0.0}


def font(path, size):
    return ImageFont.truetype(path, size)


def spaced(draw, xy, text, fnt, fill, spacing, anchor_center=True):
    widths = [draw.textlength(c, font=fnt) for c in text]
    total = sum(widths) + spacing * (len(text) - 1)
    x, y = xy
    if anchor_center:
        x -= total / 2
    for c, w in zip(text, widths):
        draw.text((x, y), c, font=fnt, fill=fill, anchor="lm")
        x += w + spacing


def card(path, lines, bg=None):
    im = bg.copy() if bg is not None else Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for (text, fpath, size, y, spacing, alpha) in lines:
        spaced(d, (W / 2, y), text, font(fpath, size), (235, 235, 230, alpha), spacing)
    im.save(path)


def still_clip(png, dur, out, zoom=0.0, fade_in=0.0, fade_out=0.0):
    frames = int(round(dur * FPS))
    vf = [f"scale={W}:{H}"]
    if zoom:
        vf = [f"scale={W * 2}:{H * 2}", f"zoompan=z='1+{zoom}*on/{frames}':d={frames}:s={W}x{H}:fps={FPS}:x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'"]
    if fade_in:
        vf.append(f"fade=in:st=0:d={fade_in}")
    if fade_out:
        vf.append(f"fade=out:st={dur - fade_out}:d={fade_out}")
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-loop", "1", "-framerate", str(FPS), "-i", png, "-frames:v", str(frames),
           "-vf", ",".join(vf), "-c:v", "libx264", "-crf", "12", "-preset", "medium", "-pix_fmt", "yuv420p", "-r", str(FPS), out]
    run(cmd)


def build_segments():
    outs = []
    t = 0.0
    starts = []
    for i, (kind, src, a, b) in enumerate(SEGMENTS):
        dur = b - a
        starts.append(t)
        out = os.path.join(WORK, f"seg{i:02d}.mp4")
        if kind == "clip":
            vf = [f"scale={W}:{H}:flags=lanczos", f"fps={FPS}"]
            if i in FADE_IN:
                vf.append(f"fade=in:st=0:d={FADE_IN[i]}")
            run(["ffmpeg", "-y", "-loglevel", "error", "-ss", str(a), "-t", str(dur), "-i", os.path.join(RAW, src + ".mp4"),
                 "-vf", ",".join(vf), "-an", "-c:v", "libx264", "-crf", "12", "-preset", "medium", "-pix_fmt", "yuv420p", out])
        elif kind == "black":
            run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", f"color=c=black:s={W}x{H}:r={FPS}:d={dur}",
                 "-c:v", "libx264", "-crf", "12", "-pix_fmt", "yuv420p", out])
        elif kind == "title":
            png = os.path.join(WORK, "title.png")
            card(png, [("CATACLYSM", ANTON, 190, H / 2 - 10, 34, 255)], Image.new("RGBA", (W, H), (0, 0, 0, 255)))
            still_clip(png, dur, out, zoom=0.06, fade_out=0.25)
        elif kind == "words":
            parts = []
            words = ["VOLUMETRIC SMOKE", "REAL CRATERS", "MISSILE SILOS", "BUNKERS"]
            for k, wd in enumerate(words):
                png = os.path.join(WORK, f"word{k}.png")
                card(png, [(wd, ANTON, 120, H / 2, 18, 255)], Image.new("RGBA", (W, H), (0, 0, 0, 255)))
                p = os.path.join(WORK, f"word{k}.mp4")
                still_clip(png, 0.857 if k < 3 else dur - 0.857 * 3, p, zoom=0.05)
                parts.append(p)
            concat(parts, out)
        elif kind == "outro":
            # the last frame of the nuke, darkened and softened, behind the end title
            last = os.path.join(WORK, "nuke_last.png")
            run(["ffmpeg", "-y", "-loglevel", "error", "-sseof", "-0.2", "-i", os.path.join(RAW, "scene6.mp4"), "-frames:v", "1",
                 "-vf", f"scale={W}:{H}", last])
            bg = Image.open(last).convert("RGBA").filter(ImageFilter.GaussianBlur(6))
            dark = Image.new("RGBA", (W, H), (0, 0, 0, 165))
            bg = Image.alpha_composite(bg, dark)
            png = os.path.join(WORK, "outro.png")
            card(png, [("CATACLYSM", ANTON, 170, H / 2 - 60, 30, 255),
                       ("A MINECRAFT FORGE 1.20.1 MOD", LIGHT, 34, H / 2 + 70, 10, 230),
                       ("github.com/D4V1D-X/CATACLYSM", THIN, 28, H / 2 + 130, 4, 200)], bg)
            still_clip(png, dur, out, zoom=0.05, fade_in=1.2, fade_out=2.5)
        outs.append(out)
        t += dur
    return outs, starts


def concat(parts, out):
    lst = out + ".txt"
    with open(lst, "w") as f:
        for p in parts:
            f.write(f"file '{p}'\n")
    run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", lst, "-c", "copy", out])


# ------------------------------------------------------------------ overlays (text on footage) and sound

def overlay_png(name, lines, y_bottom=False):
    p = os.path.join(WORK, name + ".png")
    card(p, lines)
    return p


def main():
    segs, starts = build_segments()
    picture = os.path.join(WORK, "picture.mp4")
    concat(segs, picture)
    total = sum(b - a for _, _, a, b in SEGMENTS)
    print("picture", round(total, 2), "s; segment starts", [round(s, 2) for s in starts])

    texts = [
        # (png, start, end)
        (overlay_png("t1", [("SOME THINGS ARE BUILT TO LAST", LIGHT, 44, H / 2, 14, 255)]), 0.6, 3.6),
        (overlay_png("t2", [("OTHERS ARE BUILT TO END THEM", LIGHT, 44, H - BAR_H - 70, 14, 255)]), 5.6, 8.8),
        (overlay_png("t3", [("WHEN IT COMES", LIGHT, 44, H - BAR_H - 70, 14, 255)]), 40.0, 43.4),
    ]
    sfx = [
        (f"{SND}/missile/launch1.ogg", 19.75, 1.0),
        (f"{SND}/user/blast_big.ogg", 25.95, 0.9),
        (f"{SND}/explosion/tail1.ogg", 26.3, 0.5),
        (f"{SND}/user/blast_big.ogg", 29.6, 1.0),
        (f"{SND}/user/blast_huge.ogg", 32.6, 1.0),
        (f"{SND}/explosion/tail2.ogg", 33.0, 0.6),
        (f"{SND}/steam/hiss1.ogg", 36.6, 0.5),
        (f"{SND}/nuke/blast1.ogg", 45.97, 1.0),
        (f"{SND}/user/blast_huge.ogg", 45.97, 0.8),
    ]
    inputs = ["-i", picture]
    for png, a, b in texts:
        inputs += ["-loop", "1", "-framerate", str(FPS), "-t", str(total), "-i", png]
    inputs += ["-i", os.path.join(HERE, "score.wav")]
    for f, t, g in sfx:
        inputs += ["-i", f]

    grade = ("eq=contrast=1.07:saturation=1.1:gamma=0.97,"
             "curves=r='0/0.01 0.5/0.52 1/1':g='0/0.01 0.5/0.5 1/0.98':b='0/0.025 0.5/0.47 1/0.93',"
             "vignette=PI/5,noise=alls=3:allf=t")
    fc = [f"[0:v]{grade}[g0]"]
    last = "g0"
    for k, (png, a, b) in enumerate(texts):
        idx = k + 1
        fc.append(f"[{idx}:v]format=rgba,fade=in:st={a}:d=0.8:alpha=1,fade=out:st={b - 0.8}:d=0.8:alpha=1[tx{k}]")
        fc.append(f"[{last}][tx{k}]overlay=0:0:enable='between(t,{a},{b})'[v{k}]")
        last = f"v{k}"
    # white flash on the title drop
    fc.append(f"[{last}]drawbox=x=0:y=0:w=iw:h=ih:color=white@1:t=fill:enable='between(t,17.14,17.24)'[fl]")
    fc.append(f"[fl]drawbox=x=0:y=0:w=iw:h={BAR_H}:color=black:t=fill,drawbox=x=0:y=ih-{BAR_H}:w=iw:h={BAR_H}:color=black:t=fill,format=yuv420p[vout]")
    ai = 1 + len(texts)
    mix = [f"[{ai}:a]volume=1.0[m]"]
    labels = ["[m]"]
    for k, (f, t, g) in enumerate(sfx):
        mix.append(f"[{ai + 1 + k}:a]adelay={int(t * 1000)}|{int(t * 1000)},volume={g * 0.55}[s{k}]")
        labels.append(f"[s{k}]")
    mix.append(f"{''.join(labels)}amix=inputs={len(labels)}:normalize=0:duration=first,alimiter=limit=0.95,afade=t=out:st={total - 2.5}:d=2.5[aout]")
    fc += mix
    out = os.path.join(HERE, "CATACLYSM_trailer.mp4")
    run(["ffmpeg", "-y", "-loglevel", "error"] + inputs + ["-filter_complex", ";".join(fc), "-map", "[vout]", "-map", "[aout]",
         "-t", str(total), "-c:v", "libx264", "-preset", "slow", "-crf", "21", "-maxrate", "16M", "-bufsize", "32M", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "256k",
         "-movflags", "+faststart", out])
    print("wrote", out)


if __name__ == "__main__":
    main()
