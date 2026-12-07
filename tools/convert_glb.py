#!/usr/bin/env python3
"""Converts a skinned, animated glTF/GLB first-person rig into CATACLYSM's compact runtime format.

Output (little-endian) <name>.fpsr:
  magic 'FPSR', version u32
  meshes u32; per mesh: texture index u32, vertex count u32, index count u32,
        vertices: pos(3f) normal(3f) uv(2f) joints(4 u8) weights(4 u8, normalised)  [40 bytes]
        indices: u32 * count
  joints u32
  clips u32; per clip: name (u16 len + utf8), fps f32, frames u32, then frames*joints*12 floats (3x4 row-major skin matrices)
Skin matrices map rest vertices straight to model space: jointWorld * inverseBind (scene root transforms included).
Textures are written next to it as <name>_<i>.png (diffuse only, downscaled).

Usage: python3 tools/convert_glb.py model.glb out_dir name [texture_size]
"""
import json, struct, sys, io, os
import numpy as np
from PIL import Image

FPS = 60

def load(path):
    f = open(path, 'rb').read()
    clen, = struct.unpack('<I', f[12:16])
    j = json.loads(f[20:20 + clen])
    off = 20 + clen
    blen, = struct.unpack('<I', f[off:off + 4])
    binc = f[off + 8: off + 8 + blen]
    return j, binc

CT = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NC = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'MAT4': 16}

def accessor(j, b, i):
    a = j['accessors'][i]
    bv = j['bufferViews'][a['bufferView']]
    dt = np.dtype(CT[a['componentType']])
    n = NC[a['type']]
    start = bv.get('byteOffset', 0) + a.get('byteOffset', 0)
    stride = bv.get('byteStride', 0) or dt.itemsize * n
    cnt = a['count']
    raw = np.frombuffer(b, dtype=np.uint8, count=stride * (cnt - 1) + dt.itemsize * n, offset=start)
    arr = np.lib.stride_tricks.as_strided(raw, shape=(cnt, dt.itemsize * n), strides=(stride, 1)).copy()
    out = arr.view(dt).reshape(cnt, n)
    if a.get('normalized'):
        out = out.astype(np.float32) / np.iinfo(dt).max
    return out

def quat_to_mat(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])

def trs(t, r, s):
    m = np.eye(4)
    m[:3, :3] = quat_to_mat(r) * np.array(s)[None, :]
    m[:3, 3] = t
    return m

def slerp(a, b, f):
    d = np.dot(a, b)
    if d < 0:
        b = -b; d = -d
    if d > 0.9995:
        r = a + (b - a) * f
        return r / np.linalg.norm(r)
    th = np.arccos(d)
    return (np.sin((1 - f) * th) * a + np.sin(f * th) * b) / np.sin(th)

def sample(times, values, t, path, interp):
    if t <= times[0]: return values[0]
    if t >= times[-1]: return values[-1]
    k = np.searchsorted(times, t) - 1
    f = (t - times[k]) / (times[k + 1] - times[k])
    if interp == 'STEP': return values[k]
    if path == 'rotation': return slerp(values[k], values[k + 1], f)
    return values[k] * (1 - f) + values[k + 1] * f

def main():
    path, outdir, name = sys.argv[1], sys.argv[2], sys.argv[3]
    texsize = int(sys.argv[4]) if len(sys.argv) > 4 else 1024
    j, b = load(path)
    nodes = j['nodes']
    parent = {}
    for i, n in enumerate(nodes):
        for c in n.get('children', []): parent[c] = i
    rest = []
    for n in nodes:
        if 'matrix' in n:
            m = np.array(n['matrix']).reshape(4, 4).T
            t = m[:3, 3]; sc = np.linalg.norm(m[:3, :3], axis=0); rm = m[:3, :3] / sc
            # matrix -> quaternion
            tr = np.trace(rm)
            if tr > 0:
                s = np.sqrt(tr + 1) * 2; q = [(rm[2,1]-rm[1,2])/s, (rm[0,2]-rm[2,0])/s, (rm[1,0]-rm[0,1])/s, 0.25*s]
            else:
                i = np.argmax(np.diag(rm)); jx = (i + 1) % 3; kx = (i + 2) % 3
                s = np.sqrt(1 + rm[i,i] - rm[jx,jx] - rm[kx,kx]) * 2
                q = [0, 0, 0, 0]; q[i] = 0.25 * s; q[3] = (rm[kx,jx]-rm[jx,kx])/s; q[jx] = (rm[jx,i]+rm[i,jx])/s; q[kx] = (rm[kx,i]+rm[i,kx])/s
            rest.append([np.array(t), np.array(q), np.array(sc)])
        else:
            rest.append([np.array(n.get('translation', [0, 0, 0]), float), np.array(n.get('rotation', [0, 0, 0, 1]), float), np.array(n.get('scale', [1, 1, 1]), float)])
    order = []
    def visit(i):
        order.append(i)
        for c in nodes[i].get('children', []): visit(c)
    for i in range(len(nodes)):
        if i not in parent: visit(i)

    def world_mats(local):
        w = [None] * len(nodes)
        for i in order:
            m = trs(*local[i])
            w[i] = m if i not in parent else w[parent[i]] @ m
        return w

    skin = j['skins'][0]
    joints = skin['joints']
    ibm = accessor(j, b, skin['inverseBindMatrices']).reshape(-1, 4, 4).transpose(0, 2, 1)

    # meshes (skinned, attached to nodes that use the skin)
    mesh_out = []
    tex_of_material = {}
    for ni, n in enumerate(nodes):
        if 'mesh' not in n: continue
        for p in j['meshes'][n['mesh']]['primitives']:
            at = p['attributes']
            pos = accessor(j, b, at['POSITION']).astype(np.float32)
            nor = accessor(j, b, at['NORMAL']).astype(np.float32)
            uv = accessor(j, b, at['TEXCOORD_0']).astype(np.float32)
            jo = accessor(j, b, at['JOINTS_0']).astype(np.int32)
            we = accessor(j, b, at['WEIGHTS_0']).astype(np.float32)
            idx = accessor(j, b, p['indices']).astype(np.uint32).reshape(-1)
            mat = j['materials'][p['material']]
            ext = mat.get('extensions', {}).get('KHR_materials_pbrSpecularGlossiness', {})
            tex = (ext.get('diffuseTexture') or mat.get('pbrMetallicRoughness', {}).get('baseColorTexture'))['index']
            mesh_out.append(dict(node=ni, pos=pos, nor=nor, uv=uv, jo=jo, we=we, idx=idx, tex=tex, name=n.get('name')))
    texs = sorted(set(m['tex'] for m in mesh_out))
    for m in mesh_out: m['texslot'] = texs.index(m['tex'])

    # clips
    clips = []
    for a in j.get('animations', []):
        chans = {}
        dur = 0
        for ch in a['channels']:
            s = a['samplers'][ch['sampler']]
            times = accessor(j, b, s['input']).reshape(-1)
            vals = accessor(j, b, s['output']).astype(np.float64)
            interp = s.get('interpolation', 'LINEAR')
            if interp == 'CUBICSPLINE': vals = vals.reshape(len(times), 3, -1)[:, 1, :]
            chans.setdefault(ch['target']['node'], {})[ch['target']['path']] = (times, vals, interp)
            dur = max(dur, float(times[-1]))
        frames = max(2, int(round(dur * FPS)) + 1)
        mats = np.zeros((frames, len(joints), 3, 4), np.float32)
        for f in range(frames):
            t = f / FPS
            local = [list(r) for r in rest]
            for node, paths in chans.items():
                for path, (times, vals, interp) in paths.items():
                    v = sample(times, vals, t, path, interp)
                    local[node][{'translation': 0, 'rotation': 1, 'scale': 2}[path]] = v
            w = world_mats(local)
            for k, jn in enumerate(joints):
                mats[f, k] = (w[jn] @ ibm[k])[:3, :]
        clips.append((a.get('name', 'clip').split('|')[-1], frames, mats))
        print('clip', clips[-1][0], frames, 'frames')

    # bounds of first clip frame 0 (for calibration)
    m0 = clips[0][2][0]
    for m in mesh_out:
        v = np.c_[m['pos'], np.ones(len(m['pos']))]
        sk = np.zeros((len(v), 3))
        for c in range(4):
            sk += m['we'][:, c:c+1] * np.einsum('nij,nj->ni', m0[m['jo'][:, c]], v)
        print('mesh', m['name'], 'verts', len(v), 'bounds', sk.min(0).round(3), sk.max(0).round(3), 'tex', m['texslot'])

    os.makedirs(outdir, exist_ok=True)
    with open(os.path.join(outdir, name + '.fpsr'), 'wb') as o:
        o.write(b'FPSR'); o.write(struct.pack('<I', 1))
        o.write(struct.pack('<I', len(mesh_out)))
        for m in mesh_out:
            n = len(m['pos'])
            o.write(struct.pack('<III', m['texslot'], n, len(m['idx'])))
            we = m['we'] / np.maximum(m['we'].sum(1, keepdims=True), 1e-6)
            we8 = np.round(we * 255).astype(np.int32)
            we8[:, 0] += 255 - we8.sum(1)
            vb = np.zeros(n, dtype=[('p', '<f4', 3), ('n', '<f4', 3), ('uv', '<f4', 2), ('j', 'u1', 4), ('w', 'u1', 4)])
            vb['p'] = m['pos']; vb['n'] = m['nor']; vb['uv'] = m['uv']; vb['j'] = m['jo']; vb['w'] = np.clip(we8, 0, 255)
            o.write(vb.tobytes())
            o.write(m['idx'].astype('<u4').tobytes())
        o.write(struct.pack('<I', len(joints)))
        o.write(struct.pack('<I', len(clips)))
        for cname, frames, mats in clips:
            nb = cname.encode('utf8')
            o.write(struct.pack('<H', len(nb))); o.write(nb)
            o.write(struct.pack('<fI', FPS, frames))
            o.write(mats.astype('<f4').tobytes())
    # textures
    for slot, ti in enumerate(texs):
        img_i = j['textures'][ti]['source']
        bv = j['bufferViews'][j['images'][img_i]['bufferView']]
        data = b[bv.get('byteOffset', 0): bv.get('byteOffset', 0) + bv['byteLength']]
        im = Image.open(io.BytesIO(data)).convert('RGBA')
        print('texture', slot, im.size)
        im = im.resize((texsize, texsize), Image.LANCZOS)
        im.save(os.path.join(outdir, f'{name}_{slot}.png'), optimize=True)

if __name__ == '__main__':
    main()
