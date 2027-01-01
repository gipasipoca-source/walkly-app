"""Ghiera della Rugged resa in 3D con Blender (pip install bpy): python ghiera.py uscita.png [scala] [campioni]. Misure in punti dello schermo, 100 punti = 1 unità."""
import bpy, math, sys, os, glob, random
OUT, Z, SPP = sys.argv[1], float(sys.argv[2]) if len(sys.argv) > 2 else 2, int(sys.argv[3]) if len(sys.argv) > 3 else 64
W, H, R, U = 432, 514, 116, 100
bpy.ops.wm.read_factory_settings(use_empty=True); S = bpy.context.scene; col = S.collection
P = lambda x, y, z=0: ((x - W / 2) / U, (H / 2 - y) / U, z / U)
def mesh(name, v, f, mats=(), idx=None, smooth=True):
    m = bpy.data.meshes.new(name); m.from_pydata(v, [], f); m.update(); o = bpy.data.objects.new(name, m); col.objects.link(o)
    for q in mats: m.materials.append(q)
    for i, p in enumerate(m.polygons): p.use_smooth = smooth; p.material_index = idx[i] if idx else 0
    return o
def contour(d, n=40):
    r = R - d; pts = []
    for cx, cy, a0 in ((W - R, R, -90), (W - R, H - R, 0), (R, H - R, 90), (R, R, 180)):
        for i in range(n + 1): a = math.radians(a0 + 90 * i / n); pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts
# ---- materiali
def nodes(name):
    m = bpy.data.materials.new(name); m.use_nodes = True; t = m.node_tree; return m, t, t.nodes, t.links, t.nodes["Principled BSDF"]
def metal(name, base, rough, brushed=0., bevel=.9, aniso=0., grime=.5):
    m, t, N, L, b = nodes(name); b.inputs["Metallic"].default_value = 1; b.inputs["Anisotropic"].default_value = aniso
    tc = N.new("ShaderNodeTexCoord"); bev = N.new("ShaderNodeBevel"); bev.samples = 6; bev.inputs["Radius"].default_value = bevel / U; nrm = bev.outputs[0]
    def noise(scale, stretch, detail=6):
        mp = N.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = stretch; L.new(tc.outputs["Object"], mp.inputs[0]); q = N.new("ShaderNodeTexNoise"); q.inputs["Scale"].default_value = scale; q.inputs["Detail"].default_value = detail; L.new(mp.outputs[0], q.inputs["Vector"]); return q.outputs["Fac"]
    def ramp(src, a, b_, x, y): q = N.new("ShaderNodeMapRange"); q.inputs[1].default_value = a; q.inputs[2].default_value = b_; q.inputs[3].default_value = x; q.inputs[4].default_value = y; L.new(src, q.inputs[0]); return q.outputs[0]
    def bump(src, h, n_): q = N.new("ShaderNodeBump"); q.inputs["Strength"].default_value = h; q.inputs["Distance"].default_value = .01; L.new(src, q.inputs["Height"]); n_ and L.new(n_, q.inputs["Normal"]); return q.outputs[0]
    smudge = noise(1.7, (1, 1, 1)); spots = noise(38, (1, 1, 1), 3)
    if brushed: nrm = bump(noise(9, (1.2, 42, 1), 9), brushed, nrm)
    nrm = bump(spots, .05, nrm)
    for k, rot in enumerate((.5, -.9, 1.25)):  # graffi sottili
        mp = N.new("ShaderNodeMapping"); mp.inputs["Rotation"].default_value = (0, 0, rot); mp.inputs["Scale"].default_value = (.35, 30, 1); mp.inputs["Location"].default_value = (k * 3.1, k, 0); L.new(tc.outputs["Object"], mp.inputs[0]); q = N.new("ShaderNodeTexNoise"); q.inputs["Scale"].default_value = 3.; q.inputs["Detail"].default_value = 2; L.new(mp.outputs[0], q.inputs["Vector"]); nrm = bump(ramp(q.outputs["Fac"], .72, .76, 1, 0), .16, nrm)
    L.new(nrm, b.inputs["Normal"]); L.new(ramp(smudge, .3, .7, rough * .8, rough * 1.3), b.inputs["Roughness"])
    # sporco negli incavi e spigoli consumati: occlusione vera
    ao = N.new("ShaderNodeAmbientOcclusion"); ao.inputs["Distance"].default_value = .09; ao.samples = 8; mix = N.new("ShaderNodeMix"); mix.data_type = "RGBA"; L.new(ramp(ao.outputs["AO"], .35, .95, 1 - grime, 1), mix.inputs[0]); mix.inputs[6].default_value = (.02, .018, .016, 1); mix.inputs[7].default_value = (*base, 1); L.new(mix.outputs[2], b.inputs["Base Color"])
    return m
def plain(name, c, rough, bevel=.6, coat=0):
    m, t, N, L, b = nodes(name); b.inputs["Base Color"].default_value = (*c, 1); b.inputs["Roughness"].default_value = rough; b.inputs["Coat Weight"].default_value = coat; q = N.new("ShaderNodeBevel"); q.inputs["Radius"].default_value = bevel / U; L.new(q.outputs[0], b.inputs["Normal"]); return m
FACE, EDGE_, STEEL, SIDE = metal("piano", (.225, .228, .235), .34, .24, aniso=.35), metal("smusso", (.42, .43, .445), .2, .05), metal("vite", (.5, .5, .51), .23, .03, bevel=.7, grime=.8), metal("fianco", (.1, .1, .105), .5)
RUB, HOLE, PAINT = plain("gomma", (.012, .0125, .013), .62), plain("fondo", (.006, .006, .0065), .5), plain("vernice", (1., .2, .012), .42, .5)
# ---- ghiera: profilo (rientro, quota, materiale del tratto che segue)
prof = [(3.5, -16, 3), (3.5, -3, 3), (4.2, -1, 1), (5.4, .6, 1), (12.2, 9., 1), (13.2, 9.8, 1), (14.6, 10, 0), (37.4, 10, 1), (38.8, 9.8, 1), (39.8, 9., 1), (45.2, .8, 1), (46.4, -1.2, 3), (47, -3.5, 3), (47, -16, 3)]
C = [contour(p[0]) for p in prof]; n = len(C[0]); v = [P(x, y, p[1]) for p, c in zip(prof, C) for x, y in c]; f, ix = [], []
for k in range(len(prof)):
    k2 = (k + 1) % len(prof)
    for i in range(n): j = (i + 1) % n; f.append((k * n + i, k2 * n + i, k2 * n + j, k * n + j)); ix.append(prof[k][2] if k2 else 3)
ring = mesh("ghiera", v, f, (FACE, EDGE_, STEEL, SIDE, HOLE), ix, smooth=False)
def prism(name, pts, z0, z1, mats=(), top=None):
    n = len(pts); top = top or pts; v = [P(x, y, z0) for x, y in pts] + [P(x, y, z1) for x, y in top]; f = [tuple(range(n)), tuple(range(2 * n - 1, n - 1, -1))] + [(i, i + n, (i + 1) % n + n, (i + 1) % n) for i in range(n)]
    o = mesh(name, v, f, mats, smooth=False); bpy.context.view_layer.objects.active = o; o.select_set(True); bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT"); bpy.ops.mesh.normals_make_consistent(inside=False); bpy.ops.object.mode_set(mode="OBJECT"); o.select_set(False); return o
circ = lambda x, y, r, n=96, a=0: [(x + r * math.cos(2 * math.pi * i / n + a), y + r * math.sin(2 * math.pi * i / n + a)) for i in range(n)]
def rr(x, y, w, h, r, k=10): return [(cx + r * math.cos(math.radians(a + 90 * i / k)), cy + r * math.sin(math.radians(a + 90 * i / k))) for cx, cy, a in ((x + w - r, y + r, -90), (x + w - r, y + h - r, 0), (x + r, y + h - r, 90), (x + r, y + r, 180)) for i in range(k + 1)]
def cut(o, tools):
    c = bpy.data.collections.new("t"); S.collection.children.link(c)
    for t in tools: col.objects.unlink(t); c.objects.link(t)
    m = o.modifiers.new("b", "BOOLEAN"); m.operand_type = "COLLECTION"; m.collection = c; m.operation = "DIFFERENCE"; m.solver = "EXACT"; bpy.context.view_layer.objects.active = o; o.select_set(True); bpy.ops.object.modifier_apply(modifier="b"); o.select_set(False)
    for t in tools: bpy.data.objects.remove(t)
screws = ((49, 49), (W - 49, 49), (W - 49, H - 49), (49, H - 49)); tools = [prism("foro", circ(x, y, 16.6), -5, 30, (SIDE,)) for x, y in screws]
for i in range(-5, 6):
    x = 216 + i * 18; w = 5.4 if i == 0 else 2.6; L_ = 21 if i % 5 == 0 else 12
    for y in (16.5, H - 16.5 - L_): tools.append(prism("tacca", rr(x - w / 2, y, w, L_, w / 2 - .05), 6.2, 30, (SIDE,)))
    if i == 0:
        for y in (16.5, H - 16.5 - L_): prism("lume", rr(x - w / 2 + .1, y + .1, w - .2, L_ - .2, w / 2 - .2), 2, 8.3, (PAINT,))
for x in (26.5, W - 26.5): tools.append(prism("sede", rr(x - 10.5, 125, 21, 264, 5), 1, 30, (HOLE,)))
cut(ring, tools)
# ---- graffio (quarto argomento "graffio"): solchi a V che seguono la superficie, dal bordo del vetro verso fuori, in linea con la crepa
SCRATCH = len(sys.argv) > 4
if SCRATCH:
    RAW = metal("vivo", (.97, .97, .98), .52, .05, bevel=.3, grime=.1); rnd = random.Random(4)
    def top(x, y):
        qx, qy = abs(x - W / 2) - (W / 2 - R), abs(y - H / 2) - (H / 2 - R); d = R - (math.hypot(max(qx, 0), max(qy, 0)) if qx > 0 and qy > 0 else max(qx, qy)); q = prof[:-1]
        if d <= q[0][0]: return q[1][1]
        for a, b in zip(q, q[1:]):
            if a[0] <= d <= b[0] and b[0] > a[0]: return a[1] + (b[1] - a[1]) * (d - a[0]) / (b[0] - a[0])
        return q[-2][1]
    def groove(x0, y0, x1, y1, width, depth, n=46, wob=.35):
        L_ = math.hypot(x1 - x0, y1 - y0); tx, ty = (x1 - x0) / L_, (y1 - y0) / L_; v, f, o = [], [], 0
        for i in range(n + 1):
            t = i / n; o += rnd.gauss(0, wob) * .5; o *= .9; x, y = x0 + tx * L_ * t - ty * o, y0 + ty * L_ * t + tx * o; k = max(.06, min(1, t * 7 + .5) * (1 - t) ** .55) * rnd.uniform(.8, 1.15); w_, z = width * k / 2, top(x, y); e = 4
            g = w_ * (1 + e / (depth * k)) if k > .1 else w_ * 3
            v += [P(x, y, z - depth * k), P(x - ty * g, y + tx * g, z + e), P(x + ty * g, y - tx * g, z + e)]
        for i in range(n): a = 3 * i; f += [(a, a + 3, a + 4, a + 1), (a + 1, a + 4, a + 5, a + 2), (a + 2, a + 5, a + 3, a)]
        f += [(0, 1, 2), (3 * n, 3 * n + 2, 3 * n + 1)]; o_ = mesh("solco", v, f, (RAW,), smooth=False); bpy.context.view_layer.objects.active = o_; o_.select_set(True); bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT"); bpy.ops.mesh.normals_make_consistent(inside=False); bpy.ops.object.mode_set(mode="OBJECT"); o_.select_set(False); return o_
    for g in ((379, 86, 426, 62, 5.6, 1.5, 60, .7), (383, 84.6, 416, 67.5, 2.4, 2.1, 46, .7), (389, 87, 413, 76.3, 2., .9), (396, 71.5, 418, 59.6, 1.8, .9), (402, 81.5, 426, 70.5, 1.4, .8)): cut(ring, [groove(*g)])
# ---- viti a brugola, teste bombate, ognuna girata a modo suo
for i, (x, y) in enumerate(screws):
    pr = [(0, 9.6), (4, 9.6), (9.5, 9.4), (12.2, 8.6), (13.9, 7.), (14.7, 4.8), (14.8, -6), (0, -6)]; n = 96; v = [P(x, y, 9.6)]; f = []
    for r, z in pr[1:-1]: v += [P(a, b, z) for a, b in circ(x, y, r, n)]
    for k in range(n): f.append((0, 1 + k, 1 + (k + 1) % n))
    for q in range(len(pr) - 3): f += [(1 + q * n + k, 1 + (q + 1) * n + k, 1 + (q + 1) * n + (k + 1) % n, 1 + q * n + (k + 1) % n) for k in range(n)]
    f.append(tuple(1 + (len(pr) - 3) * n + k for k in range(n))); o = mesh("vite", v, f, (STEEL, SIDE), smooth=False)
    bpy.context.view_layer.objects.active = o; o.select_set(True); bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT"); bpy.ops.mesh.normals_make_consistent(inside=False); bpy.ops.object.mode_set(mode="OBJECT"); o.select_set(False)
    cut(o, [prism("brugola", circ(x, y, 7.6, 6, .3 + i * .71), 1.2, 30, (SIDE,))])
# finestrelle spente nelle sedi laterali
for x in (26.5, W - 26.5):
    for k in range(10): prism("led", rr(x - 7.5, 128 + k * 26, 15, 22, 3), -2, 4.5, (plain("led", (.012, .013, .014), .55, .9, 0) if not bpy.data.materials.get("led") else bpy.data.materials["led"],))
bpy.ops.mesh.primitive_plane_add(size=12, location=(0, 0, -.14)); bpy.context.object.data.materials.append(RUB)
# ---- luci: studio con pannelli morbidi
S.world = bpy.data.worlds.new("w"); S.world.use_nodes = True; N, L = S.world.node_tree.nodes, S.world.node_tree.links; e = N.new("ShaderNodeTexEnvironment"); e.image = bpy.data.images.load(os.path.join(bpy.utils.resource_path("LOCAL"), "datafiles/studiolights/world/studio.exr")); L.new(e.outputs[0], N["Background"].inputs[0]); N["Background"].inputs[1].default_value = .55
def area(loc, sx, sy, power, c=(1, 1, 1)):
    l = bpy.data.lights.new("a", "AREA"); l.shape = "RECTANGLE"; l.size, l.size_y, l.energy, l.color = sx, sy, power, c; o = bpy.data.objects.new("a", l); col.objects.link(o); o.location = loc
    from mathutils import Vector
    o.rotation_euler = (-Vector(loc)).to_track_quat("-Z", "Y").to_euler()
area((-5, 6, 6.5), 4, 2.2, 620, (1, .97, .93)); area((6.5, 1, 4), 1.1, 6, 170, (.86, .93, 1)); area((-2.2, 3.4, 11), 5, 1.3, 330); area((3.5, -4.5, 9), 3, .8, 70, (.9, .95, 1))
cam = bpy.data.cameras.new("c"); cam.sensor_fit = "VERTICAL"; cam.sensor_height = 24; cam.lens = 24 * 13.9 / (H / U); co = bpy.data.objects.new("c", cam); co.location = (0, 0, 14); col.objects.link(co); S.camera = co
S.render.engine = "CYCLES"; S.cycles.samples = SPP; S.cycles.use_denoising = True; S.cycles.device = "CPU"; S.render.resolution_x, S.render.resolution_y = round(W * Z), round(H * Z); S.view_settings.view_transform = "AgX"; S.view_settings.look = "AgX - Medium High Contrast"; S.render.image_settings.file_format = "PNG"; S.render.filepath = OUT
if SCRATCH: S.render.use_border = True; S.render.border_min_x, S.render.border_max_x, S.render.border_min_y, S.render.border_max_y = .80, 1, .74, .95
bpy.ops.render.render(write_still=True)
