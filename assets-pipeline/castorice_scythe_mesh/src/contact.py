from sculpt import *
def where(a,b):
 # Ray/triangle test, finite edges. Excludes coincident items that only touch tangentially.
 d=np.roll(a,-1,axis=1)-a
 p=a.reshape(-1,3)[:,None,:];d=d.reshape(-1,3)[:,None,:]
 t=b[None,:,0];e=b[None,:,1]-t;f=b[None,:,2]-t
 det=np.cross(d,f)
 def dot(x,y):return np.sum(x*y,axis=-1)
 m=dot(det,e)
 inv=np.where(abs(m)>1.e-14,1/np.where(m==0,1,m),0)
 s=p-t
 u=dot(s,det)*inv
 q=np.cross(s,e)
 v=dot(d,q)*inv
 h=dot(f,q)*inv
 return np.where((u>0)&(v>0)&(u+v<1)&(h>1e-6)&(h<1-1e-6))
def run():
 adj=collections.defaultdict(list)
 for i,(_,name,_,p,uv,f) in enumerate(assets):
  for j,(_,other,_,q,uv2,g) in enumerate(assets[:i]):
   lo=np.maximum(p.min(0),q.min(0));hi=np.minimum(p.max(0),q.max(0))
   if (lo>hi).any():continue
   a=p[f];b=q[g]
   def mask(t):return t[((t.max(1)>=lo)&(t.min(1)<=hi)).all(1)]
   a=mask(a);b=mask(b)
   if where(a,b)[0].size or where(b,a)[0].size:adj[name].append(other);adj[other].append(name)
 vis=set()
 def visit(n):
  if n in vis:return
  vis.add(n)
  for v in adj[n]:visit(v)
 components=[]
 for g,name,*_ in assets:
  if name not in vis:
   before=vis.copy();visit(name);components.append(sorted(vis-before))
 print('Contact groups',[(len(k),k[:3]) for k in components])
 (D/'checks'/'joints.json').write_text(json.dumps(dict(surface_intersection_groups=components,intersections=adj),indent=2))
if __name__=='__main__':run()

