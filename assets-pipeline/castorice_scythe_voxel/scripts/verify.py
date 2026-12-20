"""Export Java item model assets directly from the saved bbmodel and run both official skill audits."""
from export import *
import subprocess, tempfile, hashlib, shutil, os
from collections import defaultdict
SKILL=Path.home()/'.gemini/config/skills/minecraft-modeling-item/scripts'
REPORTS=OUT/'audits'
NAME='castorice_gpt'
BOOK=OUT/(NAME+'.bbmodel')
d=json.loads(BOOK.read_text('utf8'))
def checksum(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def inspect():
    from shapely import Polygon, union_all
    shapes=[];points=[];levels=[]
    for e in d['elements']:
        assert e['rotation'][:2]==[0,0] and abs(e['rotation'][2])<=45.
        a,b=arr(e['from']),arr(e['to'])
        assert (a>=-16).all() and (b<=32).all() and (a<b).all()
        o=arr(e['origin'][:2])
        q=arr([[a[0],a[1]],[b[0],a[1]],[b[0],b[1]],[a[0],b[1]]])
        q=(q-o)@rot(e['rotation'][2]).T+o
        assert q.min()>=-16. and q.max()<=32.
        points.extend(q)
        shapes.append(Polygon(q))
        levels.append((a[-1],b[-1]))
    edges=defaultdict(set)
    same_face=[]
    for i,a in enumerate(shapes):
        for j,b in enumerate(shapes[:i]):
            shared=a.intersection(b).area
            if shared>1e-9 and max(levels[i][0],levels[j][0])<min(levels[i][1],levels[j][1]):
                edges[i].add(j);edges[j].add(i)
                if levels[i][0]==levels[j][0] or levels[i][1]==levels[j][1]:
                    same_face.append([d['elements'][i]['name'],d['elements'][j]['name']])
    linked={0}
    for _ in shapes: linked.update(set.union(*(edges[k] for k in linked)))
    assert len(linked)==len(shapes)
    assert not same_face,same_face
    blade=union_all([a for a,e in zip(shapes,d['elements']) if e['name'].startswith(('back_','arc_','crown_','crystal_wing','cutting_','heel'))])
    assert blade.geom_type=='Polygon' and not blade.interiors
    pearl=union_all([a for a,e in zip(shapes,d['elements']) if e['name'].startswith('pearl_')])
    convex=pearl.convex_hull
    full=union_all(shapes)
    holes=[dict(area=round(Polygon(p).area,5),bbox=rounded(p.bounds)) for p in full.interiors]
    fp=[e for e in d['elements'] if e['name'].startswith('pearl_')]
    assert len(fp)==8 and (convex.area-pearl.area)<.00001
    assert len(holes)==3
    aa=[Image.open(io.BytesIO(base64.b64decode(t['source'].split(',')[-1]))).convert('RGBA').getchannel('A').getextrema() for t in d['textures']]
    assert aa[0]==(255,255) and 0<aa[1][0]<255
    gray=json.loads((OUT/'gray/castorice_clay.bbmodel').read_text('utf8'))
    assert all((e[key]==f[key]) for e,f in zip(d['elements'],gray['elements']) for key in ('name','from','to','origin','rotation'))
    r=dict(sha256=checksum(BOOK),count=len(shapes),connected_3D=len(linked),common_z_planes_overlap=same_face,group_sizes={g['name']:len(out['children']) for g,out in zip(d['groups'],d['outliner'])},rotated_vertices_min=rounded([*np.min(points,axis=0),min(x[0] for x in levels)]),rotated_vertices_max=rounded([*np.max(points,axis=0),max(x[1] for x in levels)]),max_abs_z_rotation=max(abs(e['rotation'][-1]) for e in d['elements']),gray_same_geometry=True,front_projection_holes=holes,blade_holes=len(blade.interiors),pearl_hull_error=convex.area-pearl.area,pearl_facets=len(convex.simplify(.00001).exterior.coords)-1,alpha_ranges=aa)
    print(r)
    write_json(REPORTS/'geometry.json',r)
def emit(version):
    folder=OUT if version=='1.21.6' else OUT/'java-26.1'
    root=folder/'assets'/NAME
    key=NAME+':item/'+NAME
    model=dict(credit='Castorice | Java cuboid candidate',ambientocclusion=False,gui_light='front',textures={'particle':'#0','0':key,'1':key+'_blade' if version=='1.21.6' else {'sprite':key+'_blade','force_translucent':True}},elements=[],display=d['display'])
    for e in d['elements']:
        b={k:e[k] for k in ['name','from','to']}
        if not e['shade']:b['shade']=False
        if e['light_emission']:b['light_emission']=e['light_emission']
        if e['rotation'][2]:b['rotation']=dict(axis='z',angle=e['rotation'][2],origin=e['origin'])
        b['faces']={k:dict(uv=f['uv'],texture='#'+str(f['texture'])) for k,f in e['faces'].items() if f['texture'] is not None}
        model['elements'].append(b)
    for pic in d['textures']:
        decoded=base64.b64decode(pic['source'].split(',')[-1])
        f=root/'textures'/'item'/pic['name']
        f.parent.mkdir(exist_ok=True,parents=True)
        if f.exists() and f.read_bytes()==decoded:continue
        f.write_bytes(decoded)
    p=root/'models'/'item'/(NAME+'.json')
    write_json(p,model)
    write_json(root/'items'/(NAME+'.json'),{'model':{'type':'minecraft:model','model':key}})
    return p,root.parent
def check(src,assets,version,label):
    for kind in ('model','cost'):
        report=REPORTS/(f'{label}_java-{version}_{kind}.json')
        with tempfile.TemporaryDirectory(dir=OUT/'work') as tmp:
            dest=Path(tmp)/'audit.json'
            cmd=[sys.executable,str(SKILL/f'audit_{kind}.py'),str(src),'--assets-root',str(assets),'--profile','java-'+version,'--output',str(dest)]
            if kind=='cost':cmd.extend(['--plan',str(REPORTS/'cost_plan.json')])
            run=subprocess.run(cmd,capture_output=True,text=True,encoding='utf8',errors='replace')
            if run.returncode!=0: print(run.stdout[:2000],run.stderr);run.check_returncode()
            r=json.loads(dest.read_text('utf8'))
            print(report.name,run.returncode,r.get('metrics',r.get('warnings')),r.get('dependencies_complete'))
            assert r['dependencies_complete']
            os.replace(dest,report)
if __name__=='__main__':
    inspect()
    for version in ('1.21.6','26.1'):
        p,assets=emit(version)
        check(BOOK,assets,version,'editor')
        check(p,assets,version,'export')

