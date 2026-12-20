"""Round-trip OBJ reader and soft joint assembly shared by preview and verifier."""
from pmx import *
from scipy.spatial import cKDTree
from scipy.spatial.transform import Rotation

MATERIALS=['body','eyes','wings']
RADII=[0,.16,.72,.72,.50]
UPPER=np.array([0,1.43557584,1.47584907])
LOWER=np.array([0,1.43199146,1.45814826])
def unit(a):
    return a/np.maximum(np.linalg.norm(a,axis=-1,keepdims=True),1e-25)
def rotate(angles):
    return Rotation.from_euler('xyz',angles,degrees=True).as_matrix().T
def mouth(angle):
    return (UPPER+PIVOTS[1]+(LOWER-PIVOTS[1])@rotate([angle,0,0]))*.5

class Mesh:
    def __init__(self,index,body=None):
        self.id=index; self.name=NAMES[index]; self.pivot=PIVOTS[index]
        self.file=OBJ/('pollux_'+self.name+'.obj')
        a={'v':[],'vt':[],'vn':[]}
        mat=[];faces=[]
        m=-1
        for row in self.file.read_text('ascii').splitlines():
            key,*vs=row.split()
            if key in a:a[key].append([float(x) for x in vs])
            if key=='mtllib': assert vs==['pollux_dragon.mtl']
            if key=='usemtl':m=MATERIALS.index(vs[0])
            if key=='f':
                assert len(vs)==3 and m!=-1
                f=[tuple(map(int,s.split('/'))) for s in vs]
                assert all(len(t)==3 and t[0]==t[1]==t[2] and 1<=t[0]<=len(a['v']) for t in f)
                faces.append([t[0]-1 for t in f]);mat.append(m)
        self.pos=np.array(a['v']);self.uv=np.array(a['vt']);self.norm=np.array(a['vn'])
        self.f=np.array(faces,dtype=np.int32);self.mat=np.array(mat,dtype=np.int32)
        assert len(self.pos)==len(self.uv)==len(self.norm)==len(np.unique(self.f))
        self.bind=self.pos+self.pivot
        self.w=np.zeros((len(self.pos),1))
        if body is not None:
            d=cKDTree(body.bind).query(self.bind)[0]
            self.lock=d<=1e-6
            r=cKDTree(self.bind[self.lock]).query(self.bind)[0]
            t=np.minimum(1,r/RADII[index])
            self.w[:,0]=t*t*(3.-2*t)
    def pose(self,angles):
        m=rotate(angles)
        return self.bind+self.w*(self.pos@m-self.pos),unit(self.norm+self.w*(self.norm@m-self.norm))
def load():
    body=Mesh(0)
    return [body]+[Mesh(i,body) for i in range(1,5)]
def assemble(meshes,jaw=0,flap=0,sway=0,lift=0):
    angles=[[0,0,0],[jaw,0,0],[0,0,flap],[0,0,-flap],[lift,sway,0]]
    pos=[]; norm=[]; uv=[]; mat=[]; faces=[]; offset=0
    for part,pose in zip(meshes,angles):
        x,n=part.pose(pose)
        pos.append(x);norm.append(n);uv.append(part.uv*[1,-1]+[0,1])
        faces.append(part.f+offset);mat.append(part.mat);offset+=len(x)
    return tuple(np.ascontiguousarray(np.concatenate(items)) for items in (pos,norm,uv,mat,faces))

