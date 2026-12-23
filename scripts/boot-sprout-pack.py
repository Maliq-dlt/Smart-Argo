# Packs the 48 frames of boot-sprout.py (rendered at 520 px) into one 8 x 6 sheet for the web and Android loading screens.
# python scripts/boot-sprout-pack.py <frames dir>
import os, sys
import numpy as np
from PIL import Image
CELL, COLS, ROWS = 320, 8, 6
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
edge = np.clip(np.minimum(np.arange(CELL), np.arange(CELL)[::-1])/(CELL*.055), 0, 1); edge = edge*edge*(3-2*edge)
mask = np.outer(edge, edge)  # the ground shadow fades out before the frame ends, so no edge shows
ground = int(CELL*.62)
sheet = Image.new('RGBA', (CELL*COLS, CELL*ROWS))
for i in range(COLS*ROWS):
    im = Image.open(os.path.join(sys.argv[1], f'{i:02d}.png')).convert('RGBA'); assert im.size == (520, 520), im.size
    a = np.asarray(im.crop((69, 62, 469, 462)).resize((CELL, CELL), Image.LANCZOS)).astype(float); a[..., 3] = np.clip((a[..., 3]-16)*255/239, 0, 255)*mask  # the faintest, noisy part of the shadow only costs bytes
    u = np.clip((a[ground:, :, 3]-50)/70, 0, 1); a[ground:, :, 3] *= u*u*(3-2*u)  # the leaves' own thin shadow looks like a smudge
    sheet.paste(Image.fromarray(a.round().astype('uint8')), (i % COLS*CELL, i//COLS*CELL))
for path, cell in (('public/boot-sprout.webp', 264), ('android/app/src/main/res/drawable-nodpi/boot_sprout.webp', CELL)):
    out = os.path.join(root, path); sheet.resize((cell*COLS, cell*ROWS), Image.LANCZOS).save(out, quality=70, alpha_quality=85, method=4); print(path, os.path.getsize(out)//1024, 'KB')
