"""Small offline voxel landscape for the Pollux daylight inspection.

No game textures or screenshots. The scene, cutout plants and sky are generated
in 3D. The pinhole camera and dimensions match the separate OBJ renderer.
"""
import math
import numpy as np
import cv2
from numba import njit, prange


def _noise(rng, n, wavelength):
    m = int(np.ceil(n / wavelength)) + 2
    a = rng.normal(0., 1., (m, m)).astype(np.float32)
    return cv2.resize(a, (n, n), interpolation=cv2.INTER_CUBIC)


def _plants(rng):
    # Palette indices for a cluster of blades and four types of wildflowers.
    tex = np.zeros((8, 16, 16, 3), np.uint8)
    for k in range(4):
        for j in range(10):
            x = rng.integers(3, 13)
            h = rng.integers(3, 10 if k < 2 else 13)
            dx = rng.uniform(-.35, .35)
            lum = rng.uniform(.82, 1.08)
            for y in range(h):
                u = min(15, max(0, int(x+dx*y)))
                tex[k, y, u] = ((87+y*5)*lum, (140+y*5)*lum, (48+y*2)*lum)
    for k, c in enumerate(((255, 197, 22), (255, 251, 233),
                           (255, 88, 68), (111, 171, 255))):
        t = tex[k+4]
        for y in range(10):
            x = 8 if y < 5 else 9
            t[y, x] = (75, 133+y*4, 44)
        t[2, 7] = t[3, 6:8] = t[4, 5:7] = (98, 152, 44)
        t[4, 9] = t[5, 10:12] = t[6, 11:13] = (126, 178, 61)
        t[8:12, 7:11] = t[9:11, 6:12] = t[7:13, 8:10] = c
        t[9:11, 8:10] = (255, 223, 67) if k != 0 else (255, 146, 15)
    return tex


def _landscape(a, d):
    n, base = 656, 8
    rng = np.random.default_rng(39582)
    z, x = np.mgrid[-n//2:n//2, -n//2:n//2].astype(np.float32)+.5
    s, t = x * math.cos(a)-z * math.sin(a), -x * math.sin(a)-z * math.cos(a)
    s, t = s.astype(np.float32), t.astype(np.float32)
    # Shape a low central valley between the two higher, more distant ridges.
    edge = np.clip(np.abs(s)/np.maximum(10., .45*(t+d)), 0., 1.5)
    rough = _noise(rng,n,26) + .43*_noise(rng,n,9) + .2*_noise(rng,n,4) + .1*_noise(rng,n,2)
    field = _noise(rng,n,9)
    valley = np.clip((t+6)/70.,0.,1.)
    hi = np.clip((t-47)/95.,0.,1.)
    h = valley*(.18 + 3.9*edge**1.65 + 1.02*rough) + hi*(1 + 6.4*edge + 1.8*rough)
    h += (1-valley)*(.21*field + 1.85*np.clip((edge-.74)*2.75,0.,1.5)**1.2)
    h += 11*np.exp(-((s+56)/27)**2-((t-137)/30)**2)
    h += 8*np.exp(-((s-79)/23)**2-((t-161)/33)**2)
    h += 6*np.exp(-((s-25)/27)**2-((t-207)/55)**2)
    h += 4*np.exp(-((s-4)/44)**2-((t-270)/55)**2)
    h = np.clip(np.rint(h),-3,49).astype(np.int32)
    world = np.zeros((64,n,n),np.uint8)
    zyx = h+base-1
    for i in range(int(zyx.max()+1)):
        world[i] = np.where(zyx >= i, 1, 0)
    rows, cols = np.indices(h.shape)
    # Block tops become stony/snowy at the ridgelines.
    steep = cv2.dilate(h.astype(np.float32),np.ones((3,3),np.uint8))-h
    peaks = h+.48*field
    top = np.where(peaks>23,3,np.where((peaks>18)|(steep>2.4),2,1))
    world[zyx,rows,cols] = top
    for i in range(1,5):
        world[zyx-i,rows,cols] = np.where(top==1,1,2)
    visible = (t>-d+2)&(np.abs(s)<.6*(t+d)+5)
    # Meadow plants are sparse enough to read the grass blocks underneath.
    flowers = _noise(rng,n,4.5)
    clusters = _noise(rng,n,6.5)
    meadow = visible & (t<56) & (top==1)
    blades = (rng.random(h.shape)<.085+.14*field) & meadow
    blossoms = (rng.random(h.shape)<.009+.115*(flowers>1.12)) & meadow
    world[zyx[blades]+1,rows[blades],cols[blades]] = rng.integers(12,16,blades.sum())
    world[zyx[blossoms]+1,rows[blossoms],cols[blossoms]] = 16+np.clip(np.rint(1.3+clusters[blossoms]),0,3).astype(np.uint8)
    # The silhouettes of the broadleaf rim and fir forest sit behind the clearing.
    density = np.clip(.008+.013*clusters+.010*(t>80),0,.045)
    trees = (visible & (top==1) & (peaks<12) & (t>19)
             & ((t>85)|(edge>.81)|(t>59)&(edge>.4)) & (rng.random(h.shape)<density))
    trees[:5] = trees[-5:] = trees[:,:5] = trees[:,-5:] = False
    taken = np.zeros_like(trees)
    for iz, ix in rng.permutation(np.argwhere(trees)):
        if taken[iz,ix]:
            continue
        taken[iz-2:iz+3,ix-2:ix+3] = True
        fir = h[iz,ix] > 9 or (t[iz,ix]>108 and rng.random()<.34)
        kind = 2 if fir else int(rng.random()<.24)
        height = rng.integers(5,9) if fir else rng.integers(4,7)
        bottom = zyx[iz,ix]+1
        cap = bottom+height
        radii = (1,2,1,2,1,1,0) if fir else (2,2,1,1)
        for j,r in enumerate(radii):
            iy = cap-(4 if fir else 2)+j
            for kz in range(-r,r+1):
                for kx in range(-r,r+1):
                    if r and abs(kz)==r and abs(kx)==r and rng.random()<.79:
                        continue
                    world[iy,iz+kz,ix+kx] = 4+kind
        world[bottom:cap,iz,ix] = 7+kind
    # Ambient variation on the turf and the foliage, at block resolution.
    turf = np.clip(.29*_noise(rng,n,3)+.51*_noise(rng,n,11)+.65*field,-1.6,1.6)
    return world, turf, _plants(rng)


@njit(cache=True)
def _hash(x,z):
    n = (x*1437563 + z*459437 + 90193) & 0xffffffff
    n = ((n^(n>>15))*0x45d9f3b) & 0xffffffff
    n = ((n^(n>>16))*0x45d9f3b) & 0xffffffff
    return ((n^(n>>16)) & 65535) / 65535.


@njit(cache=True)
def _sky(ox,oy,oz,dx,dy,dz,left):
    dh = dy/math.sqrt(dx*dx+dy*dy+dz*dz)
    lum = max(0., .45-left)*12.
    f = max(0., min(1., (.23-dh)*3.6))**1.6
    r,g,b = 83.+134.*f+lum, 156.+78.*f+lum*.5, 242.+10.*f
    if dy>.02:
        for layer in range(2):
            # Wide, flat banks of sunlit cuboids.
            y = 34.+layer*17.
            steps = (y-oy)/dy
            if steps>435:
                break
            wx, wz = (ox+dx*steps)/10., (oz+dz*steps)/10.
            x,z = math.floor(wx),math.floor(wz)
            sx, sz = 1 if dx>0 else -1, 1 if dz>0 else -1
            tx=(x+(sx>0)-wx)*10/dx
            tz=(z+(sz>0)-wz)*10/dz
            e = 0.
            for _ in range(9):
                p = .42*_hash(x,z)+.35*_hash(x//3,z//2+layer*39)+.23*_hash(x//5,z//4+86)
                if p>.77:
                    side = (e!=0.)
                    light = .93 if side else .68+.025*_hash(x,z)
                    fog = min(1., (steps/475.)**1.8)
                    cr = 173.+light*82.+lum*.4
                    cg = 208.+light*48.
                    return (min(255., cr*(1-fog)+r*fog),
                            min(255., cg*(1-fog)+g*fog), 255.*(1-fog)+b*fog)
                if tx<tz:
                    e = tx
                    tx += abs(10./dx)
                    x += sx
                else:
                    e = tz
                    tz += abs(10./dz)
                    z += sz
                if e*dy>2.5:
                    break
    return r,g,b


@njit(cache=True)
def _sun(vol,x,y,z,lx,lz):
    sx,sz = (1 if lx>0 else -1),(1 if lz>0 else -1)
    ix,iy,iz = math.floor(x),math.floor(y),math.floor(z)
    tx,ty,tz = (ix+(sx>0)-x)/lx,iy+1-y,(iz+(sz>0)-z)/lz
    # A sun ray ascending above the local canopy can ignore distant hills.
    for _ in range(30):
        if tx<ty and tx<tz:
            ix += sx
            tx += abs(1./lx)
        elif ty<tz:
            iy += 1
            ty += 1.
        else:
            iz += sz
            tz += abs(1./lz)
        if iy>=vol.shape[0] or ix<0 or iz<0 or iz>=vol.shape[1] or ix>=vol.shape[2]:
            break
        k = vol[iy,iz,ix]
        if 0<k<12:
            return .19 if 4<=k<=6 else .0
    return 1.


@njit(cache=True)
def _ambient(vol,x,y,z,axis,u,v):
    # Ambient occlusion from the eight blocks adjacent to the visible plane.
    a = .0
    for i in range(-1,2):
        for j in range(-1,2):
            if i==j==0:
                continue
            b = vol[y+(0 if axis==1 else j), z+(i if axis==0 else (j if axis==1 else 0)), x+(0 if axis==0 else i)]
            if 0<b<12:
                a += ((1-u) if i<0 else (u if i>0 else 1))*((1-v) if j<0 else (v if j>0 else 1))
    return max(.64,1-.205*a)


@njit(cache=True)
def _trace(vol,turf,plants,shade,ox,oy,oz,dx,dy,dz,lx,lz,u):
    size = vol.shape[1]
    x,y,z = math.floor(ox),math.floor(oy),math.floor(oz)
    sx,sy,sz = 1 if dx>0 else -1,1 if dy>0 else -1,1 if dz>0 else -1
    tx,ty,tz = (x+(sx>0)-ox)/dx,(y+(sy>0)-oy)/dy,(z+(sz>0)-oz)/dz
    axis, e = 1,0.
    for _ in range(670):
        if tx<ty and tx<tz:
            x += sx
            axis,e = 0,tx
            tx += abs(1./dx)
        elif ty<tz:
            y += sy
            axis,e = 1,ty
            ty += abs(1./dy)
        else:
            z += sz
            axis,e = 2,tz
            tz += abs(1./dz)
        if x<2 or z<2 or x>=size-2 or z>=size-2 or y<1 or y>=vol.shape[0]-2:
            break
        k = vol[y,z,x]
        if k==0:
            continue
        nx,ny,nz = -(axis==0)*sx,-(axis==1)*sy,-(axis==2)*sz
        px,py,pz = ox+dx*e,oy+dy*e,oz+dz*e
        fu,fv = pz-z if axis==0 else px-x, pz-z if axis==1 else py-y
        i,j = math.floor(fu*16),math.floor(fv*16)
        col = _hash(x,z)
        noise = _hash(i+x*37+j//3,j+z*29+y*13)-.5
        variation = turf[z,x]
        if k>=12:
            # Intersect both diagonals of a cutout plant within its voxel.
            d1=(z-x-oz+ox)/(dz-dx+1e-12)
            d2=(z+x+1-oz-ox)/(dz+dx+1e-12)
            ok = False
            r,g,b = .0,.0,.0
            for q in (min(d1,d2),max(d1,d2)):
                if e<=q<min(tx,ty,tz):
                    i,j = math.floor((ox+dx*q-x)*16),math.floor((oy+dy*q-y)*16)
                    if 0<=i<16 and 0<=j<16 and plants[k-12,j,i,1]:
                        r,g,b = float(plants[k-12,j,i,0]),float(plants[k-12,j,i,1]),float(plants[k-12,j,i,2])
                        ok = True
                        break
            if not ok:
                continue
            orientation,ao = 1.,1.
        else:
            ao = _ambient(vol,x+nx,y+ny,z+nz,axis,fu,fv)
            orientation = .73+.27*max(.0,nx*lx+ny+nz*lz)-.15*max(.0,-ny)
            if k==1:
                if ny==1 or (j>11+math.floor(_hash(i,x+z)*3) and vol[y+1,z,x]!=1):
                    q = 25.*noise+7.*(col-.5)
                    r,g,b = (145.+q+15.*variation, 190.+q+4.*variation, 83.+q*.76-6.*variation)
                else:
                    q = 46.*noise+15*(_hash(i//2+x,j//2+z)-.5)
                    r,g,b = 148.+q,106.+q,73.+q
                    if noise<-.415:
                        r,g,b = 134.+q,133.+q,121.+q
            elif k==2:
                q = 32.*noise+26.*(col-.5)
                r,g,b = 139.+q,136.+q,143.+q
            elif k==3:
                r,g,b = 245.+noise*12,248.+noise*10,255.
            elif 4<=k<=6:
                patch = _hash((i+31*x)//2,(j+23*z)//2+y)
                if patch<.15 and noise<.13:
                    continue
                q = 52.*noise+42.*(patch-.5)+20.*(col-.5)
                if k==4:
                    r,g,b = 91.+q,157.+q,53.+q
                elif k==5:
                    r,g,b = 138.+q,179.+q,65.+q
                else:
                    r,g,b = 61.+q*.74,128.+q,77.+q
            else:
                q = 21.*noise+37.*(_hash(i,z+j//7)-.5)
                if k==8 and _hash(i//4+z,j//2+y)>.21:
                    r,g,b = 234.+q,226.+q,213.+q
                else:
                    r,g,b = 113.+q,82.+q,55.+q
        light = _sun(vol,px+nx*.0001,py+ny*.0001,pz+nz*.0001,lx,lz)
        if shade.shape[0]>1:
            m = int((px-size*.5-lx*(py-8)+36.)*14)
            n = int((pz-size*.5-lz*(py-8)+36.)*14)
            if 0<=n<shade.shape[0] and 0<=m<shade.shape[1]:
                light *= 1.-shade[n,m]
        r *= (.49+.54*light)*orientation*ao
        g *= (.61+.39*light)*orientation*ao
        b *= (.86+.09*light)*orientation*ao
        # Blue aerial perspective rises smoothly into the horizon.
        distance = e*math.sqrt(dx*dx+dy*dy+dz*dz)
        f = 1.-math.exp(-(max(0.,distance-25.)/138.)**1.72)
        far = min(1.,distance/300.)
        return ((1-f)*r+f*(139.+64*far), (1-f)*g+f*(196.+31*far), (1-f)*b+f*(248.+6*far))
    return _sky(ox-size*.5,oy-8,oz-size*.5,dx,dy,dz,u)


@njit(parallel=True,cache=True)
def _raster(w,h,vol,turf,plants,shade,sa,ca,se,ce,d,cy):
    image = np.empty((h,w,3),np.uint8)
    ox,oy,oz = d*sa*ce+vol.shape[1]*.5,cy+d*se+8,d*ca*ce+vol.shape[2]*.5
    lx,lz = -.57*ca+.34*sa, .57*sa+.34*ca
    for j in prange(h):
        v = (.5*h-j-.5)*2*math.tan(math.radians(24.))/w
        for i in range(w):
            u = (i+.5-.5*w)*2*math.tan(math.radians(24.))/w
            dx,dy,dz = -sa*(ce+v*se)+ca*u, -se+v*ce, -ca*(ce+v*se)-sa*u
            rgb = _trace(vol,turf,plants,shade,ox,oy,oz,dx+1e-11,dy+1e-11,dz+1e-11,lx+1e-11,lz+1e-11,u)
            for k in range(3):
                image[j,i,k] = max(0,min(255,int(rgb[k]+.5)))
    return image


def render(width,height,azimuth_deg,elevation_deg,view_width,center_y,focus_y=0,shadow=None):
    """Return H x W x 3 uint8 RGB, with 48 degree horizontal field of view.

    Optional shadow=(mask, xmin, xmax, zmin, zmax) projects a floating-point
    opacity mask onto the meadow, columns world +X and rows world +Z. For
    each caster (x,y,z), draw into this mask at (x-lx*y,z-lz*y) where the
    sun direction is (lx,1,lz) as defined in _raster. Pass False for none.
    """
    a,e = math.radians(azimuth_deg),math.radians(elevation_deg)
    d = view_width/(2*math.tan(math.radians(24.)))
    sa,ca,se,ce = math.sin(a),math.cos(a),math.sin(e),math.cos(e)
    vol,turf,plants = _landscape(a,d*ce)
    if shadow is False:
        shade = np.zeros((1,1), np.float32)
    else:
        z,x = np.mgrid[:1008,:1008].astype(np.float32)/14.-36.
        if shadow is None:
            s, t = x*ca-z*sa-center_y*.57, -x*sa-z*ca-center_y*.34
            shade = .56*np.exp(-((s/11)**2+(t/4.7)**2)*1.6)
        else:
            m = np.asarray(shadow[0],dtype=np.float32)
            x0,x1,z0,z1 = map(float,shadow[1:])
            shade = cv2.remap(m,
                              (x-x0)/(x1-x0)*m.shape[1]-.5,
                              (z-z0)/(z1-z0)*m.shape[0]-.5,cv2.INTER_LINEAR)
            shade = cv2.GaussianBlur(np.clip(shade,0.,1.),(0,0),6.5)*.84
    aa = 2 if width<1800 else 1
    out = _raster(width*aa,height*aa,vol,turf,plants,shade.astype(np.float32),sa,ca,se,ce,d,center_y)
    if aa!=1:
        out = cv2.resize(out,(width,height),interpolation=cv2.INTER_AREA)
    return out


if __name__ == "__main__":
    from pathlib import Path
    from time import perf_counter
    outpath = Path(__file__).resolve().parents[1]/'work'/'meadow.png'
    start = perf_counter()
    image = render(1280,720,27,2,37.5,11.5)
    cv2.imencode('.png',image[...,::-1])[1].tofile(str(outpath))
    print(outpath, round(perf_counter()-start,3))
