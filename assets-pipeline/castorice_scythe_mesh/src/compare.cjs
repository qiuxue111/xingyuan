const {createCanvas,loadImage,GlobalFonts} = require('../work/node_modules/@napi-rs/canvas'),fs=require('fs'),path=require('path')
const root=path.resolve(__dirname,'..'), ref=root.slice(0,-5)+'/ref/'
GlobalFonts.registerFromPath('C:/Windows/Fonts/msyh.ttc','YH')
const box=[[9,7,185,195],[219,46,356,155],[317,62,475,172],[205,117,313,244],[197,248,256,357],[209,517,307,706]]
const names=['弯月刃尖与背刺','宝珠与花托','回卷花萼与尾刺','四翼花颈','菱形穿孔','镰尾花苞']
let dir=process.argv[2],lab=process.argv[3],out=path.dirname(dir)+'/compare_'+path.basename(dir)
fs.mkdirSync(out,{recursive:true})
function panel(w,h) {
 let c=createCanvas(w,h),g=c.getContext('2d')
 function fill(x,y,w,h,col='#363636'){g.fillStyle=col;g.fillRect(x,y,w,h)}
 fill(0,0,w,h,'#161624')
 function title(x,y,t,s=20,col='#e6dff2'){g.fillStyle=col;g.font=s+'px YH';g.fillText(t,x,y)}
 function save(n){fs.writeFileSync(out+'/'+n+'.png',c.toBuffer('image/png'))}
 return {c,g,fill,title,save}
}
;(async()=>{
const orig=await loadImage(ref+'scythe_front_clean.png')
const big=panel(1620,1384)
big.title(24,44,lab+'    /    遐蝶镰刀     ·     六处等比例对照',26)
big.title(1250,42,'左侧为参考，右侧为实拍模型',19,'#bca2dd')
for(let i=0;i<6;i++){
 let z=await loadImage(dir+'/zone'+(i+1)+'.png'), [l,t,r,b]=box[i],d=Math.max(r-l,b-t)
 let {c,g,fill,title,save}=panel(2356,1260)
 title(13,40,'0'+(i+1)+'      '+names[i],26)
 title(13,76,'参考图  /  FRONT',20,'#ccbadf');title(1184,76,lab+'  /  BLOCKBENCH',20,'#ccbadf')
 fill(12,88,1160,1160);fill(1184,88,1160,1160)
 g.save();g.beginPath();g.rect(12,88,1160,1160);g.clip()
 g.drawImage(orig,12+580-(r+l)*580/d,88+580-(t+b)*580/d,484*1160/d,712*1160/d)
 g.restore()
 g.drawImage(z,1184,88)
 save('0'+(i+1))
 let x=14+800*(i%2),y=58+438*(i>>1)
 big.title(x+4,y+25,'0'+(i+1)+'    '+names[i],20,'#d7c2ed')
 big.g.drawImage(c,12,88,2332,1160,x+4,y+34,783,390)
}
big.save('details')
let f=panel(1690,900)
for(let [i,n] of ['front','back','left','right','oblique'].entries()){
 let im=await loadImage(dir+'/'+n+'.png'),x=[18,545,1072,1154,1236][i],w=[515,515,70,70,436][i]
 f.fill(x,65,w,816,'#262532')
 f.title(x,45,['正面','背面','左','右','斜视'][i],22)
 f.g.drawImage(im,(1160-w*1160/816)/2,0,w*1160/816,1160,x,65,w,816)
}
f.save('views')
})()
