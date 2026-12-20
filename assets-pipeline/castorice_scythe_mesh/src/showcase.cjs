const {createCanvas,loadImage,GlobalFonts}=require('../work/node_modules/@napi-rs/canvas'),fs=require('fs'),path=require('path')
const R=path.resolve(__dirname,'..'), refs=R.slice(0,-5)+'/ref/',J=R.slice(0,-5)+'_gpt/previews/'
GlobalFonts.registerFromPath('C:/Windows/Fonts/msyh.ttc','YH')
GlobalFonts.registerFromPath('C:/Windows/Fonts/msyhbd.ttc','YHB')
function board(w,h){
 const img=createCanvas(w,h),g=img.getContext('2d')
 function box(x,y,w,h,color){g.fillStyle=color;g.fillRect(x,y,w,h)}
 function label(x,y,words,size,color='#ebe7f4',bold=false){g.fillStyle=color;g.font=size+'px '+(bold?'YHB':'YH');g.fillText(words,x,y)}
 function save(name){fs.writeFileSync(R+'/views/'+name+'.png',img.toBuffer('image/png'))}
 box(0,0,w,h,'#18171f')
 function fit(im,x,y,w,h,scale=1){let m=Math.min(w/im.width,h/im.height)*scale;g.save();g.beginPath();g.rect(x,y,w,h);g.clip();g.drawImage(im,x+(w-im.width*m)/2,y+(h-im.height*m)/2,im.width*m,im.height*m);g.restore()}
 return {box,label,save,fit,g}
}
;(async()=>{
let ref=await loadImage(refs+'scythe_front_clean.png'),base=await loadImage(R+'/work/cal/front.png'),block=await loadImage(J+'blockbench/front.png'),mesh=await loadImage(R+'/views/final/front.png')
let {box,label,save,fit,g}=board(2058,966)
label(28,62,'遐蝶  /  镰刀',37,'#faf5ff',true);label(300,60,'正面轮廓对照',23,'#caafd8')
label(1680,58,'BLOCKBENCH     /     选型对照',21,'#a498b4')
for(let [i,p] of [ref,base,block,mesh].entries()){
 let x=25+505*i
 box(x,105,493,754,i===0?'#363636':'#2b2933')
 if(!i)fit(p,x,105,493,754,1.005)
 else fit(p,x,105,493,754,754/493*(i===3?1.029:1.018))
 label(x,905,['原画参考','原工程快照','Java 方块版','曲面定稿'][i],26,i===3?'#f1cdff':'#eee9f9',true)
 label(x,942,['纯武器正面','114 个体块   /   3 张贴图','150 个体块   /   128 × 128','6,000 个三角面   /   1024 × 1024'][i],20,'#c3b9d2')
}
save('comparison')
let b=board(1780,1110)
b.label(32,72,'遐蝶镰刀',42,'#f9f1ff',true)
b.label(251,69,'曲面定稿',26,'#d2b7dc')
b.label(1329,68,'BLOCKBENCH   /   NEOFORGE  1.21.1',20,'#bbabce')
b.box(30,115,617,962,'#24232e')
b.fit(mesh,30,115,617,962,1.57)
let crown=await loadImage(R+'/views/final/crown.png')
b.box(665,115,1085,535,'#282433');b.g.drawImage(crown,0,279,1160,572.0,665,115,1085,535)
let names=['花托与宝珠','蝴蝶花颈','镰尾晶苞']
for(let j=0;j<3;j++){
 let x=665+368*j
 b.box(x,671,349,349,'#302b3a')
 let im=await loadImage(R+'/views/final/'+['orb_angle','zone4','zone6'][j]+'.png')
 b.fit(im,x,671,349,349)
 b.label(x,1062,names[j],21,'#ddd0e9')
}
b.save('showcase')
})()
