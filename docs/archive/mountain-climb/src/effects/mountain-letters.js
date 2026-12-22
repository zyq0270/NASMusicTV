(() => {
  'use strict';
  const verses={
    shelf:[['山不催人赶路','水自有它的方向'],['水声绕过木桥','又去叩下一块石头'],['把脚步放轻些','听雨从叶尖落下']],
    bambooWalk:[['风从竹林深处来','到你身边就轻了'],['竹影扫过石阶','没惊动一粒尘']],
    giants:[['两块石头中间','恰好留下一条路'],['山石坐了很久','等一场雨来写字']],
    tarn:[['潭里藏着一片天','叶子轻轻落上去'],['水静下来的时候','山也低头看它']],
    vista:[['云在山腰歇脚','你也可以'],['再往远处看一眼','山的后面还是山']],
    portal:[['穿过这道石门','风换了一个声音'],['山门从不关上','清风来去自如']],
    cliffStairs:[['一步只看一阶','回首已在云间'],['瀑布一跃而下','我一步一步上山']],
    rain:[['有一滴雨','在叶尖多坐了一会'],['山路被雨洗过','石头也有了倒影']],
    fog:[['雾把远山收起','只留眼前这一程'],['山藏在云里','路还在脚下']]
  };
  // Both the wood texture and the close-up lettering use the same artwork and coordinates.
  const inscriptions=[
    {id:'column/山中有信',x:109,y:38,scale:.398,stroke:6},
    {id:'line/山',x:141,y:466,scale:.145,stroke:8}
  ];
  function plaqueMap(T){
    const canvas=document.createElement('canvas');
    canvas.width=320;canvas.height=544;
    const g=canvas.getContext('2d'),rand=Gorge.random(170,819);
    const wood=g.createLinearGradient(0,0,315,45);
    for(const [t,c] of [[0,'#4a321f'],[.07,'#775035'],[.38,'#956a46'],[.76,'#805936'],[1,'#453322']])wood.addColorStop(t,c);
    g.fillStyle=wood;g.fillRect(0,0,320,544);
    for(let i=0;i<550;i++){
      const x=rand()*320,y=rand()*600-170;
      g.beginPath();g.moveTo(x,y);
      g.bezierCurveTo(x-4,y+60,x+6,y+90,x-1,y+90+rand()*360);
      g.lineWidth=.4+rand()*3;g.strokeStyle=i%3?'#49261227':'#f4bc7629';g.stroke();
    }
    const shade=g.createLinearGradient(0,0,0,544);
    for(const [v,c] of [[0,'#210f06bd'],[.15,'#30170022'],[.72,'#321f0700'],[1,'#250e0390']])shade.addColorStop(v,c);
    g.fillStyle=shade;g.fillRect(0,0,320,544);
    g.strokeStyle='#432b1c';g.lineWidth=6;g.strokeRect(9,9,302,526);
    g.lineWidth=1.8;g.strokeStyle='#f1c782';g.strokeRect(17,17,286,510);
    g.fillStyle='#9a3323';g.fillRect(134,459,52,51);
    for(const {id,x,y,scale,stroke} of inscriptions){
      const path=new Path2D(TrailLettering[id][2]);
      g.save();g.translate(x,y);g.scale(scale,scale);
      g.lineJoin='round';g.lineWidth=stroke+10;g.strokeStyle='#4d2b1b';g.stroke(path);
      g.lineWidth=stroke;g.fillStyle=g.strokeStyle='#ffe8af';g.fill(path);g.stroke(path);g.restore();
    }
    for(const x of [74,246]){
      g.beginPath();g.arc(x,37,10,0,Math.PI*2);g.fillStyle='#392217';g.fill();
    }
    const map=new T.CanvasTexture(canvas);map.colorSpace=T.SRGBColorSpace;map.anisotropy=4;
    return map;
  }
  function closeLettering(ctx,plank){
    const {T,camera,world}=ctx;
    const ink=document.createElementNS('http://www.w3.org/2000/svg','svg');
    ink.setAttribute('viewBox','0 0 320 544');
    ink.setAttribute('aria-hidden','true');
    ink.style.cssText='position:absolute;left:0;top:0;width:320px;height:544px;transform-origin:0 0;pointer-events:none;display:none';
    ink.innerHTML=inscriptions.map(({id,x,y,scale,stroke})=>
      `<path transform="translate(${x} ${y}) scale(${scale})" fill="#ffebbc" stroke="#ffebbc" stroke-width="${stroke}" stroke-linejoin="round" d="${TrailLettering[id][2]}"/>`
    ).join('');
    const overlay=document.querySelector('#stage .first-person-overlay');
    overlay.before(ink);
    const projected=new T.Matrix4(),face=new T.Matrix4(),viewport=new T.Matrix4();
    const eye=new T.Vector3(),probe=new T.Vector3(),bounds=new T.Box3(),size=new T.Vector3(.14,.54,.14);
    const lastEye=new T.Vector3(Infinity,0,0),lastSign=new T.Vector3();
    let visible=false;
    // Reuse the terrain's spatial index. When an obstruction is close to the
    // sight line, leave just the depth-tested ink on the physical plaque.
    function clear(centre,d){
      if(lastEye.distanceToSquared(camera.position)<.0064&&lastSign.distanceToSquared(centre)<.0036)return visible;
      lastEye.copy(camera.position);lastSign.copy(centre);
      visible=false;
      const dx=centre.x-lastEye.x,dz=centre.z-lastEye.z;
      for(const chunk of world.active.values()){
        if(Math.abs((chunk.i+.5)*world.route.length-world.station)>world.route.length*.5+d)continue;
        for(const b of chunk.blocks){
          const f=((b.x-lastEye.x)*dx+(b.z-lastEye.z)*dz)/Math.max(.001,dx*dx+dz*dz);
          if(f>0&&f<1&&(b.x-lastEye.x-f*dx)**2+(b.z-lastEye.z-f*dz)**2<(b.r+.065)**2)return false;
        }
        for(let i=.18;i<d-.13;i+=.16){
          probe.copy(camera.position).lerp(centre,i/d);
          bounds.setFromCenterAndSize(probe,size);
          if(chunk.rocks(bounds))return false;
        }
      }
      visible=true;return true;
    }
    function show(centre){
      const d=camera.position.distanceTo(centre);
      if(d<.52||d>7.1)return false;
      plank.worldToLocal(eye.copy(camera.position));
      if(Math.abs(eye.z)/d<.45||!clear(centre,d))return false;
      const side=Math.sign(eye.z),w=TrailScreen.width/2,h=TrailScreen.height/2;
      // Match BoxGeometry's mirrored back-face UVs, then map clip coordinates
      // to the logical viewport. The enclosing stage handles phone rotation.
      face.set(side*.415/320,0,0,-side*.2075, 0,-.705/544,0,.3525, 0,0,1,side*.028, 0,0,0,1);
      viewport.set(w,0,0,w, 0,-h,0,h, 0,0,1,0, 0,0,0,1);
      projected.copy(viewport).multiply(camera.projectionMatrix).multiply(camera.matrixWorldInverse)
        .multiply(plank.matrixWorld).multiply(face);
      const m=projected.elements;
      m[2]=m[6]=m[14]=0;m[10]=1;
      ink.style.transform='matrix3d('+m.join(',')+')';
      ink.style.opacity=String(.94*(1-Gorge.smooth(5.6,7.1,d)));
      return true;
    }
    return {update(centre){
      const display=centre&&show(centre)?'block':'none';
      if(ink.style.display!==display)ink.style.display=display;
    },dispose(){ink.remove();}};
  }
  function makeSign(T,materials){
    const frame=new T.Group(),hanger=new T.Group(),map=plaqueMap(T);
    const thread=new T.MeshStandardMaterial({vertexColors:true,roughness:.76});
    const paint=new T.MeshStandardMaterial({map,emissiveMap:map,emissive:0x777777,
      roughness:.72,bumpMap:materials.rail.bumpMap,bumpScale:.24});
    const plank=new T.Mesh(new T.BoxGeometry(.415,.705,.056),paint);
    const post=Gorge.buffer(),silk=Gorge.buffer(),fittings=Gorge.buffer();
    const bark=[.78,.7,.56],end=[.93,.84,.7],red=[.37,.033,.02],brass=[.47,.26,.085];
    const dark=[.083,.065,.042];
    function rod(buf,pts,r,color){
      Gorge.tube(buf,pts.map(a=>new T.Vector3(...a)),pts.map(()=>r),9,color,true);
    }
    rod(post,[[0,-1.25,0],[.012,.73,-.012],[0,1.96,0]],.08,bark);
    rod(post,[[-.15,1.81,0],[.70,1.81,0]],.054,end);
    rod(post,[[0,1.47,0],[.29,1.79,0]],.036,bark);
    rod(fittings,[[0,1.901,0],[0,1.958,0]],.084,dark);
    rod(fittings,[[0,1.942,0],[0,1.953,0]],.086,brass);
    for(const x of [-.12,.656])rod(fittings,[[x,1.81,0],[x+.028,1.81,0]],.058,dark);
    for(let j=0;j<5;j++)rod(fittings,[[.002,1.646+j*.017,-.003],[.002,1.661+j*.017,-.003]],.084,j===1?brass:red);
    rod(fittings,[[0,.084,0],[0,.22,0]],.093,dark);
    rod(fittings,[[0,.205,0],[0,.216,0]],.095,brass);
    for(const x of [-.112,.112]){
      rod(silk,[[x,-.245,-.031],[x,-.025,-.065],[x,.045,-.049],[x,.066,0],
        [x,.045,.049],[x,-.025,.065],[x,-.245,.031]],.011,red);
    }
    rod(silk,[[0,-.892,0],[0,-.993,0]],.009,red);
    rod(silk,[[0,-.963,0],[0,-.996,0]],.022,brass);
    for(let n=-2;n<=2;n++)rod(silk,[[0,-.994,0],[n*.014,-1.14+.006*Math.abs(n),0]],.008,red);
    const pole=new T.Mesh(Gorge.finish(T,post),materials.rail),cords=new T.Mesh(Gorge.finish(T,silk),thread);
    const bands=new T.Mesh(Gorge.finish(T,fittings),thread);
    const base=new T.Mesh(Gorge.stone(T,2,true),materials.stone);
    base.scale.set(.28,.48,.275);base.rotation.y=.4;
    for(const mesh of [pole,plank,base,cords,bands])mesh.receiveShadow=true;
    plank.name='山中有信 · 木牌';plank.position.y=-.54;
    hanger.position.y=1.81;hanger.add(cords,plank);
    frame.name='山中有信';frame.add(pole,hanger,base,bands);
    return {frame,hanger,plank,base,dispose(){
      frame.removeFromParent();map.dispose();paint.dispose();thread.dispose();
      for(const mesh of [pole,plank,cords,base,bands])mesh.geometry.dispose();
    }};
  }
  TrailNature.mountainLetters=function(ctx,root,book){
    const {T,world,camera,weather}=ctx,{route}=world;
    const sign=makeSign(T,world.signMaterials),{frame,hanger,plank}=sign;
    const ink=closeLettering(ctx,plank);
    root.add(frame);
    const centre=new T.Vector3(),screen=new T.Vector3(),guide={point:new T.Vector3()};
    let index=null,station=0,near=null,side=1,letter,lastRead=null;
    function place(sec){
      const r=Gorge.random(sec.i,route.seed^5347);
      // The post lives beyond the walkable paving, on the uphill side of the trail.
      side=-sec.left;
      const chunk=world.active.get(sec.i);
      const start=sec.i*route.length;
      const target=sec.i===0?9.5:sec.key==='portal'||sec.key==='giants'?4.3:7+10*r();
      let best=-Infinity,spot;
      for(const step of [0,1,-1,2,-2,3,-3]){
        const p=route.sample(start+target+step),d=side*(p.width+.56);
        const q=route.at(p,d);
        const crowd=chunk.blocks.some(b=>(q.x-b.x)**2+(q.z-b.z)**2<(b.r+.26)**2);
        const score=-(crowd?5:0)-Math.abs(world.profile.heightAt(p,d)-p.y)-Math.abs(step)*.14;
        if(score>best){spot={p,q};best=score;}
      }
      const {p,q}=spot;
      station=p.s;index=sec.i;
      frame.position.set(q.x,p.y,q.z);
      const ground=world.walkHeight(q.x,q.z)-p.y;
      sign.base.position.y=ground-.03;
      frame.rotation.y=-p.yaw-side*.38+(side===1?Math.PI:0);
      hanger.position.x=.42;
      letter=null;
    }
    function update(t){
      // At most one sign is in reading range. Reuse its meshes for the next stop.
      const i=Math.floor(world.station/route.length);
      let next=null,gap=Infinity;
      for(let n=Math.max(0,i-1);n<=i+1;n++){
        const sec=route.segment(n);
        if(!verses[sec.key]||!world.active.has(n))continue;
        const d=Math.abs((n+.45)*route.length-world.station);
        if(d<gap){next=sec;gap=d;}
      }
      near=null;
      if(!next||gap>27){frame.visible=false;return;}
      if(next.i!==index)place(next);
      frame.visible=Math.abs(station-world.station)<23;
      if(!frame.visible)return;
      hanger.rotation.z=.034*Math.sin(1.47*t+index)*weather.wind;
      hanger.rotation.y=.066*Math.sin(.94*t+index);
      if(Math.abs(station-world.station)>8)return;
      plank.getWorldPosition(centre);
      screen.copy(centre).project(camera);
      if(centre.distanceTo(camera.position)<7.1&&Math.abs(screen.x)<.96&&Math.abs(screen.y)<.94&&screen.z>0&&screen.z<1){
        guide.index=index;
        guide.point.set(.169,.28,.046).applyMatrix4(plank.matrixWorld);
        guide.point.addScaledVector(ctx.up,.015).lerp(camera.position,.025);
        near=guide;
      }
    }
    function read(point){
      if(near===null)return false;
      const d=Math.max(.4,centre.distanceTo(camera.position)),scale=camera.projectionMatrix.elements[5]/d;
      const extra=36/Math.max(240,TrailScreen.height);
      if(Math.abs(point.x-screen.x)*camera.aspect>.27*scale+extra||Math.abs(point.y-screen.y)>.43*scale+extra)return false;
      if(!letter){
        const key=weather.rain>.55?'rain':weather.mist>1.5?'fog':route.segment(index).key;
        const list=verses[key];
        let n=Math.floor(Gorge.hash(index,574,route.seed)*list.length);
        if(list[n]===lastRead)n=(n+1)%list.length;
        letter=lastRead=list[n];
      }
      book.read(letter,screen.x>0);
      return true;
    }
    return {update(t){update(t);ink.update(near&&centre);},read,near:()=>near,dispose(){ink.dispose();sign.dispose();}};
  };
})();
