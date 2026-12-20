"""Generate two 128px pixel-art atlases from the local coordinates of each facet."""
from sculpt import *
from functools import lru_cache
@lru_cache(None)
def rgb(code): return arr(list(bytes.fromhex(code)))
def clip(t):return max(0,min(1,t))
def mix(a,b,t):
    if isinstance(a,str):a=rgb(a)
    if isinstance(b,str):b=rgb(b)
    return a+(b-a)*clip(t)
def ramp(t,steps):
    if t<=steps[0][0]:return rgb(steps[0][1])
    for (a,c),(b,d) in zip(steps,steps[1:]):
        if t<=b:return mix(c,d,(t-a)/(b-a))
    return rgb(steps[-1][1])
def rampi(x,pairs):
    if x<pairs[0][0]:return pairs[0][1]
    for (a,c),(b,d) in zip(pairs,pairs[1:]):
        if x<=b:return c+(d-c)*(x-a)/(b-a)
    return pairs[-1][1]
def on(x,y,pts,w):
    return pts[0][0]<=x<=pts[-1][0] and abs(y-rampi(x,pts))<w
def pigment(e,x,y,t,v):
    k=e['kind'];n=e['name'];alpha=255
    if k in ('spine','frost','wing'):
        lower=rampi(x,[(21,185),(26,161),(32,145),(53,117),(70,99),(91,83),(101,71),(120,61),(142,55),(165,53),(190,59.6),(211,55.8),(231,60),(248,75),(280,67),(304,65),(342,86),(374,80),(401,69)])
        upper=rampi(x,[(20,159),(23,144),(29.5,118),(39,97),(52,79),(69,61),(91,43),(111,36.5),(137,26.7),(175,20),(229,19.3),(263,26.4),(301,39.8),(364,65.5),(401,69)])
        h=clip((y-upper)/max(upper*.01+1,lower-upper))
        shade=ramp(x,[(20,'ffc3f8'),(52,'f6a5f1'),(91,'ea9ce9'),(151,'dfb6f1'),(196,'edddff'),(246,'e2c8f9'),(318,'b280e5'),(355,'9866d5'),(401,'e9c9ff')])
        c=mix(shade,'fff4ff',.22*h)
        if k=='frost':
            br=clip(.2+(x-40)/81)
            c=mix(c,'fff9ff',br*.91)
            if h<.76:c=mix(c,'caace7',.18*br)
        if x>255 and y>rampi(x,[(255,46),(302,44),(329,54),(368,71),(401,69)]):
            c=ramp(x,[(255,'e7d0fc'),(305,'c597ef'),(340,'9563c6'),(361,'834eb9'),(402,'d599e7')])
            if y>72:c=mix(c,'6036a3',.31)
        if 90<x<302 and y>rampi(x,[(90,75),(122,51),(176,38),(220,36),(260,41),(302,60)]):c=mix(c,'fff7ff',.59)
        if h<.06:c=mix(c,'fff2ff',.23)
        if h>.92 and x<250:c=mix(c,'fffaff',.52)
        veins=[
            [(67,92),(100,63),(131,48),(166,39),(216,36.5),(251,40),(290,50),(316,63)],
            [(109,56),(141,42),(163,33),(173,25),(178,20)],
            [(141,42),(156,35),(168,29),(181,27),(191,26)],
            [(147,25),(159,28),(182,34),(207,36),(232,31),(245,24)],
            [(188,57),(197,49),(206,43),(226,39),(247,39)],
            [(196,49),(223,46),(242,48),(262,54),(274,61)],
            [(250,40),(274,44),(293,44),(315,49),(336,59),(359,66),(382,69),(399,69)],
            [(310,61),(324,66),(347,69),(369,73),(385,72)],
            [(106,63),(128,50),(151,47),(168,47),(181,52),(192,59)]]
        if any(on(x,y,pts,1.2 if i in (0,6) else .85) for i,pts in enumerate(veins)):c=mix(c,'ffffff',.9);alpha=247
        else:alpha=246 if k=='frost' else 239 if x<210 else 225
        if (abs(x-173)+abs(y-35)*.63<3.1 or abs(x-286)+abs(y-44)*.66<2.8 or abs(x-91)+abs(y-66)*.74<2.8):c=rgb('ffffff')
        if y>146:c=mix(c,'ffa5f5',.44)
        if n=='back_08' and x>102 and y<31+(x-103)*.64:alpha=128
    elif k=='pearl':
        dx=(x-309.4)/23;dy=(y-101)/23
        rr=math.hypot(dx,dy)
        light=math.hypot(dx-.26,dy+.32)
        c=ramp(round(light*12)/12,[(0,'fffaff'),(.35,'fff8ff'),(.61,'ffeaff'),(.9,'eed0fc'),(1.13,'d495ef'),(1.26,'c584de'),(1.43,'8e62bf')])
        if dy<.4*(dx-.5)**2-.85:c=mix(c,'a57acb',.29)
        if dy>.7-.25*dx-.38*dx*dx:c=mix(c,'c991e3',.35)
        if .85<rr<.97 and dx<-.05 and dy<.15:c=mix(c,'fffaff',.65)
        if (.53<dx<.83 and -.51<dy<-.23) or (abs(dx+.46)+abs(dy+.19)*.68<.13):c=rgb('ffffff')
    elif k=='claw':
        if n.startswith('talon'):
            dx=x-(315-(y-76)*.43)
            c=ramp(dx,[(-6,'8d5baa'),(-3,'481863'),(-1,'301349'),(1,'45185d'),(2.8,'8549a5'),(5.5,'ab66c9')])
            if y>92:c=mix(c,'c082d8',(y-92)/13)
        else:
            c=mix('472057','7b48a5',.55+.44*v)
            if v<-.7:c=rgb('a879df')
    elif k in ('scroll','ivory'):
        a=abs(v)
        # asymmetric relief shading, no dark perimeter around individual parts
        c=ramp(v,[(-1,'dcd2ea'),(-.72,'f5edfc'),(-.3,'fffaff'),(.1,'fffefe'),(.29,'f5f0fe'),(.8,'ded2ef'),(1,'c8b8df')])
        if n.startswith(('wing_','sepal','arch','curl','petal','horn','sheath','flute')):
            if -.38+.55*t<v<-.16+.55*t: c=mix(c,'bb9ddd',.12)
            if -.12+.55*t<v<.04+.55*t:c=mix(c,'ffffff',.39)
            if n.startswith('wing_sw') or n.startswith('wing_se'):c=mix(c,'cbb4e8',.21)
            if n.startswith('flute'):
                if abs(v)>.62:c=mix(c,'bf9ee1',.27)
                if abs(v)<.52 and abs(abs(v)-(y%14)/19)<.16:c=mix(c,'9779bc',.54)
        if n.startswith(('rim','ear_edge')):c=mix(c,'fffaff',.55)
        if n.startswith('wing_'):
            c=mix(c,'f6f0fb',.47)
            if on(x,y,[(257,162),(266,160),(282,156),(296,149)],.82) or on(y,x,[(162,260),(170,258),(178,260),(186,264)],.82):c=mix(c,'c8abd8',.52)
            if on(x,y,[(267,161),(277,164),(287,164)],.74):c=mix(c,'a087c6',.53)
            if (x-261)**2+(y-161)**2<11:c=rgb('dbc8ef')
        if n.startswith(('arch','horn','sepal','curl','scroll_base')):
            c=mix(c,'f7f3fb',.54)
            if on(x,y,[(227,77),(249,83),(269,90),(276,96)],1) or on(x,y,[(247,80),(262,78),(278,70),(305,65),(321,65)],.9) or on(x,y,[(344,114),(361,105),(378,90),(395,86),(418,89)],1.1):c=mix(c,'b294d1',.49)
        if n.startswith(('sheath','petal','peduncle','curling_stem')):
            c=mix(c,'f9f4fd',.52)
            if on(x,y,[(225,218),(236,211),(251,206),(257,198)],1.2) or on(y,x,[(116,266),(131,272),(138,274),(150,272)],.85):c=mix(c,'ac92c5',.42)
    elif k=='wine':
        c=ramp(v,[(-1,'482958'),(-.75,'62417e'),(-.35,'895ab1'),(-.12,'794d97'),(.09,'55356e'),(.8,'432555'),(1,'3b214b')])
        if -.76+.47*t<v<-.58+.47*t:c=mix(c,'bc8bd9',.31)
        c=mix(c,'54356d',.41)
        if n.startswith('cup'):c=mix(c,'9055ad',.24)
        if n.startswith('rose'):c=mix(c,'39264a',.2)
        if n.startswith('cup') and y<116:c=mix(c,'dd8ffd',.27)
        if n.startswith('vine') and y>201 and y<233 and x<260:c=mix(c,'ba95da',.48)
    elif k=='staff':
        c=ramp(y,[(211,'ae83d2'),(237,'f4eefd'),(271,'c296df'),(295,'fcf6ff'),(311,'fffaff'),(327,'e8cdf9'),(368,'cfb6e0'),(417,'aa81bf'),(464,'77488f'),(508,'513669'),(532,'6d468c'),(547,'a17bbe'),(561,'eee1fa'),(585,'fffaff'),(609,'dfc6ef')])
        if n.startswith('eye_e'):c=mix(c,'8f61bd',.36)
        if v>.36:c=mix(c,'ffffff',.32)
        if v<-.55:c=mix(c,'47255e',.3)
        if y<270:
            band=math.sin((y-231)*.184)
            if abs(v-band)<.42:c=mix(c,'fffaff',.92)
            if abs(v-band)<.11:c=mix(c,'ceafd9',.69)
        if y>522 and -.2<v<.42:c=mix(c,'fffaff',.5)
    elif k=='amethyst':
        mid=rampi(x,[(325,120.5),(355,116),(386,114.2),(418,114.2),(466,113.05)])
        half=max(1,rampi(x,[(330,4),(350,7),(387,11.8),(410,10.9),(466,.5)]))
        h=(y-mid)/half
        c=ramp(h,[(-1,'ddadfc'),(-.77,'a165c6'),(-.1,'7849a3'),(.04,'8143a5'),(.16,'b474d7'),(.78,'c28ce1'),(1,'f5cdfe')])
        if x<387:c=mix(c,'8d5eb9',.28)
        if abs(y-mid)<1.06:c=mix(c,'f7dbff',.53)
        if abs(h)>.89 and not(x<382 and y<mid):c=mix(c,'ffd5ff',.75)
        if x>444:c=mix(c,'fff3ff',(x-444)/36)
        if on(x,y,[(362,115),(388,108),(397,106)],.87):c=mix(c,'e9c3ff',.76)
        alpha=243
    elif k in ('bud','flame'):
        mx=251+.52*(y-635)
        if k=='flame':mx=265-(y-605)*.52
        dx=x-mx
        c=ramp(dx,[(-13,'fcf3ff'),(-9,'c09ae0'),(-4,'ecd1ff'),(.5,'d8b2f3'),(4,'b48ad7'),(9,'905ebd'),(12,'deafff')])
        c=mix(c,'fff9ff',clip((652-y)/18)*.45 if k!='flame' else 0)
        if abs(dx)<.89 or abs(dx-(662-y)*.35)<.83 and 644<y<681 or abs(dx-(y-647)*.52)<1 and 637<y<668:c=mix(c,'fffaff',.65)
        if k=='bud' and on(y,x,[(638,251),(645,251),(652,258),(660,267),(670,271),(684,277)],1.1):c=mix(c,'804ca1',.49)
        if on(y,x,[(638,249),(645,259),(651,268),(658,272)],.91):c=rgb('fffaff')
        alpha=246
    else: raise KeyError(k)
    return [*np.clip(np.rint(c),0,255).astype(int),alpha]
def pack(items,s):
    dimensions={}
    for i in items:
        k=data[i]['kind']
        f={'amethyst':1.08,'bud':1.17,'claw':1.15,'staff':.73,'wine':.84,'pearl':1.08,'frost':.84}.get(k,1)
        w,h=np.maximum(2,np.rint(data[i]['dim']*s*f)).astype(int)
        dimensions[i]=(int(w+2),int(h+2))
    sky=[0]*128;res={}
    for i in sorted(dimensions,key=lambda i:-dimensions[i][1]*512-dimensions[i][0]):
        w,h=dimensions[i]
        y,x=min((max(sky[j:j+w]),j) for j in range(129-w))
        if y+h>120:return None
        sky[x:x+w]=[y+h]*w
        res[i]=(x+1,y+1,w-2,h-2)
    return res
def build_atlases():
    result=[]
    for slot in (0,1):
        items=[i for i,e in enumerate(data) if e['tex']==slot]
        for s in np.arange(.85,.25,-.005):
            locations=pack(items,s)
            if locations:break
        print('atlas',slot,'density',round(s*U,2),'texels/unit')
        atlas=np.zeros((128,128,4),np.uint8);atlas[:]=[85,54,109,255] if slot==0 else [186,132,229,220]
        # Side colors are packed in their own strip with 1px gutters.
        palette={}
        for i,(u,v,w,h) in locations.items():
            e=data[i];dim=e['dim'];a=e['angle']
            tile=np.zeros((h,w,4),np.uint8)
            delta=e['q']-e['p'];len2=delta@delta;norm=arr([-delta[1],delta[0]])/math.sqrt(len2)
            for j in range(h):
                for l in range(w):
                    x,y=([((l+.5)/w-.5)*dim[0],((j+.5)/h-.5)*dim[1]]@rot(a).T+e['c'])
                    vec=arr([x,y])-e['p']
                    tile[j,l]=pigment(e,x,y,(vec@delta)/len2,(vec@norm)*2/e['w'])
            atlas[v-1:v+h+1,u-1:u+w+1]=np.pad(tile,((1,1),(1,1),(0,0)),mode='edge')
            def uv(*args):return rounded(arr(args)/8)
            mapping={'south':uv(u,v,u+w,v+h),'north':uv(u+w,v,u,v+h)}
            mean=tile.reshape(-1,4).mean(0)
            k=e['kind']
            label=k+str(int(e['c'][1]/70) if k=='staff' else int(e['c'][0]/90) if k in ('spine','frost') else '')
            if label not in palette:
                pu=len(palette)*6
                assert pu+6<=128
                atlas[120:124,pu:pu+6]=np.clip(mean*[1.02,1.02,1.02,1],0,255)
                atlas[124:128,pu:pu+6]=mean*[.81,.79,.9,1]
                palette[label]=pu
            pu=palette[label]
            for side in ('up','east','west','down'):
                pv=121 if side=='up' else 125
                mapping[side]=uv(pu+1,pv,pu+5,pv+2)
            e['uv']=mapping
        if slot==0:assert atlas[:,:,3].min()==255
        result.append(Image.fromarray(atlas))
    return result

