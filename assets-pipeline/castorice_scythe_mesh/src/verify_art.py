"""Compare serialized BB topology, its external assets, and the two channels read back from OBJ."""
from pathlib import Path
from pack_neo import inputs
from shapely import Polygon,contains_xy,union_all
from PIL import Image
import numpy as np,json,base64,hashlib
D=Path(__file__).resolve().parents[1]
A=D.with_name('castorice_scythe_gpt')
def read(p):return json.loads(p.read_text(encoding='utf8'))
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
final=D/'castorice_mesh_final.bbmodel'
clay=D/'checks/castorice_mesh_final_clay.bbmodel'
m=read(final)
g=read(clay)
assert len(m['elements'])==len(g['elements'])==65 and len(m['textures'])==2
report=dict(editor_file=final.name,sha256=digest(final),triangles=0,meshes=len(m['elements']),groups=len(m['groups']),channels={},errors=[])
parts=[]
for i,(key,obj) in enumerate(inputs(D).items()):
 t=m['textures'][i]
 png=D/'textures'/t['name']
 assert png.read_bytes()==base64.b64decode(t['source'].split(',')[1])
 assert len(obj.pos)==len(obj.uv)
 faces=[];verts=[]
 for a,b in zip(m['elements'],g['elements']):
  assert a['vertices']==b['vertices'] and a['name']==b['name']
  if next(iter(a['faces'].values()))['texture']!=i: continue
  inds={n:j+len(verts) for j,n in enumerate(a['vertices'])}
  verts.extend(a['vertices'].values())
  for k,f in a['faces'].items():
   assert f['vertices']==b['faces'][k]['vertices'] and f['texture']==i
   indices=[inds[n] for n in f['vertices']]
   for n in f['vertices']:
    uv=obj.uv[inds[n]]
    assert np.allclose(f['uv'][n],np.array([uv[0],1-uv[1]])*1024,atol=.0001,rtol=0)
   faces.append(indices)
 assert np.allclose(obj.pos,verts,atol=.0000006,rtol=0)
 assert np.array_equal(obj.faces[:,:,0],faces) and np.array_equal(obj.faces[:,:,1],faces)
 report['channels'][key]=dict(triangles=len(faces),texture=png.name,texture_sha256=digest(png))
 report['triangles']+=len(faces)
 for t in obj.pos[obj.faces[:,:,0],:2]:
  poly=Polygon(t*[15.5,-15.5]+[224,484])
  if poly.area>1e-10:parts.append(poly)
assert 2500<=report['triangles']<=6000
shape=union_all(parts)
report['projection']={'method':'Solid silhouette only. Fixed orthographic front x=224+15.5X and y=484-15.5Y. Back mirrors x within the supplied back image. Pixel-centre membership versus maximum channel deviation from top-left RGB, threshold 20. No per-region fitting or opacity weighting.'}
for face in ['front','back']:
 ref=np.array(Image.open(D.with_name('castorice_scythe')/'ref'/('scythe_'+face+'_clean.png')).convert('RGB'),int)
 h,w=ref.shape[:2];Y,X=np.mgrid[:h,:w];X=X+.5 if face=='front' else w-X-.5;Y=Y+.5
 model=contains_xy(shape,X,Y)
 truth=np.abs(ref-ref[0,0]).max(2)>20
 report['projection'][face]=round(float((truth&model).sum()/(truth|model).sum()),5)
print(report)
for root,tag in [(A/'previews','blockbench'),(A/'gray','blockbench'),(D/'checks','gray_final'),(D/'views','final')]:
 for key in ['front','back','left','right','top','bottom','oblique','crown','orb_angle']+['zone'+str(i) for i in range(1,7)]:
  im=Image.open(root/tag/(key+'.png'))
  assert im.getbbox() and im.size==(1160,1160)
  im.load()
 for k in '01 02 03 04 05 06 views details'.split():
  with Image.open(root/('compare_'+tag)/(k+'.png')) as im:im.verify()
assert digest(D/'baseline/castorice_scythe.bbmodel')==read(D/'baseline/snapshot.json')['sha256']
for f in ['editor','export']:
 for t in ['1.21.6','26.1']:
  for mode in ['model','cost']:
   reportA=read(A/'audits'/(f+'_java-'+t+'_'+mode+'.json'))
   assert reportA['dependencies_complete'] and not reportA.get('errors') and not reportA.get('structural_errors') and reportA.get('within_declared_budgets',True)
assert digest(A/'castorice_gpt.bbmodel')==read(A/'audits/geometry.json')['sha256']
report['verified']=['Geometry identical in clay and finished model','BB face indices, positions, UVs equal to exported OBJ within text precision','Both PNGs match embedded data','All required orthographic captures and local comparison files decoded','Baseline snapshot checksum','Java model and cost audits rechecked']
(D/'checks/export_roundtrip.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')


