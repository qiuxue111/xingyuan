from sculpt import *
from copy import deepcopy
FACE_NAMES=('up','east','down','west','south','north')
def write_json(file,obj):
    file.parent.mkdir(parents=True,exist_ok=True)
    file.write_text(json.dumps(obj,indent=2,ensure_ascii=False)+'\n','utf8')
def hidden(e):
    # Strict interior only. For each side, the entire depth interval must be covered.
    lo,hi=e['z']-e['d']/2,e['z']+e['d']/2
    near=[b for b in data if b is not e and not b['tex'] and b['poly'].intersects(e['poly'])]
    def covered(foot,l,h):
        parts=[b['poly'].buffer(-.001) for b in near if b['z']-b['d']/2<l-.001 and b['z']+b['d']/2>h+.001]
        return bool(parts) and union_all(parts).covers(foot)
    result=[]
    for k,name in enumerate(FACE_NAMES):
        if k<4:
            if covered(LineString([e['corners'][k],e['corners'][(k+1)%4]]),lo,hi):result.append(name)
        else:
            level=hi if k==4 else lo
            if covered(e['poly'],level,level):result.append(name)
    return result
def cubes(clay):
    dropped={}
    for e in data:
        c=(e['c']-[107,494])*[1,-1]/U
        origin=arr([*c,8+e['z']/U])
        delta=arr([*e['dim'],e['d']])/U/2
        b=deepcopy(proto['elements'][0])
        b.pop('shade_direction_override',None)
        b.update(name=e['name'],color=1+e['group'],origin=rounded(origin),rotation=[0,0,-e['angle']],light_emission=0 if clay else 15 if e['tex'] else 12 if e['kind']=='pearl' else 0,shade=bool(clay or (not e['tex'] and e['kind']!='pearl')),uuid=uid(e['name']))
        b['from']=rounded(origin-delta)
        b['to']=rounded(origin+delta)
        assert all(-16<=a<=32 for a in [*b['from'],*b['to']])
        coords=(e['corners']-[107,494])*[1,-1]/U
        assert np.max(coords)<=32 and np.min(coords)>=-16 and abs(e['angle'])<=45
        skip=hidden(e)
        if skip:dropped[e['name']]=skip
        if len(skip)==6:
            print('Removing fully enclosed component', e['name'])
            e['cube']=None
            continue
        b['faces']={}
        for side in FACE_NAMES:
            if side in skip:
                b['faces'][side]={'uv':[0,0,1,1],'texture':None}
            else:
                b['faces'][side]={'uv':[1,1,15,15] if clay else e['uv'][side],'texture':0 if clay else e['tex']}
        e['cube']=b
    write_json(OUT/'audits'/'interior_faces.json',dropped)
    print('hidden faces',sum(map(len,dropped.values())))
def bbmodel(clay=True):
    name='castorice_clay' if clay else 'castorice_gpt'
    folder=OUT/'gray' if clay else OUT
    if clay:
        imgs=[Image.new('RGBA',(16,16),(190,187,193,255))]
    else:
        from atlas import build_atlases
        imgs=build_atlases()
    cubes(clay)
    book=deepcopy(proto)
    book.update(name=name,java_block_version='1.21.6',ambientocclusion=False,front_gui_light=True,ai_agents='Codex',elements=[e['cube'] for e in data if e['cube']],groups=[],outliner=[],textures=[])
    for i,n in enumerate(groups):
        group=deepcopy(proto['groups'][0]);group.update(name=n,uuid=uid(n),color=i+1)
        book['groups'].append(group)
        book['outliner'].append(dict(uuid=uid(n),isOpen=False,children=[e['cube']['uuid'] for e in data if e['group']==i and e['cube']]))
    for i,pic in enumerate(imgs):
        key=name+('_blade' if i else '')
        stream=io.BytesIO()
        pic.save(stream,format='PNG')
        t=deepcopy(proto['textures'][i])
        t.update(name=key+'.png',width=pic.width,height=pic.height,id=str(i),particle=(i==0),namespace='castorice_gpt',folder='item',uuid=uid(key),source='data:image/png;base64,'+base64.b64encode(stream.getvalue()).decode())
        book['textures'].append(t)
        if not clay:
            dst=OUT/'assets'/'castorice_gpt'/'textures'/'item'/(key+'.png')
            dst.write_bytes(stream.getvalue())
    book["display"].update({'thirdperson_righthand': {'rotation': [22, -90, 0], 'translation': [0, 1.4, 3.9], 'scale': [0.84, 0.84, 0.84]}, 'firstperson_righthand': {'rotation': [-8, -58, 12], 'translation': [-1, 1.4, -1.5], 'scale': [0.46, 0.46, 0.46]}, 'thirdperson_lefthand': {'rotation': [22, -90, 0], 'translation': [0, 1.4, 3.9], 'scale': [0.84, 0.84, 0.84]}, 'firstperson_lefthand': {'rotation': [-8, -58, 12], 'translation': [-1, 1.4, -1.5], 'scale': [0.46, 0.46, 0.46]}})
    # Center GUI on its actual rotated bounding box
    xy=np.concatenate([(e['corners']-[107,494])*[1,-1]/U-[8,8] for e in data])
    opt=[]
    for a in range(-53,-15):
        rotated=xy@rot(a).T
        mn,mx=rotated.min(0),rotated.max(0)
        scale=round(15.25/max(mx-mn),5)
        opt.append((scale,a,-(mn+mx)*.5*scale))
    scale,a,ctr=max(opt,key=lambda p:p[0])
    print('gui',a,ctr,scale)
    book['display']['gui']=dict(rotation=[0,0,a],translation=[*rounded(ctr),0],scale=[scale]*3)
    book['display']['fixed']=dict(rotation=[0,-180,a],translation=[*rounded(ctr*[-1,1]),0],scale=[scale]*3)
    write_json(folder/(name+'.bbmodel'),book)
    print(name,len(book['elements']))
    return book
if __name__=='__main__':
    if len(sys.argv)==1: bbmodel()
    else:bbmodel(False)

