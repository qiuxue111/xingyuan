import live as L
from live import *
import json
i='91384b12-d125-7e6e-28d2-41f4c8507225'
with Client(timeout=30) as c:
 L.c=c;check(i)
 try:
  for slot,options in {'thirdperson_righthand':[(32,-90,0,0,1.1,4.5,.88),(22,-90,0,0,1.4,3.9,.84),(38,-90,0,0,.87,4.65,.85)],'firstperson_righthand':[(-8,-58,12,-.4,1.4,-1.5,.46),(-8,-53,8,-.25,1.1,-1.5,.415)]}.items():
   c.tool('enter_display_mode',dict(slot=slot));time.sleep(.42)
   for k,(x,y,z,dx,dy,dz,s) in enumerate(options):
    check(i)
    ev('if(Project.uuid!=='+json.dumps(i)+')throw Error("changed"); const a=DisplayMode.display_base;a.rotation.set(...'+json.dumps([x,y,z])+'.map(n=>n*Math.PI/180));a.position.set(...'+json.dumps([dx,dy,dz])+');a.scale.setScalar('+str(s)+');a.updateMatrixWorld(true);return {ok:true}')
    time.sleep(.12)
    (D/'work'/('pose_'+slot[:1]+str(k)+'.png')).write_bytes(image_data(c.tool('capture_screenshot',dict(view='active',format='png',max_size=707))))
    if slot.startswith('third'):
     shot(i,D/'work',{'side'+str(k):([55,16,0],[0,16,0],.38)},(730,640))
   check(i);ev('DisplayMode.updateDisplayBase();return {ok:true}')
 finally:
  check(i);ev('DisplayMode.updateDisplayBase();return {ok:true}');c.tool('set_mode',dict(mode_id='edit'))

