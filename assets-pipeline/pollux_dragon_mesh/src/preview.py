"""Offline multisampled, depth-sorted inspection renderer. Reads ONLY the exported OBJ files and corresponding PNGs."""
from model import *
import cv2, math, sys, time, os
from numba import njit,prange
RENDERS=ROOT/'renders'

def basis(az,el):
    az,el=np.radians([az,el])
    eye=np.array([np.sin(az)*np.cos(el),np.sin(el),np.cos(az)*np.cos(el)])
    right=np.array([np.cos(az),0,-np.sin(az)])
    return np.array([right,np.cross(eye,right),eye]).T

@njit(cache=True)
def fragments(p,f,width,height,start,layers,invscale):
    # Frontmost K hits, near to far, at pixel centres.
    depth=np.full((height,width,layers),-1.e6,dtype=np.float32)
    index=np.full((height,width,layers),-1,dtype=np.int32)
    for face in range(len(f)):
        a,b,c=f[face]
        x0,y0,z0=p[a];x1,y1,z1=p[b];x2,y2,z2=p[c]
        ylo=max(start,math.ceil(min(y0,y1,y2)))
        yhi=min(start+height-1,math.floor(max(y0,y1,y2)))
        if ylo>yhi:continue
        xlo=max(0,math.ceil(min(x0,x1,x2)))
        xhi=min(width-1,math.floor(max(x0,x1,x2)))
        det=(x1-x0)*(y2-y0)-(x2-x0)*(y1-y0)
        if abs(det)<1.e-10:continue
        d=1./det
        for y in range(ylo,yhi+1):
            v=y-start
            for x in range(xlo,xhi+1):
                s=((x-x0)*(y2-y0)-(y-y0)*(x2-x0))*d
                if s<0 or s>1:continue
                t=((y-y0)*(x1-x0)-(x-x0)*(y1-y0))*d
                if t<0 or t+s>1:continue
                u=1.-s-t
                z=(u*invscale[a]*z0+s*invscale[b]*z1+t*invscale[c]*z2)/(u*invscale[a]+s*invscale[b]+t*invscale[c])
                if z<=depth[v,x,layers-1]:continue
                k=layers-1
                while k>0 and depth[v,x,k-1]<z:
                    depth[v,x,k]=depth[v,x,k-1]
                    index[v,x,k]=index[v,x,k-1]
                    k-=1
                depth[v,x,k]=z;index[v,x,k]=face
    return index,depth

def ambient(pos,norm,f,count=52,size=1056):
    # Sample occlusion of a cosine-weighted hemisphere at each vertex.
    accum=np.zeros(len(pos)); total=accum.copy()
    for k in range(count):
        d=basis(137.50776*k,np.degrees(np.arcsin(2*(k+.5)/count-1)))
        p=pos@d
        factor=(size-6)/np.ptp(p[:,:2],axis=0).max()
        p[:,:2]=(p[:,:2]-p[:,:2].min(0))*factor+3
        ids,z=fragments(p,f,size,size,0,1,np.ones(len(p)))
        col,row=np.rint(p[:,:2]).astype(int).T
        delta=z[row,col,0]-p[:,2]
        dot=np.maximum(norm@d[:,2],0)
        occ=np.clip((delta-.023)*48,0,1)/(1.+np.square(delta/.65))
        accum+=dot*occ
        total+=dot
    return 1.-accum/np.maximum(total,.01)

@njit(inline='always')
def texel(a,x,y,ix,iy,q):
    return (a[iy,ix,q]*(1.-x)+a[iy,ix+1,q]*x)*(1.-y)+(a[iy+1,ix,q]*(1.-x)+a[iy+1,ix+1,q]*x)*y

@njit(cache=True,parallel=True)
def coat(screen,normal,uv,occ,faces,material,ids,depth,invscale,start,body,wing,day,background,bloom):
    h,w,layers=ids.shape
    for y in prange(h):
        for x in range(w):
            if ids[y,x,0]<0:continue
            opacity=1.
            r=0.;g=0.;b=0.
            er=0.;eg=0.;eb=0.
            for k in range(layers):
                f=ids[y,x,k]
                if f<0 or opacity<.012:break
                if k>0 and abs(depth[y,x,k]-depth[y,x,k-1])<1e-6: continue
                a,c,d=faces[f]
                x0,y0,z0=screen[a];x1,y1,z1=screen[c];x2,y2,z2=screen[d]
                det=(x1-x0)*(y2-y0)-(x2-x0)*(y1-y0)
                v=((x-x0)*(y2-y0)-(y+start-y0)*(x2-x0))/det
                t=((y+start-y0)*(x1-x0)-(x-x0)*(y1-y0))/det
                u=(1.-v-t)*invscale[a];v*=invscale[c];t*=invscale[d]
                den=1./(u+v+t);u*=den;v*=den;t*=den
                iswing=material[f]==2
                tex=wing if iswing else body
                tx=(uv[a,0]*u+uv[c,0]*v+uv[d,0]*t)*tex.shape[1]-.5
                ty=(uv[a,1]*u+uv[c,1]*v+uv[d,1]*t)*tex.shape[0]-.5
                ix=int(tx);iy=int(ty);tx-=ix;ty-=iy
                alpha=texel(tex,tx,ty,ix,iy,3)/255
                if alpha<.1:continue
                nx=normal[a,0]*u+normal[c,0]*v+normal[d,0]*t
                ny=normal[a,1]*u+normal[c,1]*v+normal[d,1]*t
                nz=normal[a,2]*u+normal[c,2]*v+normal[d,2]*t
                invlen=1./max(.0001,math.sqrt(nx*nx+ny*ny+nz*nz))
                if det>0:invlen=-invlen
                nx*=invlen;ny*=invlen;nz*=invlen
                ao=occ[a]*u+occ[c]*v+occ[d]*t
                key=max(0.,-.512*nx+.695*ny+.505*nz)
                side=max(0.,.85*nx+.3*ny-.437*nz)
                half=max(0.,-.301*nx+.402*ny+.865*nz)
                light=(.58+.48*key+.27*side)*(.45+.55*ao)
                if day:light=(.69+.39*key+.10*side)*(.61+.39*ao)
                rim=(1.-min(1.,abs(nz)))**3*(.32+.68*max(0.,ny))*ao
                shine=(half**27)*27.*ao
                if iswing: light=light*.73+.27
                if day:shine*=.45;rim*=.5
                else:
                    rim+=.35*ao*max(0.,-.22*nx-.82*ny+.38*nz)**3
                    light+=.085*(1.-key)
                weight=opacity*alpha
                r+=weight*(texel(tex,tx,ty,ix,iy,0)*light+rim*67+shine)
                g+=weight*(texel(tex,tx,ty,ix,iy,1)*light+rim*71+shine*.92)
                b+=weight*(texel(tex,tx,ty,ix,iy,2)*(light+.074)+rim*138+shine)
                if k==0:
                    er=texel(tex,tx,ty,ix,iy,4)
                    eg=texel(tex,tx,ty,ix,iy,5)
                    eb=texel(tex,tx,ty,ix,iy,6)
                opacity*=1.-alpha
            background[start+y,x,0]=r+opacity*background[start+y,x,0]+er
            background[start+y,x,1]=g+opacity*background[start+y,x,1]+eg
            background[start+y,x,2]=b+opacity*background[start+y,x,2]+eb
            bloom[start+y,x,0]=er
            bloom[start+y,x,1]=eg
            bloom[start+y,x,2]=eb
def readtex(family):
    def read(kind):
        return cv2.imdecode(np.fromfile(TEX/f'pollux_{family}_{kind}.png',np.uint8),cv2.IMREAD_UNCHANGED)[:,:,[2,1,0,3]]
    return np.ascontiguousarray(np.concatenate([read('spectral'),read('glow')],axis=2))

def studio(w,h):
    y,x=np.mgrid[:h,:w].astype(np.float32)
    x=(x+.5)/w;y=(y+.5)/h
    lum=np.exp(-2.75*((x-.47)**2+.76*(y-.45)**2))
    return np.stack([8+22*lum+8*y,12+19*lum+8*y,25+35*lum+21*y],axis=2)
def sunlight(pos,f,az):
    # Project the actual wings and tail onto the voxel landscape.
    a=np.radians(az)
    l=np.array([-.57*np.cos(a)+.34*np.sin(a),.57*np.sin(a)+.34*np.cos(a)])
    p=pos[:,[0,2]]-pos[:,1:2]*l
    uv=np.c_[(p+36)*24-.5,pos[:,1]]
    ids,_=fragments(uv,f,1728,1728,0,1,np.ones(len(p)))
    return ((ids[:,:,0]>=0).astype(np.float32)*.69,-36,36,-36,36)
def lens(az,el,pos,day,w,h,center=None,span=None):
    basis3=basis(az,el)
    screen=pos@basis3
    if day:
        plane=37.5
        invscale=1./(1.-screen[:,2]*(2*np.tan(np.radians(24))/plane))
        screen[:,:2]*=invscale[:,None]
    else:
        box_min=screen[:,:2].min(0);box_max=screen[:,:2].max(0)
        plane=span or max((box_max-box_min)*[1.,w/h])*1.12
        invscale=np.ones(len(screen))
        screen[:,:2]-=(box_min+box_max)*.5 if center is None else (np.array(center)@basis3)[:2]
    screen[:,:2]=screen[:,:2]*[w/plane,-w/plane]+[(w-1)*.5,(h-1)*.5]
    return screen,invscale,basis3

def render(meshes,tex,filename,az,el,res,pose=None,day=False,center=None,span=None,draft=False):
    t0=time.time()
    pos,norm,uv,mat,faces=assemble(meshes,**(pose or {}))
    ss=1 if draft else 2
    W,H=res
    if draft:W,H=W//2,H//2
    w,h=W*ss,H*ss
    ao=ambient(pos,norm,faces,16 if draft else 60,700 if draft else 1300)
    if day:
        import grass_scene
        rotation=rotate([6,0,0])
        pos=(pos@rotation-[0,.95,0])*2.15-basis(az,el)[:,0]*2.45
        norm=norm@rotation
        bg=grass_scene.render(w,h,az,el,37.5,11.5,shadow=sunlight(pos+[0,11.5,0],faces,az)).astype(np.float32)
    else:
        bg=cv2.resize(studio(900,540),(w,h),interpolation=cv2.INTER_CUBIC)
    screen,q,d=lens(az,el,pos,day,w,h,center,span)
    print(filename,'range',screen[:,:2].min(0),screen[:,:2].max(0),'size',w,h,flush=True)
    if center is None: assert (screen[:,:2].min(0)>1).all() and (screen[:,:2].max(0)<[w-1,h-1]).all()
    bloom=np.zeros_like(bg)
    for y in range(0,h,384):
        ids,z=fragments(screen,faces,w,min(384,h-y),y,6,q)
        coat(screen,norm@d,uv,ao,faces,mat,ids,z,q,y,*tex,day,bg,bloom)
        del ids,z
    if ss>1:
        bg=cv2.resize(bg,(W,H),interpolation=cv2.INTER_AREA)
        bloom=cv2.resize(bloom,(W,H),interpolation=cv2.INTER_AREA)
    for scale,sigma,amount in [(1,.00135,.28),(3,.005,.46),(7,.019,.62),(16,.041,.43)]:
        low=cv2.resize(bloom,(W//scale,H//scale),interpolation=cv2.INTER_AREA)
        light=cv2.GaussianBlur(low,(0,0),max(.6,W*sigma/scale))
        bg+=cv2.resize(light,(W,H),interpolation=cv2.INTER_LINEAR)*(amount*(.58 if day else 1.))
    # Soft roll-off on the overbright emissive pixels only.
    over=bg>223.
    bg[over]=223.+32.*(1.-np.exp(-(bg[over]-223.)/37.))
    out=np.clip(bg+.5,0,255).astype(np.uint8)
    dest=(WORK if draft else RENDERS)/(filename+'.png')
    cv2.imencode('.png',out[:,:,::-1],[cv2.IMWRITE_PNG_COMPRESSION,6])[1].tofile(str(dest))
    print('rendered',filename,round(time.time()-t0,2),'s',flush=True)

VIEWS=[
 ('01_three_quarter',37,-12,(2800,1800)),
 ('02_side',90,0,(2400,1800)),
 ('03_top',0,90,(2400,1750)),
 ('04_meadow',27,2,(2560,1440),{'flap':-6,'sway':-6,'lift':2,'jaw':12},True),
 ('05_breath',62,1,(2100,1500),{'jaw':22,'flap':-28},False,[0,1.76,.94],2.35),
 ('06_front',0,0,(2880,1536)),
 ('07_dive',19,-13,(2560,1440),{'jaw':0,'flap':-58,'sway':7,'lift':3}),
]
if __name__=='__main__':
    RENDERS.mkdir(exist_ok=True)
    meshes=load()
    tex=readtex('body'),readtex('wing')
    wanted=[int(x) for x in sys.argv[1:] if x.isdecimal()]
    for i,view in enumerate(VIEWS,1):
        if not wanted or i in wanted:render(meshes,tex,*view,draft='--draft' in sys.argv)

