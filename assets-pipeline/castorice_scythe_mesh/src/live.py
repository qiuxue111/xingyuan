"""Private cameras only. Project loading creates a new tab, never overwrites an open project."""
from pathlib import Path
import sys,json,uuid,time,base64
import os
sys.path.insert(0, os.environ.get('MC_MODELING_SKILL_SCRIPTS', ''))
from bb_client import Client,structured
from bb_capture import image_data
D=Path(__file__).resolve().parents[1]
A=D.with_name('castorice_scythe_gpt')
BASE='27e69c66-e3ed-1939-f345-e07eaa32f1c7'
def call(k,**args):return structured(c.tool(k,args))
def ev(code):return call('risky_eval',code='(()=>{'+code+'})()')
def info():return ev('return {pr:Project.uuid,tabs:ModelProject.all.map(p=>[p.uuid,p.name,p.saved,p.save_path]),mode:Modes.selected.id,tx:Texture.all.map(t=>[t.name,t.width,t.height,t.error]),m:Mesh.all.length,f:Mesh.all.reduce((a,b)=>a+Object.keys(b.faces).length,0),b:Cube.all.length}')
def check(i):
 if call('get_project_info')['project']['uuid']!=i:raise RuntimeError('Changed project')
def opening(p,i):
 p=Path(p).resolve()
 assert p.suffix=='.bbmodel' and p.is_file() and (p.is_relative_to(D) or p.is_relative_to(A))
 check(i)
 ev('const prev=Project?.uuid,path='+json.dumps(str(p))+';if(prev!=='+json.dumps(i)+')throw Error("wrong tab");if(ModelProject.all.some(p=>p.save_path===path))throw Error("already open");Blockbench.read([path],{readtype:"text"},files=>{if(Project?.uuid===prev&&files[0]&&files[0].path===path)Codecs.project.load(JSON.parse(files[0].content),{path})});return {requested:path}')
 time.sleep(1)
 a=info()
 if not any(k==a['pr'] and path==str(p) for k,n,sv,path in a['tabs']):raise RuntimeError(a)
 print(a)
 return a['pr']
def close(i):
 assert i!=BASE
 check(i)
 print(ev("if(!Project.saved||Project.uuid!=="+json.dumps(i)+"||!"+json.dumps([str(D)+'\\',str(A)+'\\'])+".some(t=>Project.save_path.startsWith(t)))throw Error('protected');Project.close();return {closed:true}"))
 time.sleep(.5)
 print(info())
def shot(i,folder,views,size=(1160,1160)):
 check(i)
 folder=Path(folder);folder.mkdir(parents=True,exist_ok=True)
 v='inspect_'+uuid.uuid4().hex[:10]; states={}
 c.tool('create_offscreen_view',dict(id=v,width=size[0],height=size[1],antialias=True,copy_view='none'))
 try:
  for name,(pos,target,zoom) in views.items():
   check(i)
   r=c.tool('set_camera_angle',dict(view=v,position=pos,target=target,projection='orthographic',zoom=zoom,format='png'))
   (folder/(name+'.png')).write_bytes(image_data(r))
   states[name]=structured(r)['view']
 finally:
  try:c.tool('delete_offscreen_view',dict(view=v))
  except RuntimeError as e:
   if 'onContextMenu is not defined' not in str(e) or any(p['id']==v for p in call('list_views')['views']) or ev('return {remaining:Preview.all.some(p=>p.id==="'+('mcp_offscreen_'+v)+'")}')['remaining']:raise
   states['cleanup_warning']='Plugin controls.dispose reported onContextMenu after view deletion; verified absent from both registries.'
  (folder/'cameras.json').write_text(json.dumps(states,indent=2))
 print(folder)
boxes=[(9,7,185,195),(219,46,356,155),(317,62,475,172),(205,117,313,244),(197,248,256,357),(209,517,307,706)]
def coord(x,y,isA):
 if isA:return (x-107)/15.35-8,(494-y)/15.35
 return (x-224)/15.5,8+(360-y)/15.5
def clay(i,folder,isA=False):
 check(i)
 state=ev('return {s:Texture.all.map(t=>t.getMaterial().uniforms.SHADE.value)}')['s']
 try:
  ev('if(Project.uuid!=='+json.dumps(i)+')throw Error("wrong tab");Texture.all.forEach(t=>t.getMaterial().uniforms.SHADE.value=true); return {ok:true}')
  shot(i,folder,cameras(isA))
 finally:
  ev('const p=ModelProject.all.find(p=>p.uuid==='+json.dumps(i)+');if(p)p.textures.forEach((t,j)=>t.getMaterial().uniforms.SHADE.value='+json.dumps(state)+'[j]);return {done:true}')
def cameras(isA=False,zones=True):
 x,y=coord(242,356,isA)
 cams={k:([x+dx,y+dy,dz],[x,y,0],.59) for k,(dx,dy,dz) in dict(front=(0,0,70),back=(0,0,-70),left=(-70,0,0),right=(70,0,0),oblique=(42,13,60),top=(0,70,.01),bottom=(0,-70,.01)).items()}
 for k,(l,t,r,b) in enumerate(boxes+[(10,8,472,249)],1):
  x,y=coord((l+r)/2,(t+b)/2,isA)
  z=1160*(15.35 if isA else 15.5)/(40*max(r-l,b-t))
  if zones:cams['zone'+str(k) if k<7 else 'crown']=([x,y,54],[x,y,0],z)
  if k==2:cams['orb_angle']=([x+34,y+6,39],[x,y,0],z*.86)
 return cams
def display(i,folder):
 check(i)
 folder=Path(folder);folder.mkdir(exist_ok=True,parents=True)
 assert info()['mode']=='edit'
 try:
  for slot in ['thirdperson_righthand','firstperson_righthand','gui','fixed','ground']:
   check(i)
   c.tool('enter_display_mode',dict(slot=slot))
   time.sleep(.65)
   check(i)
   if slot=='gui':shot(i,folder/'framing',{'gui':([0,0,32],[0,0,0],3.67)},(1024,1024))
   if slot=='thirdperson_righthand':shot(i,folder/'grip',{'right_side':([60,17,-5],[0,17,-5],.47),'three_quarter':([64,26,-18],[0,17,-5],.47)},(1140,912))
   (folder/(slot+'.png')).write_bytes(image_data(c.tool('capture_screenshot',dict(view='active',format='png'))))
 finally:
  check(i);c.tool('set_mode',dict(mode_id='edit'))
if __name__=='__main__':
 with Client(timeout=80) as c:exec(sys.argv[1])



