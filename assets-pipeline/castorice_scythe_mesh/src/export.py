from sculpt import *
from PIL import Image
import io
def dumps(a):return json.dumps(a,ensure_ascii=False,separators=(',',':'))
def texture(name,n,gray):
 if gray:
  buf=io.BytesIO();Image.new('RGBA',(16,16),(192,195,202,255)).save(buf,'PNG');img=buf.getvalue()
 else:img=(D/'textures'/(name+'.png')).read_bytes()
 size=16 if gray else 1024
 return dict(name=name+'.png',folder='',namespace='',id=str(n),width=size,height=size,uv_width=1024,uv_height=1024,
             visible=True,uuid=uid(name),internal=True,saved=True,render_mode='default',render_sides='front',
             source='data:image/png;base64,'+base64.b64encode(img).decode('ascii'))
def bb(gray):
 label='castorice_mesh_final_clay' if gray else 'castorice_mesh_final'
 tx=[texture('clay',0,True)] if gray else [texture('castorice_scythe_'+s,k,False) for k,s in enumerate(['body','blade'])]
 gr=[];tree=[];els=[]
 for gi,group in enumerate(dict.fromkeys(a[0] for a in assets)):
  gr.append(dict(name=group,uuid=uid(group),origin=[0,0,0],children=[],color=gi,isOpen=False))
  branch=dict(uuid=uid(group),children=[],isOpen=False);tree.append(branch)
  for g,name,mat,p,uv,f in assets:
   if group!=g:continue
   branch['children'].append(uid(name))
   keys=['v%03x'%j for j in range(len(p))]
   vv=dict(zip(keys,p.round(6).tolist()))
   tex=0 if gray or gi else 1
   faces={'f%04x'%k:dict(vertices=[keys[j] for j in row],uv={keys[j]:uv[j].round(4).tolist() for j in row},texture=tex) for k,row in enumerate(f)}
   els.append(dict(type='mesh',uuid=uid(name),name=name,color=gi,origin=[0,0,0],rotation=[0,0,0],vertices=vv,faces=faces,export=True,visibility=True,shading='smooth'))
 m=dict(meta=dict(format_version='5.0',model_format='free',box_uv=False),name=label,resolution={'width':1024,'height':1024},
        elements=els,groups=gr,outliner=tree,textures=tx)
 path=(D/'checks' if gray else D)/(label+'.bbmodel')
 path.write_text(dumps(m),encoding='utf8')
 print(path)
def generic():
 folder=D/'obj';folder.mkdir(exist_ok=True)
 for channel in ['body','blade']:
  title='castorice_scythe_'+channel
  mtl='newmtl '+title+'\nKa '+('1 1 1' if channel=='blade' else '0 0 0')+'\nKd 1 1 1\nKs 0 0 0\nd 1\nillum 1\nmap_Kd ../textures/'+title+'.png\n'
  if channel=='blade':mtl+='Ke 1 1 1\nmap_Ke ../textures/'+title+'.png\n'
  (folder/(title+'.mtl')).write_text(mtl,encoding='ascii')
  lines=['mtllib '+title+'.mtl']
  nv=nt=nn=1
  for g,name,mat,p,uv,f in assets:
   if (g.startswith('01'))!=(channel=='blade'):continue
   lines+=['o '+name.replace(' ','_'),'usemtl '+title]
   lines+=['v %.7f %.7f %.7f'%tuple(k) for k in p]
   lines+=['vt %.8f %.8f'%(u/1024,1-v/1024) for u,v in uv]
   tri=p[f];facen=unit(np.cross(tri[:,1]-tri[:,0],tri[:,2]-tri[:,0]))
   near=[[] for _ in p]
   for r,tri_ids in enumerate(f):
    for k in tri_ids:near[k].append(r)
   # Split normals at the knife edge, polish soft folds with neighbouring corner normals
   threshold=0.77 if mat in ('blade','barb','lance','thorn','rose','violet') else .33
   normtable={};faces=[]
   for r,tri_ids in enumerate(f):
    indices=[]
    for k in tri_ids:
     sel=facen[near[k]]
     normal=tuple(unit(sel[(sel@facen[r])>threshold].sum(axis=0)).round(7))
     index=normtable.setdefault(normal,nn+len(normtable))
     indices.append('%d/%d/%d'%(nv+k,nt+k,index))
    faces.append('f '+' '.join(indices))
   lines+=['vn %.7f %.7f %.7f'%k for k in normtable];lines.extend(faces)
   nv+=len(p);nt+=len(p);nn+=len(normtable)
  (folder/(title+'.obj')).write_text('\n'.join(lines)+'\n',encoding='ascii')
def inspect():
 stat={}
 for g,name,mat,p,uv,f in assets:
  tri=p[f];a=np.cross(tri[:,1]-tri[:,0],tri[:,2]-tri[:,0])
  t=uv[f];b=t[:,1]-t[:,0];c=t[:,2]-t[:,0];jac=b[:,0]*c[:,1]-b[:,1]*c[:,0]
  n=np.linalg.norm(a,axis=1)
  if n.min()<1e-8 or abs(jac).min()<1e-6:print(name,'degenerate',n.min(),abs(jac).min())
  if mat not in ['pearl']:
   wrong=a[:,2]*jac>0
   # paired front and reverse sides naturally have opposite signs
   if 'reverse' not in name:
    pfront=np.arange(len(wrong))
    mask=jac>0
    m=min(sum(a[mask,2]<0),sum(a[mask,2]>0))
    if m:print('check',name,m,'of',len(f)//2)
  stat[name]=dict(section=g,material=mat,vertices=len(p),triangles=len(f),smallest_area=round(float(n.min()/2),9))
 s=dict(parts=stat,triangles=sum(len(a[-1]) for a in assets),closed_components=len(assets))
 print(len(assets),s['triangles'])
 (D/'checks'/'geometry.json').write_text(json.dumps(s,indent=2))
 (D/'work'/'uv.json').write_text(json.dumps(rect))
if __name__=='__main__':
 inspect()
 gray='--clay' in sys.argv
 if not gray:generic()
 bb(gray)


