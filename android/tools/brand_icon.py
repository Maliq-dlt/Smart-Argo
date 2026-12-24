# Writes the brand mark from Nagi's drawing on the brand sheet: the splash mark (108 dp VectorDrawable), BrandMark.kt (the
# same mark for Compose, so the launch handoff matches the splash pixel for pixel), their colours, and the one-colour
# sprout for themed icons and the status bar. The launcher icon itself is a render, see SPROUT below.
# Usage: python -I android/tools/brand_icon.py
import math, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES = ROOT / 'android/app/src/main/res/drawable'
KT = ROOT / 'android/app/src/main/java/id/smartagro/app/BrandMark.kt'


def tilt(x, y):                               # the caping leans 8 degrees up to the right around (120, 118)
    a = math.radians(-8); dx, dy = x - 120, y - 118
    return 120 + dx * math.cos(a) - dy * math.sin(a), 118 + dx * math.sin(a) + dy * math.cos(a)


# Shapes in Nagi's 240-unit drawing: (command, points...); `True` marks the parts on the tilted caping.
FACE = ([('M', 72, 132), ('C', 72, 104, 94, 92, 120, 92), ('C', 146, 92, 168, 104, 168, 132),
         ('C', 168, 162, 148, 180, 120, 180), ('C', 92, 180, 72, 162, 72, 132), ('Z',)], False)
HAT = ([('M', 34, 112), ('Q', 120, 136, 206, 106), ('L', 120, 52), ('Z',)], True)
WEAVE = ([('M', 120, 52), ('L', 82, 120), ('M', 120, 52), ('L', 158, 121), ('M', 120, 52), ('L', 101, 123)], True)
BRIM = ([('M', 40, 113), ('Q', 120, 135, 200, 108)], True)
STEM = ([('M', 120, 53), ('C', 120, 46, 121, 41, 124, 36)], True)
LEAF_L = ([('M', 123, 38), ('C', 113, 29, 103, 31, 99, 38), ('C', 107, 43, 116, 43, 123, 38), ('Z',)], True)
LEAF_R = ([('M', 124, 36), ('C', 129, 25, 140, 22, 147, 27), ('C', 143, 36, 133, 40, 124, 36), ('Z',)], True)
EYES = [(99, 126, 11, 19), (128, 124, 11, 19)]   # pills: x, y, w, h


def emit(shape, f):
    cmds, tilted = shape
    out = []
    for op, *pts in cmds:
        xy = [f(*(tilt(*pts[i:i + 2]) if tilted else pts[i:i + 2])) for i in range(0, len(pts), 2)]
        out.append(op + ' '.join(f'{x:.2f},{y:.2f}' for x, y in xy))
    return ''.join(out)


def pills(f, k):                              # axis-aligned rounded rects under a uniform scale k
    out = ''
    for x, y, w, h in EYES:
        (x0, y0), r, w, h = f(x, y), w / 2 * k, w * k, h * k
        out += (f'M{x0 + r:.2f},{y0:.2f}h{w - 2 * r:.2f}a{r:.2f},{r:.2f} 0 0 1 {r:.2f},{r:.2f}v{h - 2 * r:.2f}'
                f'a{r:.2f},{r:.2f} 0 0 1 -{r:.2f},{r:.2f}h-{w - 2 * r:.2f}a{r:.2f},{r:.2f} 0 0 1 -{r:.2f},-{r:.2f}'
                f'v-{h - 2 * r:.2f}a{r:.2f},{r:.2f} 0 0 1 {r:.2f},-{r:.2f}Z')
    return out


def samples(shape):                           # points along the outline, for a tight bounding box
    cmds, tilted = shape
    pts, at = [], None
    for op, *p in cmds:
        p = [tilt(*p[i:i + 2]) if tilted else tuple(p[i:i + 2]) for i in range(0, len(p), 2)]
        for t in (i / 40 for i in range(41)):
            if op == 'C':
                pts.append(tuple((1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t ** 3 * d
                                 for a, b, c, d in zip(at, *p)))
            elif op == 'Q':
                pts.append(tuple((1 - t) ** 2 * a + 2 * (1 - t) * t * b + t * t * c for a, b, c in zip(at, *p)))
        pts += p
        at = p[-1] if p else at
    return pts


# ---------------------------------------------------------------- Launcher icon
# The brand sheet's close crop (v2 "Caping", the owner's pick, 2026-12-05 evening): the caping fills the diagonal and only
# about a quarter of the face shows, eyes low. 1.81 is the largest scale that keeps the eyes within 113 of the 120 units a
# circle mask shows and the sprout within 117 (the sheet's 1.95 put the eyes past a round mask's bottom edge).
# The inner 72 dp of the 108 dp layer is what a launcher shows.
S, TX, TY = 1.81, -92, -32
K = .3 * S                                    # drawing unit -> dp


def icon(x, y): return 18 + .3 * (S * x + TX), 18 + .3 * (S * y + TY)


I_FACE, I_HAT, I_WEAVE, I_BRIM, I_STEM, I_LL, I_LR = (emit(s, icon) for s in (FACE, HAT, WEAVE, BRIM, STEM, LEAF_L, LEAF_R))
I_EYES = pills(icon, K)
HAT_A, HAT_B = icon(*tilt(34, 52)), icon(*tilt(206, 136))   # the caping's diagonal, for its gradient
GLOW = (18 + 204 * .3, 18 + 24 * .3, 264 * .3)              # light from the top right, moss at the bottom left

# ---------------------------------------------------------------- Brand mark
# Nagi peeking: the caping and its sprout, the top of his face cut flat just under the eyes, two light eyes and a light
# brim between caping and face, the icon's crop in a mark. Four colours per appearance (MARK_COLORS), so the shapes stay
# apart on either canvas (the one-colour mark read as a hat on two legs and sank into the light canvas).
CUT = 152                                     # where the face is cut, 7 units under the eyes


def outline(shape):                           # points on a closed outline of curves only (no control points)
    pts, at = [], None
    for op, *p in shape[0]:
        p = [tuple(p[i:i + 2]) for i in range(0, len(p), 2)]
        if op == 'C':
            pts += [tuple((1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t ** 3 * d for a, b, c, d in zip(at, *p))
                    for t in (i / 32 for i in range(1, 33))]
        at = p[-1] if p else at
    return pts


def face_cut():                               # the face outline clipped to y <= CUT, as a polygon
    ring, out = outline(FACE), []
    for a, b in zip(ring, ring[1:] + ring[:1]):
        if a[1] <= CUT: out.append(a)
        if (a[1] <= CUT) != (b[1] <= CUT):
            t = (CUT - a[1]) / (b[1] - a[1]); out.append((a[0] + t * (b[0] - a[0]), CUT))
    return out


FACE_CUT = face_cut()
pts = [p for s in (HAT, STEM, LEAF_L, LEAF_R) for p in samples(s)] + FACE_CUT
X0, Y0 = min(p[0] for p in pts) - 1.3, min(p[1] for p in pts) - 1.3   # 1.3: half the stem's stroke
MW, MH = max(p[0] for p in pts) - X0, max(p[1] for p in pts) - Y0


def mark(x, y): return x - X0, y - Y0


M_FILL = emit(HAT, mark) + emit(LEAF_L, mark) + emit(LEAF_R, mark)
M_STEM = emit(STEM, mark)
M_FACE = 'M' + 'L'.join(f'{x:.2f},{y:.2f}' for x, y in (mark(*p) for p in FACE_CUT)) + 'Z'
M_EYES = pills(mark, 1)
M_BRIM = emit(BRIM, mark)
# caping, face, eyes, brim; the caping is Palette.tint, so the mark sits with the rest of each appearance.
MARK_COLORS = {'light': ('#B8552F', '#26140B', '#FFF6EA', '#F2B58C'), 'dark': ('#D98A5F', '#4A3226', '#FFF6EA', '#F6D3B4')}
SPLASH_W = 54.0                               # mark width in the splash icon's 108 grid; fits the 72-unit circle
SPLASH_K = SPLASH_W / MW
SPLASH_X, SPLASH_Y = 54 - MW * SPLASH_K / 2, 54 - MH * SPLASH_K / 2


def stroke(d, color, width, alpha=1):
    a = f' android:strokeAlpha="{alpha}"' if alpha != 1 else ''
    return (f'    <path android:pathData="{d}" android:strokeColor="{color}" android:strokeWidth="{width:.2f}"'
            f' android:strokeLineCap="round"{a} />\n')


def fill(d, color): return f'    <path android:pathData="{d}" android:fillColor="{color}" />\n'


HEAD = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by android/tools/brand_icon.py; edit there. -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"{aapt}\n'
        '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n')
AAPT = '\n    xmlns:aapt="http://schemas.android.com/aapt"'

# The launcher icon is a render: a porcelain sprout, also the letter T, on terracotta (Maliq 2026-12-23). Its source is
# design-previews/ikon-2026-12-23/ikon.py ("porselen"); drawable-nodpi/ic_agro_fg.webp holds the 108 dp layer.
SPROUT = 'M71.86,37.17L70.03,36.68L68.84,36.50L67.71,36.49L65.60,36.85L64.12,37.36L62.72,38.05L59.91,39.95L58.18,41.55L56.13,43.88L54.27,46.48L53.93,46.62L53.60,46.41L52.00,44.16L50.06,41.91L48.16,40.10L45.70,38.36L44.09,37.53L41.84,36.80L39.30,36.56L37.62,36.82L36.35,37.16L34.59,37.91L31.75,39.80L29.30,42.19L28.23,43.66L27.52,45.00L27.55,45.42L27.98,45.98L29.74,47.34L34.52,49.84L39.87,52.20L42.75,53.23L46.48,54.16L48.45,54.42L50.84,54.42L51.68,54.30L52.01,54.56L52.17,63.70L52.03,67.57L51.68,71.58L50.57,80.44L46.80,107.65L46.92,107.91L53.65,107.93L53.88,107.85L53.99,107.65L56.67,78.40L57.16,71.02L57.23,64.90L56.58,54.52L56.81,54.41L59.77,54.42L61.45,54.16L63.98,53.59L66.23,52.91L70.66,51.12L76.78,48.16L79.45,46.52L80.51,45.35L80.43,44.72L79.26,42.82L77.06,40.41L75.45,39.10L74.25,38.31Z'
mono = HEAD.format(aapt='') + fill(SPROUT, '#FFFFFFFF') + '</vector>\n'
# Status bar: the same sprout, cropped so it fills the small square, with the stem ending inside it.
note = (HEAD.format(aapt='').replace('108dp', '24dp').replace('viewportWidth="108"', 'viewportWidth="56"').replace('viewportHeight="108"', 'viewportHeight="56"')
        + '    <group android:translateX="-26" android:translateY="-34">\n        <clip-path android:pathData="M26,34h56v53h-56z" />\n    ' + fill(SPROUT, '#FFFFFFFF') + '    </group>\n</vector>\n')
splash = HEAD.format(aapt='') + (
    f'    <group android:translateX="{SPLASH_X:.4f}" android:translateY="{SPLASH_Y:.4f}" android:scaleX="{SPLASH_K:.6f}" android:scaleY="{SPLASH_K:.6f}">\n'
    f'        <path android:pathData="{M_FACE}" android:fillColor="@color/splash_face" />\n'
    f'        <path android:pathData="{M_EYES}" android:fillColor="@color/splash_eye" />\n'
    f'        <path android:pathData="{M_FILL}" android:fillColor="@color/splash_mark" />\n'
    f'        <path android:pathData="{M_STEM}" android:strokeColor="@color/splash_mark" android:strokeWidth="2.6" android:strokeLineCap="round" />\n'
    f'        <path android:pathData="{M_BRIM}" android:strokeColor="@color/splash_brim" android:strokeWidth="3" android:strokeLineCap="round" />\n'
    '    </group>\n</vector>\n')

for name, xml in (('ic_agro_mono.xml', mono), ('ic_agro_note.xml', note), ('ic_splash_mark.xml', splash)):
    (RES / name).write_text(xml, encoding='utf-8', newline='\r\n')
for folder, (hat, face, eye, brim) in (('values', MARK_COLORS['light']), ('values-night', MARK_COLORS['dark'])):
    (RES.parent / folder / 'brand_colors.xml').write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated by android/tools/brand_icon.py; edit there. The splash mark\'s colours, '
        'equal to BrandMark.kt\'s so the handoff is invisible. -->\n<resources>\n'
        f'    <color name="splash_mark">{hat}</color>\n    <color name="splash_face">{face}</color>\n'
        f'    <color name="splash_eye">{eye}</color>\n    <color name="splash_brim">{brim}</color>\n</resources>\n',
        encoding='utf-8', newline='\r\n')


def kt_colors(c): return ', '.join(f'Color(0xFF{h[1:]})' for h in c)
KT.write_text(f'''// Generated by android/tools/brand_icon.py from the same geometry as res/drawable/ic_splash_mark.xml; edit there.
package id.smartagro.app

import androidx.compose.ui.graphics.Color

/** The Tane mark (Nagi peeking under his caping) in its own box of [MARK_W] by [MARK_H] units: caping and sprout, the cut face, eyes, brim. */
internal const val MARK_FILL = "{M_FILL}"
internal const val MARK_STEM = "{M_STEM}"
internal const val MARK_STEM_WIDTH = 2.6f
internal const val MARK_FACE = "{M_FACE}"
internal const val MARK_EYES = "{M_EYES}"
internal const val MARK_BRIM = "{M_BRIM}"
internal const val MARK_BRIM_WIDTH = 3f

/** Caping, face, eyes and brim in each appearance; brand_colors.xml in res/values and res/values-night holds the same for the splash. */
internal val MARK_LIGHT = listOf({kt_colors(MARK_COLORS['light'])})
internal val MARK_DARK = listOf({kt_colors(MARK_COLORS['dark'])})
internal const val MARK_W = {MW:.4f}f
internal const val MARK_H = {MH:.4f}f
/** Where the mark's box starts in Nagi's 240-unit drawing (Mascots.kt), so the launch mark can land on Nagi's own caping. */
internal const val MARK_X0 = {X0:.4f}f
internal const val MARK_Y0 = {Y0:.4f}f

/** Where the splash icon draws the mark in its 108-unit grid: top left and scale. */
internal const val SPLASH_MARK_X = {SPLASH_X:.4f}f
internal const val SPLASH_MARK_Y = {SPLASH_Y:.4f}f
internal const val SPLASH_MARK_SCALE = {SPLASH_K:.6f}f
''', encoding='utf-8', newline='\r\n')
print(f'mark {MW:.1f} x {MH:.1f}, splash at {SPLASH_X:.2f},{SPLASH_Y:.2f} x{SPLASH_K:.4f}')
