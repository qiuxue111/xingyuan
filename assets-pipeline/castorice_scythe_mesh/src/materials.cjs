// Parametric paint on the loft UVs. All islands have bleed outside their UV bounds.
const {createCanvas,Path2D}=require('../work/node_modules/@napi-rs/canvas'), fs=require('fs'),path=require('path')
const R=path.resolve(__dirname,'..'), rect=require('../work/uv.json')
const W='#fffefd',ice='#f7f3ff',vio='#b996d6'
let canvas,g,mask=null
function init(col){canvas=createCanvas(1024,1024);g=canvas.getContext('2d');g.fillStyle=col;g.fillRect(0,0,1024,1024)}
function part(k,fn){
 let [x,y,w,h]=rect[k];g.save();g.translate(x,y);g.scale(w/1000,h/200);g.beginPath();g.rect(-7*1000/w,-7*200/h,1000+14*1000/w,200+14*200/h);g.clip();fn();g.restore()
}
const stops=(a,col)=>{for(let [i,k] of col.entries())Array.isArray(k)?a.addColorStop(...k):a.addColorStop(i/(col.length-1),k);return a}
const grad=(col,vert=false)=>stops(g.createLinearGradient(0,0,vert?0:1000,vert?200:0),col)
function band(col,vert=false){g.fillStyle=Array.isArray(col)?grad(col,vert):col;g.fillRect(-60,-30,1120,260)}
function paint(s,col,a=1){g.globalAlpha=a;g.fillStyle=col;g.fill(new Path2D(s));g.globalAlpha=1}
function line(s,col,w=2,a=1){g.globalAlpha=a;g.lineWidth=w;g.strokeStyle=col;g.stroke(new Path2D(s));g.globalAlpha=1}
function diamond(x,y,w,h,col=W,alpha=1){paint('M'+(x-w)+' '+y+' Q'+x+' '+y+' '+x+' '+(y-h)+' Q'+x+' '+y+' '+(x+w)+' '+y+' Q'+x+' '+y+' '+x+' '+(y+h)+' Q'+x+' '+y+' '+(x-w)+' '+y,col,alpha)}
function save(key){
 let pp=canvas.toBuffer('image/png')
 fs.writeFileSync(R+'/textures/castorice_scythe_'+key+'.png',pp)
}
init('#e8b8f2')
part('blade',()=>{
 band(['#e38bed','#e99bec','#efb1fa','#edbafa','#eed2fc','#faf3ff','#f2e7ff','#e1c5f7','#bb8cdf','#9f61d6','#6c419c'])
 band(['#fcdbff99','#c988dc44','#fff4ff05','#fff9ff39','#fffaffb3'],true)
 paint('M-20 5 Q238 24 322 0 L561 0 Q471 8 408 66 Q299 49 0 45Z','#b45db5',.22)
 paint('M-10 46 Q240 38 391 60 Q267 109 245 191 Q83 149 -10 205Z','#ffc4ff',.52)
 paint('M110 201 Q246 199 349 62 Q506 81 599 75 Q372 97 311 198Z','#fffaff',.56)
 paint('M269 197 C330 135 386 62 539 70 Q664 96 719 211 L269 210Z','#fffefe',.75)
 paint('M474 0 Q498 48 552 64 Q594 23 671 56 Q590 19 589 0Z',W,.19)
 paint('M495 -12 Q613 55 684 80 Q731 78 810 25 L924 7 Q710 179 495 -12Z','#a46fc8',.18)
 paint('M599 78 C740 56 791 7 947 44 Q880 52 823 85 Q731 129 599 78Z','#fffaff',.33)
 paint('M657 104 C818 102 814 8 1025 18 L1012 146 Q891 157 835 130 Q739 92 657 104Z','#924dbb',.47)
 paint('M790 151 C882 115 891 162 1040 62 L1020 201 L839 213Z','#553486',.36)
 paint('M674 195 C760 117 795 79 921 135 C825 133 804 187 787 202Z','#efe2ff',.75)
 // White frost veins follow the arc of the steel, branching into curled petal ends.
 paint('M12 191 C271 189 270 104 392 65 C465 41 572 68 612 81 Q482 57 396 72 C270 121 267 193 12 191Z',ice,.94)
 paint('M311 48 C441 73 454 62 515 -5 L539 -9 C463 64 457 81 311 48Z',W,.93)
 paint('M341 63 Q295 64 204 46 Q314 62 463 57Z',W,.84)
 paint('M419 120 Q511 24 583 36 Q497 28 419 120Z',ice,.68)
 paint('M484 81 Q535 69 562 24 Q548 60 544 67 Q702 65 759 15 Q685 83 550 75 Q616 87 660 136 Q572 60 484 81Z',W,.95)
 paint('M523 65 C607 67 671 84 748 97 C862 113 854 172 980 83 C875 181 854 120 753 107 Q643 92 523 65Z',W,.92)
 paint('M691 81 C732 81 775 81 841 24 Q778 90 739 86 Q783 103 823 171 Q765 91 691 81Z',ice,.92)
 paint('M347 188 C382 143 408 78 502 70 Q431 89 395 151 L373 188Z','#c5a6da',.21)
 paint('M495 91 C582 83 655 131 676 186 Q624 120 495 91Z','#b18cce',.28)
 paint('M596 181 C663 137 738 178 806 126 Q772 174 707 171 Q673 156 596 181Z',W,.88)
 line('M-12 3 C430 15 679 4 1010 3',ice,3.5,.78)
 paint('M-10 181 C207 181 285 181 344 166 Q412 153 504 178 C627 165 700 200 813 163 Q926 192 1010 137 L1010 210 L-10 210Z',grad(['#ffddff','#fffaff','#ffffff','#fff8ff','#eebbf9']),.85)
 line('M-1 196 Q471 200 780 196 L1002 198',W,5,.98)
 for(let [x,y,r] of [[388,65,6],[536,68,8],[597,76,6],[755,97,5],[245,63,4],[841,40,3],[476,30,3],[680,32,4]])diamond(x,y,r,r*3,W)
 for(let [x,y] of [[204,105],[263,116],[318,38],[444,31],[520,102],[605,48],[655,58],[712,47],[797,32],[814,71],[789,125],[856,148],[913,52]])diamond(x,y,2.3,6,W,.98)
})
for(let key of ['barb','plume'])part(key,()=>{
 band(key=='barb'?['#f1a3f5','#e4a0ef','#dfa0ed','#ffbff5']:['#824aac','#bd85e2'])
 paint('M0 180 Q666 5 1000 5 L1000 72 Q600 54 0 180Z',ice,.46)
 paint('M-30 176 Q500 88 1001 56 L1010 131 Q587 112 -30 188Z','#944cb0',.4)
 line('M0 191 Q542 121 1021 75',W,4,.5)
})
let data=g.getImageData(0,0,1024,1024)
for(let i=0;i<data.data.length;i+=4){
 let x=i/4%1024,y=(i/4096)|0,u=(x-12)/1000,v=(y-12)/766
 let a=195+31*Math.max(0,1-u/.54)+52*Math.pow(Math.max(0,Math.min(1,v)),4)+17*Math.sin(Math.PI*u)**2
 if(u<.42&&v<1.01){
   let tint=.40*Math.max(0,Math.min(1,(.42-u)*7))
   for(let j=0;j<3;j++)data.data[i+j]=data.data[i+j]*(1-tint)+[255,184,246][j]*tint
 }
 if(data.data[i+1]>237)a+=18
 if(v<.035||v>.96)a+=16
 data.data[i+3]=Math.min(251,a)
}
g.putImageData(data,0,0)
save('blade')
init('#c8b2d6')
for (let [k,n] of ['white','lace','lily','shell'].entries())part(n,()=>{
 band([['#d8c7e3','#fdfbff','#ebe8f7',W],['#cdc2e3','#ece8f7','#fffaff','#e4ddec'],['#e3d0ed',W,'#f6f1fb',W],['#c4b3d5','#fff8ff','#fbf4ff','#ddd4ec']][k])
 band(['#88719a9e','#f1e8ff4a','#ffffff28','#ffffff80','#ebdff44a','#a38fb48f'],true)
 paint('M-24 109 C120 84 340 162 514 130 Q814 48 1040 3 Q798 87 549 153 Q358 190 -24 109Z','#9580ad',.18)
 paint('M-20 0 Q132 48 250 41 C542 30 724 75 852 143 Q599 68 482 70 Q161 81 -20 0Z',W,.62)
 paint('M-20 179 Q288 163 462 193 C622 209 871 149 1051 84 L1049 215 L-20 217Z','#a792bc',.26)
 paint('M-20 12 Q375 20 553 93 Q289 14 157 29 Q86 31 -20 12Z',W,.9)
 if(k%2)paint('M-20 140 C265 110 422 4 846 56 Q500 22 289 119 Q87 137 -20 140Z','#c0a6d0',.53)
 else paint('M-26 118 Q345 144 463 90 C578 34 789 36 1045 69 Q808 58 668 81 Q474 122 358 139 Q167 147 -26 118Z',W,.82)
 if(k===2||k===1){
  line('M225 178 Q620 148 857 40 Q743 144 541 144',W,3,.92)
  paint('M281 159 Q541 90 690 106 Q477 101 281 159Z','#b39ac5',.52)
 }
})
for(let [k,n] of ['violet','iris','rose','thorn'].entries())part(n,()=>{
 band([['#251634','#423050','#523661','#261d3d'],['#d596f5','#9764bc','#7d5195','#daaef8'],['#3a264f','#6c458c','#57376d','#3c2b57'],['#241133','#401c58','#621584','#d792d7']][k])
 band(['#2b173c9f','#bc7ad921','#e9bcff42','#1d102966','#26133377'],true)
 paint('M-26 75 Q355 71 527 85 C699 122 821 108 1033 85 L1008 201 Q734 214 416 132 Q200 89 -26 75Z','#281634',.43)
 paint('M-20 103 Q340 76 503 91 Q775 100 1030 10 Q893 97 609 110 Q481 89 -20 103Z','#be85e5',.43)
 paint('M-36 190 L157 76 Q536 66 697 27 Q415 87 177 88Z','#dbb5ff',.21)
 if(k===1)band(['#efc7ff46','#bc79e51c','#ede5ff77'])
 if(k===1||k===3)paint('M-50 16 Q163 156 616 101 Q199 183 -50 16Z','#e5baff',.46)
 if(k===3)paint('M400 0 L996 98 L655 104 L530 45Z','#260c33',.65)
})
part('lance',()=>{
 band(['#523970','#714289','#9362ae','#9766b2','#8250a3','#d8b3eb'])
 paint('M-9 93 Q394 79 565 99 L1040 100 L1038 213 L-8 213Z','#542f77',.45)
 paint('M-8 105 L534 98 L703 160 L-24 148Z','#cca8fc',.28)
 paint('M-10 5 L489 97 L829 24 Q696 60 614 100 Q219 104 -10 5Z','#e3bcff',.35)
 paint('M-23 98 L517 89 L1032 101 L517 104Z','#e8bafa',.99)
 paint('M-30 32 Q284 43 549 92 L380 83Z',W,.48)
 line('M-50 5 L472 9 L1030 2','#e7b6f3',14)
 line('M-50 197 L581 191 L1020 201','#dcadee',16)
 diamond(527,97,26,10)
})

part('pearl',()=>{
 // the UV chart is azimuthal, so both domes share the rim
 let a=g.createRadialGradient(0,0,0,0,0,535)
 g.save();g.scale(1,.2);g.translate(500,500)
 a=stops(g.createRadialGradient(-110,-150,5,0,0,518),['#fff8ff','#fff7ff','#faecff','#f2dcfa','#dfb8ee','#9161a6'])
 g.fillStyle=a;g.fillRect(-545,-545,1090,1090)
 paint('M-501 -25 Q-430 260 -106 330 Q211 448 462 105 Q141 610 -175 417 Q-483 325 -501 -25Z','#fff3ff',.47)
 paint('M-483 88 Q-283 364 -20 283 Q-329 393 -483 88Z','#e1b5ec',.57)
 paint('M-179 -367 C-440 -349 -446 -80 -287 -118 C-215 -145 -218 -272 -179 -367',W,.72)
 diamond(235,-140,36,79,W,.94);diamond(210,-60,11,15,W,.89)
 g.restore()
})
for(let k of ['bud','opal'])part(k,()=>{
 band(['#f8edff','#e8d5f5','#b592d3','#ceabea','#9375ab'])
 paint('M0 3 L733 107 L1030 101 L1020 192 Q261 73 -20 142Z','#7f5caa',.56)
 paint('M-26 100 Q237 88 540 69 L887 121 L408 124Z','#f1d9fd',.66)
 paint('M-30 33 Q554 82 999 64 L998 12 Q396 88 64 -10Z','#9e72bd',.44)
 paint('M-20 6 Q446 64 910 12 L1054 0 L1054 -20 L-20 -20Z',W)
 paint('M-20 165 Q596 198 821 142 L1010 50 L1050 221 L-20 223Z','#fff8ff')
 paint('M99 36 Q491 95 1014 104 Q538 106 454 89 Q582 97 857 51 Q585 74 517 84 Q340 50 99 36Z',ice,.93)
 paint('M279 136 Q448 104 588 105 Q595 114 761 148 Q653 107 618 102 Q495 96 279 136Z',W,.85)
 line('M188 27 Q468 98 851 96',W,3,.6)
 diamond(486,91,29,12);diamond(684,100,19,7)
 if(k=='opal') {
  paint('M-20 202 Q348 77 765 71 Q250 50 -19 90Z','#eee9fe',.63)
  paint('M-10 8 Q182 89 602 86 Q206 60 50 -10Z',W,.93)
  paint('M-5 179 Q415 101 949 113 Q330 76 -5 179Z','#fff8ff',.91)
 }
})
part('shaft',()=>{
 band(['#f6eefc','#e0d3ee','#c5a9d3','#9a7eb7','#856ca3','#785489','#614277','#593b70','#4d365f'])
 band(['#40215696','#ded1fe26','#fde8ff08','#1e0b3840','#220f3f83'],true)
 paint('M-21 20 Q299 41 125 120 Q191 41 -21 20Z',W,.73)
 paint('M-40 55 Q438 85 1025 35 Q642 102 460 92Z','#ffeaff',.22)
 paint('M655 195 Q789 117 905 93 L1020 0 L1020 209Z','#301d4a',.43)
 line('M54 38 Q443 70 909 46',W,3,.28)
})
part('stem',()=>{
 band(['#533767','#9a70b6','#eee6f8','#a17abd','#f2e9fa','#fdfaff'])
 band(['#5f416b88','#fbebff44','#fdf7ff22','#30144372'],true)
 paint('M-9 140 L209 30 L379 132 L506 65 Q609 109 855 72 L1000 127 L554 116 L409 178 L228 70Z',W,.69)
 paint('M195 112 L327 9 L244 116 L372 168Z','#ceb7ed',.78)
 line('M230 105 L351 66 L463 126 L570 77',W,5)
})
part('root',()=>{
 band(['#452663','#51305f','#8863a1','#f3ebfb','#f8efff','#f9f6fb'])
 band(['#4b335e93','#ede2fb22','#e8c7f422','#542a7266'],true)
 paint('M-10 102 L349 56 L518 103 L882 107 L453 139 L304 116Z','#ac8dc2',.82)
 paint('M920 67 L420 90 L53 55 L399 118Z',W,.86)
 paint('M-22 60 L359 88 L681 196 Q293 92 -22 135Z','#55396d',.73)
 line('M324 88 L666 100 L841 59','#fff8ff',3)
})
save('body')

