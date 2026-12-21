(() => {
  const {hash,random,noise,smooth,mix,clamp}=Gorge;
  const {sin,cos,abs,PI,pow}=Math;
  function sheet(width=512,height=512,relief=true){
    const canvas=document.createElement('canvas');
    canvas.width=width;canvas.height=height;
    if(relief)canvas.relief=sheet(width,height,false);
    return canvas.getContext('2d');
  }
  function stamp(ctx,image,...rect){
    ctx.drawImage(image,...rect);
    ctx.canvas.relief.drawImage(image.relief.canvas,...rect);
  }
  // Derive tangent normals after compositing, so rotated branch leaves retain their own veins.
  function normals(canvas){
    const {width:w,height:h,relief}=canvas,im=relief.getImageData(0,0,w,h),d=im.data;
    const out=new Uint8Array(d.length);
    for(let i=0;i<d.length;i+=4){
      let x=0,y=0;
      if(d[i+3]>100){
        if(d[i-1]>100&&d[i+7]>100)x=(d[i-4]-d[i+4])*.014;
        if(d[i-4*w+3]>100&&d[i+4*w+3]>100)y=(d[i+4*w]-d[i-4*w])*.014;
      }
      const k=127.5/Math.sqrt(1+x*x+y*y);
      out[i]=128+x*k;out[i+1]=128+y*k;out[i+2]=127.5+k;out[i+3]=255;
    }
    delete canvas.relief;
    canvas.leafNormals=out;
  }
  const stripe=x=>abs(x-Math.round(x));
  // Each blade runs from its petiole at the bottom to a slightly off-centre tip.
  // Colour, vein relief and ageing share a coordinate system, including on curled leaves.
  function blade(seed,base,kind,size=256){
    const ctx=sheet(size,size),im=ctx.createImageData(size,size),pixels=im.data;
    const relief=ctx.createImageData(size,size),h=relief.data;
    const r=random(11,seed),tilt=(r()-.5)*.125,bow=(r()-.5)*.062,phase=6.28*r();
    const litter=kind==='dry'||kind==='oak'||kind==='russet'||kind==='straw';
    const narrow=kind==='reed'||kind==='bamboo',oak=kind==='oak',small=size<128;
    const ribs=6+Math.floor(3*r()),gloss=kind==='back'?.1:narrow?.28:kind==='russet'?1.18:litter?.4:.9;
    const teeth=kind==='toothed'||kind==='straw'||kind==='russet';
    const chips=Array.from({length:litter?12:3},()=>[.12+.77*r(),r()<.5?-1:1,.004+.018*r(),r()*.14]);
    for(let y=0;y<size;y++){
      const t=(.973-(y+.5)/size)/.954;
      if(t<0||t>=1)continue;
      const center=.5+tilt*t+bow*sin(t*PI)+.007*sin(10*t+phase);
      const edge=pow(sin(PI*t),small?.73:narrow?.78:.87)*(1.13-.34*t);
      const breadth=(small?.47:kind==='bamboo'?.448:.478)*edge;
      for(const side of [-1,1]){
        let width=breadth*(.975+.043*sin(t*8+side*2+phase)+.021*sin(t*21+side+phase));
        if(oak)width*=.82+.17*sin(t*26+side*.82+phase)+.036*sin(t*66+side);
        if(teeth)width*=1-.032*((53*t+side*.12)%1);
        for(const [at,half,len,depth] of chips)if(side===half)width*=1-depth*(1-smooth(0,len,abs(t-at)));
        const mid=Math.floor(center*size),edgePx=width*size;
        for(let d=side<0?1:0;d<edgePx+2;d++){
          const x=mid+side*d;
          if(x<3||x>=size-3)continue;
          const u=d/size*2,a=d/Math.max(1,edgePx),j=hash(x,y,seed);
          const alpha=clamp(edgePx-d+.32+(j-.5)*(litter?3:1.6));
          if(!alpha)continue;
          const coarse=noise(x*7/size,t*8,seed+7)-.5;
          const patch=noise(x*21/size,t*27,seed+3)-.5;
          const fine=noise(x*81/size,t*86,seed+17)-.5;
          const warp=t+.006*patch+.002*fine+.012*sin(t*15+phase);
          const line=(warp-.119*u-.135*u*u+side*.029)*ribs;
          const ridge=narrow?u*(6+ribs)/(1.01-.68*pow(abs(2*t-1),1.65))+.17*patch:line;
          const vein=(1-smooth(.006,.058,stripe(ridge)))*(1-.55*a);
          const branch=1-smooth(.00,.095,stripe((warp+.044*u+fine*.009)*39+ridge*.56));
          const fold=cos(ridge*6.283+.25*patch),rib=1-smooth(0,.007+.017*(1-t),u);
          const shade=side*(7+8*sin(t*6+phase))+4*fold+7*sin(5*u+phase);
          const glint=Math.max(0,1-abs(u-.39+.12*sin(t*9+phase)+.06*fold+.14*patch)*3.4);
          const shine=gloss*glint*glint*(12+43*smooth(-.04,.34,coarse+.22*fold+.24*fine));
          const spot=.74*coarse+.48*patch+.28*fine+.18*(j-.5);
          const rim=smooth(.76,1.03,a+.14*patch);
          const tip=smooth(.78,1,t+coarse*.14);
          const tint=kind==='bud'?smooth(.43,.97,t+.28*coarse):kind==='bronze'?t*.7:0;
          const yellow=clamp((litter?.21:.13)*(rim+tip)+tint+(small?.14:.52)*smooth(.31,.56,spot+.14*rim)
            +(narrow?.34*tip+.19*rim:0));
          const scar=smooth(.34,.57,-spot+.15*rim+(litter?.22:small?-.20:-.08));
          const freckle=smooth(.87,.99,j)*smooth(.14,.28,-fine+.35*patch);
          const detail=(litter?42:16)*coarse+13*patch+11*fine+(litter?34:12)*(j-.5)+shade+shine
            +(litter?-38:25)*vein+branch*6+(litter?-54:70)*rib-(litter?69:48)*scar-31*freckle;
          const curl=oak?rim*(.5+.5*sin(26*t+side*2+phase)):0;
          const i=4*(y*size+x);
          pixels[i]=base[0]+detail+yellow*(kind==='bud'?47:78)+43*curl;
          pixels[i+1]=base[1]+detail*.89+yellow*(kind==='bud'?-21:12)-13*scar+21*curl;
          pixels[i+2]=base[2]+detail*.93-yellow*9-rib*13+12*curl;
          pixels[i+3]=255*alpha;
          h[i]=126+33*side*u-37*a*a+27*rib*(1-.47*t)+7*vein+5*fold+8*patch+4*fine+24*curl;
          h[i+3]=pixels[i+3];
        }
      }
    }
    ctx.putImageData(im,0,0);
    ctx.canvas.relief.putImageData(relief,0,0);
    ctx.fillStyle=litter?'#6c4521':'#8b8b3d';
    ctx.fillRect(.49*size,.952*size,.026*size,.039*size);
    return ctx.canvas;
  }

  function stalk(ctx,x,y,ex,ey,w,color){
    ctx.strokeStyle=color;ctx.lineWidth=w;ctx.lineCap='round';
    ctx.beginPath();ctx.moveTo(x,y);ctx.lineTo(ex,ey);ctx.stroke();
  }
  // Each frond has its own arch. Small serrated pinnae split along the secondary ribs.
  function fern(ctx,seed,index){
    const r=random(index,seed),count=16+index;
    const axis=t=>126+(index?24:8)*t*t+3*sin(5*t);
    for(let k=0;k<count;k++)for(const side of [-1,1]){
      const t=(k+.6+(side>0?.28:0))/count,x=axis(t),y=243-232*t;
      const span=(119-87*t-29*t*t)*(.87+.14*r());
      const lift=Math.min(y-7,9+18*r()+10*t);
      const w=(10-6*t)*(.79+.36*r());
      const light=Math.floor(16*r())-8;
      ctx.fillStyle='rgb('+(101+light)+','+(120+light)+','+(38+light)+')';
      ctx.beginPath();
      for(const half of [-1,1])for(let j=0;j<=38;j++){
        const u=half<0?j/38:1-j/38;
        const breadth=w*(1-u**1.35)*(.45+.55*sin(PI*(.34+.60*u)))*(j%2?.38:1.42);
        ctx.lineTo(x+side*(span*u+half*2.4),y-lift*u*u+half*breadth+2*sin(7*u+index)+r());
      }
      ctx.fill();
      stalk(ctx,x,y,x+side*span,y-lift,.62,'#849035');
    }
    for(let i=0;i<24;i++)stalk(ctx,axis(i/24),249-i*10,axis((i+1)/24),239-i*10,3.1-.1*i,'#887331');
    const im=ctx.getImageData(0,0,256,256),p=im.data,h=ctx.createImageData(256,256);
    for(let i=0;i<p.length;i+=4)if(p[i+3]){
      const x=(i/4)%256,y=(i/1024)|0,dx=abs(x-axis((249-y)/240));
      h.data[i]=118+19*cos((y+.002*dx*dx)*count*.027)+25*(1-smooth(.4,2.5,dx));
      h.data[i+3]=p[i+3];
      const d=(r()-.5)*34+10*sin(i*.043);
      p[i]+=d;p[i+1]+=d;p[i+2]+=d*.67;
    }
    ctx.putImageData(im,0,0);
    ctx.canvas.relief.putImageData(h,0,0);
  }

  function twig(ctx,seed,index){
    const r=random(index,seed),fresh=index===1;
    const base=[[62,87,21],[117,141,36],[73,91,52],[86,112,39]][index];
    const leaves=Array.from({length:7},(_,k)=>blade(seed+61*k+index,base.map(v=>v+(k-3)*3),fresh&&k<3?'bud':'leaf',72));
    const wood=fresh?'#976035':'#665333';
    const tips=[];
    function limb(x,y,ex,ey,pairs,width){
      let px=x,py=y;
      const angle=Math.atan2(ex-x,y-ey);
      for(let j=1;j<=pairs;j++){
        const t=j/pairs,nx=mix(x,ex,t)+sin(t*PI)*(index-1.6)*4,ny=mix(y,ey,t);
        stalk(ctx,px,py,nx,ny,width*(1-.61*t),wood);
        for(const side of [-1,1]){
          const a=angle+side*(.51+.78*r()),len=[55,43,48,42][index]*(.74+.41*r());
          const xx=nx+side*2,yy=ny+(side===1?3:-3);
          stalk(ctx,nx,ny,xx,yy,1.2,wood);
          tips.push([xx,yy,a,len]);
        }
        px=nx;py=ny;
      }
      tips.push([ex,ey,angle+.23*r()-.12,51]);
    }
    const x=121+12*r();
    limb(x,249,126+21*r()-8,53,6,5.2);
    for(const side of [-1,1]){
      limb(x,210+side*5,128+side*(70+8*r()),137+side*9+24*r(),3,3.5);
      limb(x,152+side*10,128+side*(58+15*r()),60+side*9+22*r(),3,2.8);
    }
    for(const [x,y,a,length] of tips){
      const len=Math.min(length,(sin(a)>0?251-x:x-5)/Math.max(.01,abs(sin(a))),y/Math.max(.01,cos(a)));
      const w=len*[.67,.55,.41,.57][index]*(.78+.24*r());
      const maps=[ctx,ctx.canvas.relief];
      for(const m of maps){m.save();m.translate(x,y);m.rotate(a);}
      stamp(ctx,leaves[Math.floor(r()*leaves.length)],-w/2,-len,w,len+1);
      for(const m of maps)m.restore();
    }
  }

  Gorge.growLeaves=function(seed){
    const crown=sheet(1024),surface=sheet(1024),litter=sheet();
    const tiles=[
      [crown,512,[[63,86,38,'leaf'],[58,77,36,'toothed'],[94,101,33,'bronze'],[137,151,99,'back']]],
      [surface,0,[null,[92,109,34,'reed'],[48,67,24,'toothed'],[91,116,53,'bamboo']]],
      [surface,512,[null,[91,122,38,'reed'],[68,95,28,'toothed'],[99,125,32,'bamboo']]],
      [litter,0,[[156,101,36,'dry'],[112,65,40,'oak'],[93,65,49,'russet'],[160,132,65,'straw']]]
    ];
    for(let i=0;i<4;i++){
      const tile=sheet(256,256);
      twig(tile,seed,i);stamp(crown,tile.canvas,i%2*256,(i>>1)*256);
    }
    for(const [j,[target,x,recipes]] of tiles.entries())for(const [k,recipe] of recipes.entries()){
      let image;
      if(recipe)image=blade(seed+331*j+29*k,recipe,recipe[3]);
      else{
        const tile=sheet(256,256);
        fern(tile,seed,j-1);image=tile.canvas;
      }
      stamp(target,image,x+k%2*256,(k>>1)*256);
    }
    // Stems have dedicated UVs outside the blade silhouette.
    surface.fillStyle='white';surface.fillRect(0,0,5,5);
    for(const ctx of [surface,crown,litter])normals(ctx.canvas);
    return {crown:crown.canvas,surface:surface.canvas,litter:litter.canvas};
  };
})();
