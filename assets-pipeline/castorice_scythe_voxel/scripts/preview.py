"""Rasterize orthographic views from the actual saved cube transforms and embedded UV atlas."""
import cv2
from inspect_forms import ZONES
from sculpt import *
from PIL import ImageDraw,ImageFont
def make_image():
    d=json.loads((OUT/'castorice_gpt.bbmodel').read_text('utf8'))
    textures=[np.array(Image.open(io.BytesIO(base64.b64decode(t['source'].split(',')[-1])))) for t in d['textures']]
    a=np.zeros((712*5,484*5,3),np.uint8)
    a[:]=[54]*3
    for e in sorted(d['elements'],key=lambda e:e['to'][2]):
        face=e['faces']['south']
        if face['texture']==None:continue
        texture=textures[face['texture']]
        u,v,u2,v2=arr(face['uv'])*8
        center=(arr(e['origin'][:2])*[U,-U]+[107,494])*5
        dims=(arr(e['to'][:2])-arr(e['from'][:2]))*U*5
        R=rot(-e['rotation'][-1])
        half=np.abs(R)@dims*.5
        x0,y0=np.floor(center-half).astype(int);x1,y1=np.ceil(center+half).astype(int)
        yy,xx=np.mgrid[y0:y1,x0:x1]
        local=(np.stack((xx,yy),2)+.5-center)@R/dims+.5
        keep=((local>=0)&(local<1)).all(2)
        pix=(local[keep]*[u2-u,v2-v]+[u,v]).astype(int)
        colors=texture[pix[:,1],pix[:,0]]
        alpha=colors[:,3:]/255.
        a[yy[keep],xx[keep]]=colors[:,:3]*alpha+a[yy[keep],xx[keep]]*(1-alpha)
    return a
def proof():
    model=make_image();d=OUT/'previews';d.mkdir(exist_ok=True)
    Image.fromarray(model).save(d/'java_5x.png')
    ref=np.array(Image.open(BASE.parents[1]/'ref'/'scythe_front_clean.png').convert('RGB'))
    font='C:/Windows/Fonts/msyh.ttc'
    def comparison(area,title,path,zoom):
        x,y,x2,y2=area
        size=((x2-x)*zoom,(y2-y)*zoom)
        left=cv2.resize(ref[y:y2,x:x2],size,interpolation=cv2.INTER_NEAREST)
        right=cv2.resize(model[y*5:y2*5,x*5:x2*5],size,interpolation=cv2.INTER_AREA)
        b=Image.new('RGB',(size[0]*2+60,size[1]+114),'#18171e')
        b.paste(Image.fromarray(left),(20,92));b.paste(Image.fromarray(right),(40+size[0],92))
        draw=ImageDraw.Draw(b)
        draw.text((20,14),title,font=ImageFont.truetype(font,24),fill='#faf5ff')
        for off,sub in [(20,'原图'),(40+size[0],'Java 立方体 · 正交投影')]:
            draw.text((off,56),sub,fill='#dcbaf5',font=ImageFont.truetype(font,18))
        b.save(d/path)
    comparison((0,0,484,712),'遐蝶镰刀   /   完整轮廓','overview.png',2)
    for i,title in enumerate(['弯月晶刃','宝珠花托','镰背长刺','蝶翼花颈','菱形通孔','镰尾花苞']):
        x,y,x2,y2=ZONES[i]
        if i==4:x=179;x2=280
        comparison((x,y,x2,y2),f'0{i+1}   /   '+title,f'zone_{i+1}.png',min(5,928//(x2-x)))
if __name__=='__main__':proof()

