"""Check package consistency; does not test unimplemented product features."""
from pathlib import Path
import base64
import hashlib
import struct
import json
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parent
ns = {'s': 'http://www.w3.org/2000/svg'}
manifest = json.loads((root / 'render-manifest.json').read_text(encoding='utf-8'))
expected_ids = {f'{prefix}-{i:02}' for prefix, count in [('APP', 6), ('ID', 5), ('RW', 5), ('KB', 4)] for i in range(1, count + 1)}
ids = set()
names = {row['file'] for row in manifest}
assert names == {p.name for p in root.iterdir() if p.suffix in {'.mmd', '.puml'}}
atlas = (root.parent / 'index.html').read_text(encoding='utf-8')
assert atlas.count('<article id="d') == len(manifest)
assert '<script' not in atlas.lower()

# The offline atlas may only reference SVG fragments and the project's own fonts.
font_dir = root.parents[2] / 'public' / 'fonts'
font_data = {
    'data:font/woff2;base64,' + base64.b64encode((font_dir / name).read_bytes()).decode('ascii')
    for name in ('fraunces-soft.woff2', 'general-sans-400.woff2', 'general-sans-600.woff2')
}


def check_fonts(markup):
    urls = {url for url in re.findall(r'url\(([^)]+)\)', markup, re.I) if not url.startswith('#')}
    assert urls <= font_data, 'Unexpected CSS resource in the offline atlas'
    return urls


assert check_fonts(atlas) == font_data, 'Missing Tane fonts'
for ext in ('svg', 'png'):
    expected = {Path(name).stem + '.' + ext for name in names}
    assert expected == {p.name for p in (root / ext).glob('*.' + ext)}

assert len(manifest) == 26
assert len(list(root.glob('*.mmd'))) == 22
assert len(list(root.glob('*.puml'))) == 4
for item in manifest:
    source = root / item['file']
    assert source.parent == root and source.is_file()
    files = [(source, 'source_sha256'), (root / 'svg' / (source.stem + '.svg'), 'svg_sha256'), (root / 'png' / (source.stem + '.png'), 'png_sha256')]
    for path, key in files:
        assert hashlib.sha256(path.read_bytes()).hexdigest() == item[key], f'Regenerate render/manifest: {path.name}'
    assert item['parsed'] and item['width'] > 0 and item['height'] > 0
    assert 'smart agro' not in source.read_text(encoding='utf-8').lower()
    png = files[2][0].read_bytes()
    assert png[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', png[16:24])
    assert abs(width - item['width'] * 2) <= 3 and abs(height - item['height'] * 2) <= 3, source
    diagram_id = 'd' + source.name[:2]
    assert f'href="#{diagram_id}"' in atlas
    section = atlas.split(f'<article id="{diagram_id}"', 1)[1].split('</article>', 1)[0]
    image = re.search(r'data:image/svg\+xml;base64,([^"]+)', section)
    assert image, source
    embedded = base64.b64decode(image[1], validate=True).decode('utf-8')
    check_fonts(embedded)
    # The atlas adds General Sans to the Mermaid images.
    plain = re.sub(r'@font-face\{[^}]*\}', '', embedded).replace('<style></style>', '')
    assert plain == files[1][0].read_text(encoding='utf-8'), source
    svg = ET.fromstring(files[1][0].read_bytes())
    assert svg.get('role') == 'img'
    assert all(svg.find('s:' + tag, ns) is not None for tag in ('title', 'desc'))
    assert not svg.findall('.//s:script', ns)
    assert not svg.findall('.//s:foreignObject', ns), source.name
    if source.suffix == '.puml':
        code = source.read_text(encoding='utf-8')
        usecases = set(re.findall(r'^\s*usecase .* as (\w+)$', code, re.M))
        actors = set(re.findall(r'^actor .* as (\w+)$', code, re.M))
        ids.update(re.findall(r'usecase "((?:APP|ID|RW|KB)-\d{2})', code))
        edges = set(re.findall(r'^(\w+) -- (\w+)$', code, re.M))
        rendered_edges = {(g.attrib['data-entity-1'], g.attrib['data-entity-2']) for g in svg.findall('.//s:g', ns) if g.attrib.get('class') == 'link'}
        assert edges == rendered_edges, source.name
        entities = {g.attrib['data-entity']: g for g in svg.findall('.//s:g', ns) if g.attrib.get('class') == 'entity'}
        assert set(entities) == actors | usecases
        for actor in actors:
            assert entities[actor].find('s:path', ns) is not None, f'Actor is not a stickman: {actor}'
        boxes = []
        for usecase in usecases:
            ellipse = entities[usecase].find('s:ellipse', ns)
            x, y, rx, ry = (float(ellipse.attrib[k]) for k in ('cx', 'cy', 'rx', 'ry'))
            box = (x-rx, y-ry, x+rx, y+ry)
            assert all(box[2] <= b[0] or b[2] <= box[0] or box[3] <= b[1] or b[3] <= box[1] for b in boxes), source.name
            boxes.append(box)
        assert item['width'] < 1000 and item['height'] < 1000, source.name
assert ids == expected_ids
spec = (root / 'SPESIFIKASI.md').read_text(encoding='utf-8')
assert set(re.findall(r'^\| ((?:APP|ID|RW|KB)-\d{2}) \|', spec, re.M)) == ids
for path in root.glob('*.md'):
    text = path.read_text(encoding='utf-8')
    for target in re.findall(r'\]\(([^)]+)\)', text):
        if not target.startswith(('https://', 'http://', '#')):
            link = path.parent / target.split('#')[0]
            assert (link.is_dir() if target.endswith('/') else link.is_file()), (path.name, target)
for path in [*root.glob('*.md'), *root.glob('*.mmd'), *root.glob('*.puml'), root / 'check_diagrams.py']:
    text = path.read_text(encoding='utf-8')
    assert '\ufeff' not in text and all(line == line.rstrip() for line in text.splitlines()), path.name
print('PASS: 26 rendered diagrams, offline atlas, 20 use cases, actor links, stickmen, non-overlapping use cases, hashes and document links.')
