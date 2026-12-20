"""Reference-space sculpt for a static Java cuboid model.
Only writes to its parent candidate directory. No editor calls or source changes.
"""
import json, math, numpy as np, io, uuid, base64, sys
from pathlib import Path
from collections import Counter
from PIL import Image
from shapely import Polygon, LineString, union_all
OUT = Path(__file__).resolve().parents[1]
assert OUT.name=='castorice_scythe_gpt'
BASE = OUT.parent / 'castorice_scythe' / 'deliverables' / 'castorice_scythe.bbmodel'
proto = json.loads(BASE.read_text('utf8'))
U = 15.35
data=[]
groups=['lunar_frost','pearl_chalice','counterweight','butterfly_vine','crescent_staff','lotus_finial']
def uid(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'castorice:gpt:java:'+s))
def arr(a):return np.array(a,dtype=float)
def rot(a):
    c,s=math.cos(math.radians(a)),math.sin(math.radians(a))
    return arr([[c,-s],[s,c]])
def rounded(a):return np.round(a,6).tolist()
def add(name,kind,p,q,w,d,ext=.6,edge=0,z=0):
    """p-q is centerline, or the exact boundary when edge is signed."""
    p,q=arr(p),arr(q)
    v=q-p
    length=np.linalg.norm(v)
    v/=length
    n=arr([-v[1],v[0]])
    if isinstance(ext,tuple):a,b=ext
    else:a,b=ext,ext
    p=p-v*a+n*edge*w*.5
    q=q+v*b+n*edge*w*.5
    c=(p+q)/2
    dim=arr([length+a+b,w])
    angle=math.degrees(math.atan2(v[1],v[0]))
    while angle>45.0000001:angle-=90;dim=dim[::-1]
    while angle<-45.0000001:angle+=90;dim=dim[::-1]
    decorative_tips={'wing_ne_03':(7,1),'wing_se_02':(6,-1),'wing_sw_02':(6,1),'wing_nw_02':(6,-1),'lily':(3,1),'petal_hook':(5,-1),'sheath_04':(6,1),'curl_05':(5,1),'sepal_04':(5,1),'rose_03':(5,1),'fluke_03':(6,-1),'horn_01':(5,-1),'peduncle_02':(4,-1),'ear_02':(4,1),'downspur_02':(5,1),'thorn_02':(5,1),'petal_02':(4,-1),'bud_02':(5,1),'talon1_02':(5,-1),'talon-1_02':(5,-1)}
    if name in ('wing_se_02','wing_sw_02','sheath_04','lily','thorn_02'): 
        deep,sign=decorative_tips[name]
        if name in ('horn_01','petal_hook'):
            p,q=q,p
            v=-v
        p=p-v*deep
        c=(p+q)/2
        length=np.linalg.norm(q-p)
        phi=math.atan2(w,length)
        dim=arr([length*math.cos(phi),length*math.sin(phi)])
        angle=math.degrees(math.atan2(v[1],v[0])-sign*phi)
        while angle>45:angle-=90;dim=dim[::-1]
        while angle<-45:angle+=90;dim=dim[::-1]
    angle=round(angle,6)
    corners=arr([[-1,-1],[1,-1],[1,1],[-1,1]])*dim*.5@rot(angle).T+c
    poly=Polygon(corners)
    # Maintain a small but distinct front/back depth at all intersecting leaves
    while any((abs(z+d/2-e['z']-e['d']/2)<.068 or abs(z-d/2-e['z']+e['d']/2)<.068) and poly.intersection(e['poly']).area>.0001 for e in data):d+=.16
    data.append(dict(group=g,name=name,kind=kind,c=c,dim=dim,d=d,z=z,angle=angle,p=p,q=q,w=w,poly=poly,corners=corners,tex=int(kind in ('spine','frost','wing','amethyst','bud','flame','fin'))))
def chain(name,kind,pts,ws,ds,ext=.65,edge=0,z=0):
    assert len(pts)-1==len(ws)==len(ds),name
    for i,(p,q,w,d) in enumerate(zip(pts,pts[1:],ws,ds)):
        add(name+'_%02d'%(i+1),kind,p,q,w,d,ext[i] if isinstance(ext,list) else ext,edge,z)
def clay_checks():
    for i in range(6):
        a=[e['poly'] for e in data if e['group']==i]
        un=union_all(a)
        for poly in getattr(un,'geoms',[un]):
            print(groups[i],len(a),'area',round(poly.area,1),'holes',[(round(Polygon(h).area,2),np.round(h.bounds,1).tolist()) for h in poly.interiors])
    un=union_all([e['poly'] for e in data])
    print('all parts:',[(np.round(p.bounds,1).tolist(),round(p.area,2)) for p in getattr(un,'geoms',[un])])
    for p in getattr(un,'geoms',[un]):
        print('holes', [(round(Polygon(h).area,2),np.round(h.bounds,1).tolist()) for h in p.interiors])
    print('count',len(data),Counter(e['kind'] for e in data))
# Both edges follow their own measured tangent chains so the wedge narrows in depth.
g=0
chain('back','spine',[(21.1,186.8),(20.6,158),(23.1,142),(29.5,118),(39,97),(52,79),(69,61),(91,43),(108.5,29)], [1.5,5.4,9.2,13.5,16,19.6,18.4,6], [1.2,1.9,2.9,3.5,4.2,4.7,5.2,4.0], [.2,.55,.9,1.15,1.4,1.6,1.4,.25],1)
add('arc_taper','frost',(25.6,159.4),(22.7,178),3.56,1.15,.6,1)
chain('crown','spine',[(85,46),(111,36.5),(137,26.7),(175,20),(229,19.3),(263,26.4),(301,39.8),(364,65.5)], [21.5,20.8,21,24.8,25.4,26.6,18.5], [5.55,5.7,6.2,6.6,6.9,7.2,7.6],1.2,1)
chain('crystal_wing','wing',[(312,60),(343,73),(368,73.5),(387,72),(401,69)], [18,16.5,10.5,4.3], [8.4,7.4,5.5,2.4],.45)
chain('cutting_edge','frost',[(25.6,160),(32.5,145),(53,117),(70,99),(91,83),(101,71),(120,61),(142,55.1),(165,53.4),(190.5,59.6),(211,55.8),(231,60),(248,75)], [5,10,14,16,18,18,17,18.8,21,20,21,25], [1.6,1.9,2.5,2.8,3,3.25,3.35,3.5,3.6,3.8,4,4.2], [(.3,1.3),1.6,1.7,1.8,2.3,2.1,1.8,2.3,2.45,(.3,3.5),3.5,4],-1)
add('heel','frost',(242,55.4),(297,54.5),30.75,4.4,.5)
# The sphere has two nested strictly convex regular octagons, no inverted shells.
g=1
for k,(r,dep) in enumerate([(22.6,29.0),(17.25,40)]):
    for j,a in enumerate([0,90,45,-45]):
        m=arr([309.4,101.0]);v=rot(a)@arr([r,0])
        add(f'pearl_{k}_{j}','pearl',m-v,m+v,2*r*math.tan(math.pi/8),dep-j*.22,0.)
# Calyx touches core and shoulder; matching relief claws are attached on both sides.
chain('cup','wine',[(280,131),(286,103),(299,119),(322,119),(351,110)], [17,12,10,9],[18,22,28,20],1)
add('sepal_cap','claw',(295,69),(320,80),12,31,1.6)
for side in [-1,1]:
    chain('talon'+str(side),'claw',[(316,75),(312,90),(304,101)], [12.5,5.2], [11,7],.5,z=side*18.7)
chain('arch','ivory',[(234,81),(260,76.5),(281,65.5),(306,61.7),(339,68.9)], [12.5,13.3,12,9],[13.7,15.6,15,14],1.85)
chain('horn','ivory',[(225.3,77),(243,84),(267,87),(281,105)], [7,14.5,13],[9,14,16],1.65)
# Opposed tangent facets keep the amethyst spur continuous through its end.
g=2
add('spine_socket','amethyst',(333.8,118.4),(387,111),17.4,11)
chain('spear_crown','amethyst',[(355,115),(387,103),(410,105),(438,109.15),(452,111),(465.4,112.42)], [12,13.4,10.2,5.15,2.45],[10.5,10,8,5,2.7],[.3,.3,.3,.3,(.8,-4.85)],1)
chain('spear_return','amethyst',[(360,119),(393,126),(410,125),(438,119),(452,115.9),(465.4,113.65)], [9,13,10.2,5,2.47],[10.2,9,7,4,2.3],[.3,.3,.3,.3,(.8,-4.85)],-1)
add('spear_point','amethyst',(459.5,113.3),(466.3,112.9),1.65,1.4,.1)
chain('curl','scroll',[(334.5,119),(354,113),(364,100),(361,86),(350,83),(344,92)], [8,13,12,9,5], [16,18,17,15,10],1.25)
chain('sepal','scroll',[(353,111),(378,92),(395,85),(407,85),(424,90)],[15,15,10,5],[16.2,14,11,7],1.2)
chain('scroll_base','ivory',[(323.5,120.5),(345,128),(369,124.5)], [8.5,8.7],[16,15],1.4)
chain('fluke','wine',[(340,128),(370,139),(391,145),(410,150)],[10.5,7.7,3.9],[11,8,5],.6)
chain('rose','wine',[(297.5,118.5),(313,147),(331,161),(344,175)], [14.5,11.5,5.6],[13,12,6],1.0)
add('lily','scroll',(316,142),(328,134),9.5,17)
add('lily_tip','scroll',(320,140),(344,144),7,16)
# Paired upper and lower wings over the dark S-shaped branch
g=3
chain('vine','wine',[(288,110),(291,128),(278,153),(254,195),(249,211),(235,230)], [17,26,14,14,14],[15,17,14,12,13],1.5)
chain('thorn','wine',[(237,217),(260,211),(276,201)], [11,6],[11,9],.7)
chain('bud','wine',[(311,141),(281,158),(278.2,186)], [15.8,8.4],[12,10],1)
chain('peduncle','scroll',[(265,158),(274,140),(266,112)], [13.5,10.7],[18,19.8],1.25)
chain('curling_stem','ivory',[(273,137),(263,134),(258,140)], [8,4],[18.3,14],1)
chain('wing_ne','scroll',[(259,161.5),(279,157),(294,151.5),(301.5,141)], [16,12,6.5],[23,21,17],1.1)
chain('wing_se','scroll',[(262,160.5),(276,166),(290,165)], [13,9.8],[20,17],.5)
chain('wing_sw','scroll',[(262,162),(260,176),(265,189)], [14.2,8.8],[21.3,19],1)
chain('wing_nw','scroll',[(259,161),(249,169),(244,180)], [11,6],[17,14],1)
chain('sheath','ivory',[(256,170),(248,193),(249,207),(233,213),(222,223)], [11,20,16,8.1],[16,17,18.5,13],1.45)
chain('petal','ivory',[(225,213),(235,195),(233.4,171)], [13.5,9.2],[17,13],.95)
add('petal_hook','ivory',(221,191),(230,201),8,11)
g=4
chain('upper','staff',[(238,216),(232,254),(227,299)],[14.8,11],[13.5,10.6],1.1)
chain('eye_w','staff',[(226,295),(220,313),(222,340)], [9.7,9],[9.6,9.3],.8)
chain('eye_e','staff',[(229,296),(236,317),(223,339)], [6.3,6.5],[8,7.8],[(0,1.28),(1.21,0)])
chain('bow','staff',[(222,336),(220,379),(222.4,428),(226.6,476),(232.2,519),(237.6,548),(244.7,567),(243,578),(251,604)], [8.4,7.4,7.5,7.9,9,11,11,9.2],[8.6,7.7,7.8,8,9.2,11,10.8,9.5],[.6,.6,.6,.6,.8,1.45,1.45,.95])
add('vine_inlay','wine',(232,515),(233,551),4,11,0)
g=5
chain('flute','ivory',[(249,598),(251,612),(251,635)], [14.5,14],[13,15],1.1)
chain('ear','flame',[(250,632),(260,618),(264,605)], [12.5,7.6],[17,15.5],1.45)
chain('ear_edge','ivory',[(247,630),(254,615),(264,605)], [4,3.2],[18,14],.35)
chain('downspur','ivory',[(247,633),(246,648),(240,658)], [6,3],[13,8],.4)
chain('core','bud',[(252,636),(261,653),(268.8,671),(276,683),(280.8,692.5)], [18.7,20,10.4,5.55],[14.2,15,10.6,6],[1.9,1.4,.6,.45])
chain('rim_l','ivory',[(245,635),(251,656),(266.8,678.5),(281,694)], [4.6,4.8,2.6],[16,16,11],1)
chain('rim_r','ivory',[(255,635),(270,649),(276.6,671.5),(281,694)], [4.8,4,2.35],[17,16.4,10],.45)
if __name__=='__main__':clay_checks()

