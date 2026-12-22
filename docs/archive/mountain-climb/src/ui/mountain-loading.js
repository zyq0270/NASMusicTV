(() => {
  'use strict';
  // Fixed artwork doesn't depend on the fonts or vertical typesetting of a WebView.
  window.TrailInk=function(label,mode='line'){
    const data=window.TrailLettering?.[mode+'/'+label];
    if(!data)return label;
    const [w,h,path]=data,seal=mode==='seal';
    const size=seal?'width:100%;height:100%':'width:'+w/256+'em;height:'+h/256+'em';
    return '<svg class="trail-ink" role="img" viewBox="0 0 '+w+' '+h+'" style="'+size+';vertical-align:middle;overflow:visible" fill="currentColor"><title>'+label+'</title><path d="'+path+'" stroke="currentColor" stroke-width="'+(seal?6:1)+'" stroke-linejoin="round"/></svg>';
  };
  // Draw once per viewport, independently of Three.js and the route seed.
  function landscape(canvas){
    const ctx=canvas.getContext('2d');
    if(!ctx)return;
    const ratio=Math.min(2,devicePixelRatio||1,1920/Math.max(1,canvas.clientWidth,canvas.clientHeight));
    const w=Math.round(canvas.clientWidth*ratio),h=Math.round(canvas.clientHeight*ratio);
    if(!w||!h||(canvas.width===w&&canvas.height===h))return;
    canvas.width=w;canvas.height=h;
    let state=19783;
    const random=()=>((state=Math.imul(1664525,state)+1013904223>>>0)/4294967296);
    const size=Math.min(w,h);
    function wash(y1,y2,...colors){
      const fill=ctx.createLinearGradient(0,y1,0,y2);
      colors.forEach((c,i)=>fill.addColorStop(i/(colors.length-1),c));
      ctx.fillStyle=fill;
    }
    wash(0,h,'#b8cdc4','#eee9d4','#bfd1c2','#36584d');
    ctx.fillRect(0,0,w,h);
    const sunX=w*.69,sunY=h*.195;
    const glow=ctx.createRadialGradient(sunX,sunY,0,sunX,sunY,size*.38);
    glow.addColorStop(0,'#ffefc8cf');glow.addColorStop(1,'#ffefc800');
    ctx.fillStyle=glow;ctx.fillRect(0,0,w,h);
    ctx.fillStyle='#fffae5e0';ctx.beginPath();ctx.arc(sunX,sunY,size*.047,0,Math.PI*2);ctx.fill();

    function pine(x,y,height){
      const lean=(random()-.5)*height*.12;
      ctx.beginPath();
      for(const side of [-1,1]){
        ctx.moveTo(x+lean,y-height);
        for(let i=0;i<9;i++){
          const t=i/10+.08;
          const cx=x+lean*(1-t),cy=y-height*(1-t);
          ctx.lineTo(cx+side*height*(.008+.038*t),cy-height*.052);
          ctx.lineTo(cx+side*height*(.035+t*(.06+random()*.15)),cy+height*.054);
          ctx.lineTo(cx+side*height*(.014+.066*t),cy+height*.025);
        }
        ctx.lineTo(x+side*height*.014,y+height*.045);
        ctx.lineTo(x-side*height*.006,y+height*.045);
        ctx.closePath();
      }
      ctx.fill();
    }
    // The centre of each successive ridge drops away into the mist.
    const layers=[
      [.42,-.12,.016,'#92ada169'],[.48,.16,.024,'#78978c85'],
      [.55,-.22,.033,'#618578ae'],[.645,.29,.056,'#40685ee6'],
      [.745,-.34,.087,'#284f46'],[.84,.30,.137,'#153b34']
    ];
    layers.forEach(([base,slope,tree,color],i)=>{
      const seed=i*15.1+1.8;
      const ridge=x=>{
        const t=x/w,angle=x/size;
        return h*(base+(t-.5)*slope+.087*Math.sin(Math.PI*t))+
          size*(.044*Math.sin(angle*7+seed)+.026*Math.cos(angle*17-seed)+
          .011*Math.sin(angle*46+seed)+.004*Math.sin(angle*101-seed));
      };
      ctx.fillStyle=color;ctx.beginPath();ctx.moveTo(0,h);
      for(let x=0;x<=w;x+=2)ctx.lineTo(x,ridge(x)+random()*size*.006);
      ctx.lineTo(w,ridge(w));ctx.lineTo(w,h);ctx.fill();
      for(let x=0;x<w;x+=1+random()*tree*size*.15){
        pine(x,ridge(x)+size*.007,tree*size*(.28+random()*.89));
      }
      if(i<layers.length-1){
        const y=base*h;
        wash(y-.08*h,y+.19*h,'#e9ebda00','#e3ecdc96','#d4e2d700');
        ctx.fillRect(0,y-.08*h,w,.27*h);
      }
    });
    // Small ink strokes above the pass.
    ctx.strokeStyle='#2a4c44b0';ctx.lineWidth=Math.max(1,size*.002);ctx.lineCap='round';
    for(const [u,v,s] of [[.27,.24,.016],[.31,.219,.011],[.245,.21,.008]]){
      const x=w*u,y=h*v,r=size*s;
      ctx.beginPath();ctx.moveTo(x-r,y-r*.22);
      ctx.quadraticCurveTo(x-r*.33,y-r*.32,x,y+r*.17);
      ctx.quadraticCurveTo(x+r*.35,y-r*.42,x+r,y-r*.52);ctx.stroke();
    }
  }

  window.createMountainLoading=function(root){
    const stages=[
      {id:'scripts',label:'准备山路',start:0,weight:15},
      {id:'scene',label:'生成山林',start:15,weight:65},
      {id:'light',label:'铺开天光',start:80,weight:20}
    ];
    const loader=GenericLoading.create(root,{stages,title:document.title});
    if(window.TrailScreen?.touch&&window.TrailLettering?.['line/'+document.title]){
      const heading=root.querySelector('.generic-loading__status');
      heading.classList.add('ink-heading');
      heading.innerHTML=TrailInk(document.title)+'<i>'+TrailInk('山行','column')+'</i>';
    }
    const canvas=document.createElement('canvas');
    canvas.setAttribute('aria-hidden','true');
    root.prepend(canvas);
    const footer=document.createElement('div');
    footer.className='mountain-progress';
    footer.innerHTML='<div><span></span><output></output></div><progress max="100" value="0" aria-label="山路加载进度"></progress>';
    root.append(footer);
    const label=footer.querySelector('span'),number=footer.querySelector('output'),bar=footer.querySelector('progress');
    const observer=new ResizeObserver(()=>landscape(canvas));
    observer.observe(root);
    landscape(canvas);
    function update(id,count,total=1){
      loader.update(id,count,total);
      const stage=stages.find(s=>s.id===id);
      const value=Math.floor(stage.start+stage.weight*Math.min(1,Math.max(0,count/total)));
      label.textContent=stage.label;
      number.value=value+'%';
      bar.value=value;
    }
    update('scripts',0);
    return {update,finish(){
      update('light',1);
      observer.disconnect();
      const close=()=>{loader.finish();canvas.width=canvas.height=0;};
      if(matchMedia('(prefers-reduced-motion: reduce)').matches){close();return;}
      root.classList.add('mountain-ready');
      setTimeout(close,480);
    },fail(error){
      observer.disconnect();
      root.classList.add('mountain-error');
      footer.hidden=true;
      loader.fail(error);
    }};
  };
})();
