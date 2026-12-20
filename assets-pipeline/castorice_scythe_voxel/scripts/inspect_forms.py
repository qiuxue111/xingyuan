from sculpt import *
from PIL import ImageDraw,ImageFont
def bounds(x,y,w,h):return (x,y,x+w,y+h)
ZONES=[(12,15,238,193),(220,38,363,156),(312,55,470,180),(207,103,318,255),(202,235,262,355),(222,581,298,704)]
def view(x,y,w,h,scale,axis=0,outline=True):
    im=Image.new("RGB",(int(w*scale),int(h*scale)),(37,35,47));draw=ImageDraw.Draw(im)
    def depth(e):
        if not axis:return (e['z']+e['d']/2)
        return axis*e['c'][0]
    for i,e in enumerate(sorted(data,key=depth)):
        if not axis:pts=e['corners']
        else:
            lo=e['corners'][:,1].min();hi=e['corners'][:,1].max()
            z=e['z'];off=e['d']*.5
            pts=arr([(z-off,lo),(z-off,hi),(z+off,hi),(z+off,lo)])
        k=int(min(226,145+3.9*e['d']))
        draw.polygon([tuple(p) for p in (pts-[x,y])*scale], fill=(k-4,k-2,k+2),outline=(116,115,119) if outline else None,width=1)
    return im
def write(label):
    d=OUT/label;d.mkdir(exist_ok=True,parents=True)
    front=view(0,0,484,712,2,outline=False)
    a,b=view(-30,0,60,712,2,axis=1),view(-30,0,60,712,2,axis=-1)
    full=Image.new("RGB",(2176,1424))
    for pic,x in [(front,0),(front.transpose(Image.Transpose.FLIP_LEFT_RIGHT),968),(a,1936),(b,2056)]: full.paste(pic,(x,0))
    full.save(d/'four_directions.png')
    for i,(x,y,x2,y2) in enumerate(ZONES):
        s=min(7,960/max(x2-x,y2-y))
        view(x,y,x2-x,y2-y,s).save(d/f'zone{i+1}.png')
if __name__=='__main__':write(sys.argv[1])

