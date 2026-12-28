"""Tworzy pliki .json shaderów z faktycznie używanych uniformów (wymaga: pip install moderngl, EGL)."""
import json, os, re, moderngl
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/kataklizm/shaders')
VERT = {'flood': 'flood', 'flame': 'flame', 'vehicle': 'vehicle'}
ctx = moderngl.create_standalone_context(backend='egl')

def source(path, seen):
    out = []
    for line in open(path, encoding='ascii'):
        m = re.match(r'\s*#moj_import\s*<kataklizm:(.+)>', line)
        if not m: out.append(line.rstrip('\n'))
        elif m.group(1) not in seen:
            seen.add(m.group(1)); out.append(source(f'{ROOT}/include/{m.group(1)}', seen))
    return '\n'.join(out)

for f in sorted(os.listdir(f'{ROOT}/core')):
    if not f.endswith('.fsh'): continue
    name = f[:-4]; vert = VERT.get(name, 'screen')
    p = ctx.program(vertex_shader=source(f'{ROOT}/core/{vert}.vsh', set()), fragment_shader=source(f'{ROOT}/core/{f}', set()))
    samplers, uniforms = [], []
    for k in p:
        u = p[k]
        if not isinstance(u, moderngl.Uniform): continue
        if u.gl_type == 0x8B5E: samplers.append({'name': k})
        elif u.gl_type == 0x8B5C: uniforms.append({'name': k, 'type': 'matrix4x4', 'count': 16, 'values': [1.0 if i % 5 == 0 else 0.0 for i in range(16)]})
        else:
            n = {0x1406: 1, 0x8B50: 2, 0x8B51: 3, 0x8B52: 4}[u.gl_type]
            uniforms.append({'name': k, 'type': 'float', 'count': n, 'values': [0.0] * n})
    json.dump({'vertex': f'kataklizm:{vert}', 'fragment': f'kataklizm:{name}', 'samplers': samplers, 'uniforms': uniforms}, open(f'{ROOT}/core/{name}.json', 'w'), indent=1)
    print(name, len(samplers), len(uniforms))
