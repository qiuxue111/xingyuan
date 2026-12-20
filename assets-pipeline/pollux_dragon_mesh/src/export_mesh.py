"""Convert the supplied PMX bind pose without simplification. Also emit UV-space attributes for the texture shader."""
from pmx import *
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import connected_components
from collections import Counter
import json

MATS=['body','eyes','wings']
def partition(p):
    v=p.vpart[p.faces]
    assert (v.min(1)==0).__or__(v.min(1)==v.max(1)).all()
    # At most two groups occur on any one face. Median of three is the majority.
    out=np.sort(v,axis=1)[:,1]
    assert ((v==out[:,None]).sum(1)>=2).all()
    return out

def arrays(p):
    tri=p.faces[:,[0,2,1]]
    x=p.mc[tri]
    original=p.norm[tri]
    n=np.cross(x[:,1]-x[:,0],x[:,2]-x[:,0])
    n/=np.linalg.norm(n,axis=1)[:,None]
    dots=(original*n[:,None]).sum(2)
    fixed=original.copy()
    # When a stylized interpolated corner points away from its geometric front,
    # split only that normal and move it into the front hemisphere.
    bad=dots<=0.
    fixed[bad]+=((.40-dots)[:,:,None]*n[:,None])[bad]
    fixed/=np.linalg.norm(fixed,axis=-1)[:,:,None]
    uv=p.uv.copy()
    uv[:,1]=1.-uv[:,1]
    assert (uv>=0).all() and (uv<=1).all()
    assert ((fixed*n[:,None]).sum(2)>0).all()
    return tri,uv,fixed,bad

def export(p):
    OBJ.mkdir(exist_ok=True,parents=True)
    TEX.mkdir(exist_ok=True,parents=True)
    tri,uv,fixed,bad=arrays(p)
    owner=partition(p)
    mtl=['# Pollux | diffuse RGBA only. The separate emission pass uses additive RGB.']
    for m in MATS:
        family='wing' if m=='wings' else 'body'
        rel='../../../textures/entity/pollux_dragon/pollux_'+family
        mtl += ['',f'newmtl {m}','Ka 0.000 0.000 0.000','Kd 1.000 1.000 1.000','Ks 0.000 0.000 0.000','d 1.000','illum 1',f'map_Kd {rel}_spectral.png',f'# RenderType.eyes {rel}_glow.png']
    (OBJ/'pollux_dragon.mtl').write_text('\n'.join(mtl)+'\n',encoding='ascii')
    for ix,part in enumerate(NAMES):
        pivot=PIVOTS[ix]
        rows=np.where(owner==ix)[0]
        # One aligned v/vt/vn index per unique position/UV/shading tuple.
        data=np.concatenate([p.mc[tri[rows]]-pivot,uv[tri[rows]],fixed[rows]],axis=2)
        data=np.round(data.reshape(-1,8),9)
        a,inv=np.unique(data,axis=0,return_inverse=True)
        faces=inv.reshape(-1,3)+1
        s=['# Pollux | units MC | +Y up, +Z forward | CCW | OBJ bottom-left UV',
           '# pivot_mc '+' '.join(f'{v:.9f}' for v in pivot),'mtllib pollux_dragon.mtl',f'o pollux_{part}']
        for key,vals in [('v',a[:,:3]),('vt',a[:,3:5]),('vn',a[:,5:8])]:
            s+= [key+' '+' '.join(f'{x:.9f}' for x in r) for r in vals]
        for mi,m in enumerate(MATS):
            group=faces[p.mat[rows]==mi]
            if len(group):
                s.append('usemtl '+m)
                s.extend('f '+' '.join(f'{v}/{v}/{v}' for v in f) for f in group)
        (OBJ/f'pollux_{part}.obj').write_text('\n'.join(s)+'\n',encoding='ascii',newline='\n')
        print(part,len(a),len(rows),Counter(map(int,p.mat[rows])),(a[:,:3].min(0)+pivot).round(4),(a[:,:3].max(0)+pivot).round(4))

def islands(t,uv):
    _,keys=np.unique(np.round(uv,6),axis=0,return_inverse=True)
    ids=keys[t]
    g=csr_matrix((np.ones(ids.size),(ids.ravel(),np.roll(ids,1,axis=1).ravel())),shape=(keys.max()+1,)*2)
    _,labs=connected_components(g,directed=False)
    ls=labs[ids[:,0]]
    k,idx,c=np.unique(ls,return_counts=True,return_inverse=True)
    return c[idx]

def shader_data(p):
    # Continuous UV charts, membership by original material and bone, plus world position.
    # Topological silhouette edges come from position-welded triangles, never from atlas seams.
    _,vi=np.unique(np.round(p.mc,5),axis=0,return_inverse=True)
    for bi,name in enumerate(['body','wing']):
        sel=(p.mat==2) if bi else (p.mat!=2)
        t=p.faces[sel]
        ids=vi[t]
        edges=np.sort(np.stack([ids,np.roll(ids,-1,axis=1)],axis=2),axis=2)
        _,ei,ec=np.unique(edges.reshape(-1,2),axis=0,return_counts=True,return_inverse=True)
        boundary=(ec[ei].reshape(-1,3)==1)
        tags=np.zeros(len(t),int)
        bones=np.array([b[1] for b in p.bones])
        if bi:
            chart=islands(t,p.uv)
            # Paired membrane panels in the supplied wing atlas.
            tags[np.isin(chart,[716,496,488])]=1
            tags[chart==500]=2
        else:
            for i,n in enumerate(bones):
                a=(p.dominant[t]==i).sum(1)>=2
                if 'feather' in n:tags[a]=1
                if 'chest_feather' in n:tags[a]=2
                if 'tongue' in n:tags[a]=3
                if 'horn' in n:tags[a]=4
            tags[p.mat[sel]==1]=5
        at=np.column_stack((tags,boundary,p.uv[t].reshape(-1,6),p.mc[t].reshape(-1,9)))
        at.astype('<f4').tofile(WORK/(name+'.uvbin'))
        print(name,'chart flags',np.unique(tags,return_counts=True),'open edges',boundary.sum())
if __name__=='__main__':
    p=Pollux()
    export(p)
    shader_data(p)
