"""Read PMX 2.0 vertex skin, index, texture, material and hierarchy streams."""
from pathlib import Path
import os, struct, zipfile
import numpy as np
ROOT=Path(__file__).resolve().parents[1]
WORK=ROOT/'work'
EXPORT=ROOT/'export'/'neoforge_1.21.1'
OBJ=EXPORT/'models/entity/pollux_dragon'
TEX=EXPORT/'textures/entity/pollux_dragon'
ZIP=Path(os.environ.get('POLLUX_PMX_ZIP', 'work/Pollux_by_Pandappuccino.zip'))
NAMES=['body','jaw','wing_l','wing_r','tail']
BONES=[3,25,135,57,84]
PIVOTS=np.array([[0.,0.,0.],[0.,1.577,1.027],[.167,.418,.407],[-.167,.418,.407],[0.,-.008,-1.590]])
def transform(xyz):
    return (np.asarray(xyz, np.float64)-[0.,44.05,-4.68])*[.042,.042,-.042]

class Pollux:
    def __init__(self):
        WORK.mkdir(exist_ok=True)
        with zipfile.ZipFile(ZIP) as z:
            for f in ('Pollux.pmx','Textures/Servant_CastoriceServant_00_Body_Color_A_L.png','Textures/Servant_CastoriceServant_00_Wing_Color.png'):
                (WORK/Path(f).name).write_bytes(z.read(f))
        f=(WORK/'Pollux.pmx').open('rb')
        def read(fmt):return struct.unpack('<'+fmt,f.read(struct.calcsize('<'+fmt)))
        def one(fmt):return read(fmt)[0]
        assert f.read(4)==b'PMX '
        self.version=one('f')
        enc,extra,vi,ti,mi,bi,moi,ri=read('B'*one('B'))
        ix={1:'b',2:'h',4:'i'}
        b=ix[bi]
        def string():return f.read(one('i')).decode('utf-8' if enc else 'utf-16le')
        self.header=[string() for i in range(4)]
        nv=one('i')
        self.pos=np.empty((nv,3)); self.normal=np.empty_like(self.pos)
        self.uv=np.empty((nv,2)); self.bids=np.full((nv,4),-1,dtype=int)
        self.weights=np.zeros((nv,4))
        for i in range(nv):
            self.pos[i]=read('3f');self.normal[i]=read('3f');self.uv[i]=read('2f')
            f.read(16*extra)
            k=one('B')
            if k==0:
                self.bids[i,0]=one(b);self.weights[i,0]=1.
            elif k==1 or k==3:
                self.bids[i,:2]=read(b*2)
                w=one('f');self.weights[i,:2]=[w,1-w]
                if k==3:f.read(36)
            elif k in (2,4):
                self.bids[i]=read(b*4);self.weights[i]=read('4f')
            else:raise ValueError(k)
            f.read(4)
        self.faces=np.frombuffer(f.read(one('i')*vi),dtype='<u'+str(vi)).astype(np.int32).reshape(-1,3)
        self.tex=[string() for i in range(one('i'))]
        self.materials=[];mats=[]
        for i in range(one('i')):
            name,en=string(),string()
            diffuse=read('4f');f.read(28)
            flag=one('B')
            f.read(20)
            tex,sphere=read(ix[ti]*2)
            sphere_type,toon_shared=read('2B')
            f.read(1 if toon_shared else ti)
            memo=string();cnt=one('i')//3
            self.materials.append((name,en,flag,tex,cnt,diffuse))
            mats.extend([i]*cnt)
        self.mat=np.array(mats)
        assert len(mats)==len(self.faces)
        self.bones=[]
        for i in range(one('i')):
            name,en=string(),string();xyz=read('3f')
            par,layer,flag=read(b+'iH')
            f.read(bi if flag&1 else 12)
            if flag&0x300:f.read(bi+4)
            if flag&0x400:f.read(12)
            if flag&0x800:f.read(24)
            if flag&0x2000:f.read(4)
            if flag&0x20:
                f.read(bi+8)
                for k in range(one('i')):
                    f.read(bi)
                    if one('B'):f.read(24)
            self.bones.append((name,en,par,xyz))
        f.close()
        self.bp=transform([x[3] for x in self.bones])
        def owner(i):
            while i>=0:
                if i in BONES[1:]:return BONES.index(i)
                i=self.bones[i][2]
            return 0
        self.groups=np.array([owner(i) for i in range(len(self.bones))])
        self.dominant=self.bids[np.arange(nv),self.weights.argmax(axis=1)]
        self.vpart=self.groups[self.dominant]
        self.mc=transform(self.pos)
        self.norm=self.normal*[1,1,-1]
        self.norm/=np.linalg.norm(self.norm,axis=1,keepdims=True)

def face_stats(mc,norm,faces):
    a,b,c=mc[faces].transpose(1,0,2)
    cross=np.cross(b-a,c-a)
    area2=np.linalg.norm(cross,axis=1)
    n=norm[faces].mean(axis=1)
    dp=(cross*n).sum(axis=1)/np.maximum(area2*np.linalg.norm(n,axis=1),1e-30)
    return area2,dp

if __name__=='__main__':
    p=Pollux()
    print(p.version,p.header,p.tex,p.materials)
    print(len(p.mc),len(p.faces),len(p.bones),p.mc.min(0),p.mc.max(0),p.uv.min(0),p.uv.max(0))
    ar,dp=face_stats(p.mc,p.norm,p.faces)
    for i in range(3):
        sel=p.mat==i;v=np.unique(p.faces[sel]); uv=p.uv[v]
        print(i,'area0',sum(ar[sel]<1e-13),'cos',np.percentile(dp[sel],[0,1,10,50,90,99,100]),'neg',sum(dp[sel]<0),'uv',uv.min(0),uv.max(0),'outside',np.sum(np.any((uv>1)|(uv<0),axis=1)))
        print('parts',np.bincount(p.vpart[v]))
    print('face mixes',np.unique(np.sort(p.vpart[p.faces],axis=1),axis=0,return_counts=True))
    for i,(name,en,par,pos) in enumerate(p.bones):
        print(i,name,en,par,p.groups[i],np.round(p.bp[i],5),int((p.dominant==i).sum()))
