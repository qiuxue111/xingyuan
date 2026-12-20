const {createCanvas,loadImage,GlobalFonts}=require('../work/node_modules/@napi-rs/canvas'),fs=require('fs');GlobalFonts.registerFromPath('C:/Windows/Fonts/msyh.ttc','YH')
const dir='../castorice_scythe_gpt/previews/display/'
;(async()=>{let a=createCanvas(1680,990),g=a.getContext('2d')
g.fillStyle='#191926';g.fillRect(0,0,1680,990)
let k=0
for(let n of ['grip/three_quarter','firstperson_righthand','framing/gui','thirdperson_righthand','grip/right_side']){
 const z=await loadImage(dir+n+'.png'),w=k<2?810:534,h=k<2?506:335,x=k<2?20+k*830:20+(k-2)*553,y=k<2?67:636
 g.fillStyle='#292936';g.fillRect(x,y,w,h)
 let d=Math.min(w/z.width,h/z.height)
 g.drawImage(z,x+(w-z.width*d)/2,y+(h-z.height*d)/2,z.width*d,z.height*d)
 g.font="22px YH";g.fillStyle='#f0e8ff'
 g.fillText(['第三人称右手','第一人称右手','物品栏','第三人称默认相机','握柄侧视'][k],x+2,y-20);k++
}
fs.writeFileSync(dir+'overview.png',a.toBuffer('image/png'))
})()

