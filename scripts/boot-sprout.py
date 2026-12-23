# The seedling on the loading screen (index.html). Renders one frame per step of its growth, transparent background.
# blender -b --factory-startup --python-exit-code 1 -P scripts/boot-sprout.py -- <first> <last> <samples> <size> <outdir>
# then: node/ffmpeg packs them into public/boot-sprout.webp (8 columns), see docs/ACKNOWLEDGMENTS.md for the picture's origin.
import bpy, bmesh, math, os, random, sys
from mathutils import Matrix, Vector, noise
A = sys.argv[sys.argv.index('--')+1:]; FIRST, LAST, SAMPLES, SIZE, OUT = int(A[0]), int(A[1]), int(A[2]), int(A[3]), A[4]
FRAMES = 48
bpy.ops.wm.read_factory_settings(use_empty=True); S = bpy.context.scene; C = S.collection; os.makedirs(OUT, exist_ok=True)

def lin(h):
    v = [int(h[i:i+2], 16)/255 for i in (0, 2, 4)]; return tuple(c/12.92 if c <= .04045 else ((c+.055)/1.055)**2.4 for c in v)+(1,)
def mat(name, **kw):
    m = bpy.data.materials.new(name); m.use_nodes = True; b = m.node_tree.nodes['Principled BSDF']
    for k, v in kw.items(): b.inputs[k.replace('_', ' ')].default_value = v
    return m, m.node_tree, b
def ramp(t, source, stops):
    r = t.nodes.new('ShaderNodeValToRGB'); t.links.new(source, r.inputs[0]); e = r.color_ramp.elements
    while len(e) < len(stops): e.new(.5)
    for q, (p, c) in zip(e, stops): q.position = p; q.color = lin(c)
    return r.outputs[0]

soil, t, b = mat('soil', Roughness=.92)
n = t.nodes.new('ShaderNodeTexNoise'); n.inputs['Scale'].default_value = 9; n.inputs['Detail'].default_value = 8
t.links.new(ramp(t, n.outputs['Fac'], [(.30, '24150d'), (.55, '4a2d1b'), (.75, '6e4a2f')]), b.inputs['Base Color'])
u = t.nodes.new('ShaderNodeBump'); u.inputs['Strength'].default_value = .7; u.inputs['Distance'].default_value = .02; t.links.new(n.outputs['Fac'], u.inputs['Height']); t.links.new(u.outputs[0], b.inputs['Normal'])
stem, _, _ = mat('stem', Base_Color=lin('8fb355'), Roughness=.38, Subsurface_Weight=.3, Subsurface_Radius=(.05, .07, .02), Subsurface_Scale=.6)
leaf, t, b = mat('leaf', Roughness=.36, Subsurface_Weight=.18, Subsurface_Radius=(.04, .08, .01), Subsurface_Scale=.4, Coat_Weight=.25, Coat_Roughness=.25)
a = t.nodes.new('ShaderNodeAttribute'); a.attribute_name = 'rib'
t.links.new(ramp(t, a.outputs['Fac'], [(0, 'a9cc62'), (.10, '4f8f2c'), (.55, '2f7422'), (1, '4c8a2c')]), b.inputs['Base Color'])

def add(name, me, m, smooth=True):
    if smooth: me.shade_smooth()
    me.materials.append(m); o = bpy.data.objects.new(name, me); C.objects.link(o); return o
R = random.Random(4)
def lump(name, r, squash, rough, seed, sub):
    g = bmesh.new(); bmesh.ops.create_icosphere(g, subdivisions=sub, radius=1)
    for v in g.verts:
        k = 1+rough*(noise.noise(v.co*1.6+Vector((seed, 0, 0)))+.5*noise.noise(v.co*4.5+Vector((0, seed, 0)))+.25*noise.noise(v.co*11)); v.co = Vector((v.co.x*k*r, v.co.y*k*r, v.co.z*k*r*squash))
    me = bpy.data.meshes.new(name); g.to_mesh(me); g.free(); return me
add('mound', lump('mound', .56, .34, .30, 3, 6), soil)
kinds = [lump('crumb', 1, .8, .6, 10+i, 3) for i in range(6)]
for q in kinds: q.shade_smooth(); q.materials.append(soil)
for i in range(620):   # crumbs: a scattered skirt first, then a close cover on the heap itself
    w = R.uniform(0, math.tau); d = .18+.62*R.random()**.75 if i < 240 else .60*R.random()**.5; s = R.uniform(.012, .052)*(1.15-d*.7)
    o = bpy.data.objects.new('crumb', R.choice(kinds)); C.objects.link(o); z = .62*.34*math.sqrt(max(0, 1-(d/.62)**2))
    o.location = (d*math.cos(w), d*math.sin(w), z+s*.25); o.scale = (s, s, s); o.rotation_euler = [R.uniform(0, 6) for _ in range(3)]

def ease(x, a, b):  # 0 before a, 1 after b, soft at both ends
    x = max(0, min(1, (x-a)/(b-a))); return x*x*x*(x*(6*x-15)+10)
def cotyledon(size, cup, droop):
    N, W = 22, 12; g = bmesh.new(); rib = g.verts.layers.float.new('rib'); rows = []
    for i in range(N+1):
        u = i/N; half = .30*math.sin(math.pi*min(1, u**.80))**.72*(1-.10*u)+.012; row = []
        for j in range(W+1):
            v = j/W*2-1; p = g.verts.new((u*size, v*half*size, size*(cup*(v*v)*half*1.2-droop*u*u+.05*math.sin(u*3)-.022*math.exp(-(v*half/.022)**2)))); p[rib] = min(1, abs(v)*half/.27+.03); row.append(p)
        rows.append(row)
    for i in range(N):
        for j in range(W): g.faces.new((rows[i][j], rows[i+1][j], rows[i+1][j+1], rows[i][j+1]))
    me = bpy.data.meshes.new('leaf'); g.to_mesh(me); g.free(); return me
grown = []
def grow(f):
    """The seedling at step f of 0..1: a hooked stem pushes up, straightens, and the two seed leaves part."""
    while grown: bpy.data.objects.remove(grown.pop(), do_unlink=True)
    up, straight, part = ease(f, -.25, .72), ease(f, .10, .78), ease(f, .34, 1)
    L = .10+.92*up; hook = 2.5*(1-straight); P = [Vector((0, 0, .02))]; D = []; K = 40
    for i in range(K):
        s = i/K; k = max(0, (s-.45)/.55); ang = hook*k*k*(3-2*k)+.10*math.sin(s*2.6)*up-.05; d = Vector((math.sin(ang), 0, math.cos(ang))); D.append(d); P.append(P[-1]+d*L/K)
    cu = bpy.data.curves.new('stem', 'CURVE'); cu.dimensions = '3D'; cu.bevel_depth = 1; cu.bevel_resolution = 6; cu.use_fill_caps = True
    sp = cu.splines.new('POLY'); sp.points.add(K)
    for i, p in enumerate(P): sp.points[i].co = (*p, 1); sp.points[i].radius = .046-.014*i/K
    o = add('stem', cu, stem, False); o.data.splines[0].use_smooth = True; grown.append(o)
    z = D[-1]; x = Vector((0, 1, 0)).cross(z).normalized(); base = Matrix((x, Vector((0, 1, 0)), z)).transposed().to_4x4(); size = .16+.62*ease(f, .12, .98); open_ = math.radians(6+50*part)
    for side, k, turn in ((1, 1, .20), (-1, .86, .32)):
        o = add('leaf', cotyledon(size*k, .9-.55*part, .06+.24*part), leaf); q = o.modifiers.new('t', 'SOLIDIFY'); q.thickness = .016; q.offset = 0; q = o.modifiers.new('s', 'SUBSURF'); q.levels = q.render_levels = 1
        # x of the leaf points along the stem when closed, and leans outward as it opens
        o.matrix_world = Matrix.Translation(P[-1]-z*.012) @ base @ Matrix.Rotation(turn*side, 4, 'Z') @ Matrix.Rotation(0 if side > 0 else math.pi, 4, 'Z') @ Matrix.Rotation(-(math.pi/2-open_), 4, 'Y'); grown.append(o)

def lamp(p, target, power, colour, size):
    d = bpy.data.lights.new('l', 'AREA'); d.energy = power; d.color = lin(colour)[:3]; d.size = size; o = bpy.data.objects.new('l', d); C.objects.link(o); o.location = p; o.rotation_euler = (Vector(target)-Vector(p)).to_track_quat('-Z', 'Y').to_euler()
lamp((-2.6, -2.2, 3.6), (0, 0, .6), 150, 'fff1dc', 1.6); lamp((2.8, 1.8, 2.6), (0, 0, .7), 130, 'fff7ea', 1.2); lamp((2.2, -3.4, 1.0), (0, 0, .5), 36, 'dcecf2', 2.4)
S.world = bpy.data.worlds.new('w'); S.world.use_nodes = True; S.world.node_tree.nodes['Background'].inputs[0].default_value = lin('dfe8de'); S.world.node_tree.nodes['Background'].inputs[1].default_value = .55
g = bmesh.new(); bmesh.ops.create_grid(g, x_segments=1, y_segments=1, size=6); me = bpy.data.meshes.new('floor'); g.to_mesh(me); g.free(); o = bpy.data.objects.new('floor', me); C.objects.link(o); o.is_shadow_catcher = True; o.location.z = -.02
cam = bpy.data.cameras.new('c'); cam.lens = 92; o = bpy.data.objects.new('c', cam); C.objects.link(o); o.location = (0, -6.6, 1.55); o.rotation_euler = (Vector((0, 0, .66))-o.location).to_track_quat('-Z', 'Y').to_euler(); S.camera = o
S.render.engine = 'CYCLES'; S.cycles.samples = SAMPLES; S.cycles.use_denoising = True; S.render.film_transparent = True; S.render.resolution_x = S.render.resolution_y = SIZE; S.render.use_persistent_data = True
S.view_settings.view_transform = 'AgX'; S.view_settings.look = 'AgX - Medium High Contrast'; S.view_settings.exposure = .1; S.render.image_settings.file_format = 'PNG'; S.render.image_settings.color_mode = 'RGBA'
pref = bpy.context.preferences.addons['cycles'].preferences
for kind in ('OPTIX', 'HIP'):
    try: pref.compute_device_type = kind; pref.get_devices()
    except TypeError: continue
    if any(d.type == kind for d in pref.devices):
        for d in pref.devices: d.use = d.type == kind
        S.cycles.device = 'GPU'; break
for i in range(FIRST, LAST+1):
    if len(A) > 5 and i % int(A[5]): continue
    grow(i/(FRAMES-1)); S.render.filepath = os.path.join(OUT, f'{i:02d}.png'); bpy.ops.render.render(write_still=True); print('DONE', i, flush=True)
