(() => {
  const {hash,mix,clamp,smooth}=Gorge;
  Gorge.materialTextureLayers = new WeakMap();
  function prepareTexture(T,im){
    im.wrapS=im.wrapT=T.RepeatWrapping;im.generateMipmaps=true;
    im.minFilter=T.LinearMipmapLinearFilter;im.magFilter=T.LinearFilter;im.anisotropy=8;im.needsUpdate=true;
  }
  function material(T,kind,seed,rockDetail){
    const size=512, colorOnly=kind==='moss',bark=kind==='bark';
    const h=colorOnly ? null : new Float32Array(size*size);
    const colorSize=rockDetail||bark?1024:size, ratio=colorSize/size;
    const barkHeight=bark?new Uint8Array(colorSize*colorSize*4):null;
    const canvas=document.createElement('canvas');canvas.width=canvas.height=colorSize;
    const ctx=canvas.getContext('2d'), pixel=ctx.createImageData(colorSize,colorSize);
    const roughness=colorOnly ? null : new Float32Array(size*size);
    const rockGrain=rockDetail&&Gorge.createRockGrain(seed);
    const frequencies=[3,7,17,39,89,181];
    if(bark)frequencies.push(397);
    const layers=frequencies.map((n,k)=>({n,v:Float32Array.from({length:n*n},(_,i)=>hash(i,k,seed))}));
    function field(k,u,v,rows=layers[k].n){const {n,v:arr}=layers[k];
      const fx=(u-Math.floor(u))*n,fy=(v-Math.floor(v))*rows,x=fx|0,y=fy|0;
      const tx=smooth(0,1,fx-x),ty=smooth(0,1,fy-y),x1=(x+1)%n,y1=(y+1)%rows;
      return mix(mix(arr[y*n+x],arr[y*n+x1],tx),mix(arr[y1*n+x],arr[y1*n+x1],tx),ty);}
    for(let y=0;y<colorSize;y++)for(let x=0;x<colorSize;x++){
      const i=y*colorSize+x,u=x/colorSize,v=y/colorSize,c=field(0,u,v),n=field(1,u+.09*c,v),m=field(2,u,v),f=field(3,u,v),g=field(4,u,v),j=hash(x,y,seed+71);
      const seam=Math.exp(-Math.abs(Math.sin(Math.PI*(5*u+9*v+1.2*n+.16*m)))*24);
      const grit=.32*f+.36*g+.32*j, lichen=smooth(.53,.63,.34*n+.31*m+.19*f+.16*g);
      let value, rgb,relief,r;
      if(bark){
        // Warp the grain at several scales. Vertical fissures break into plates and fine fibres.
        const w=u+.049*c+.012*m+.0037*f+.0016*g;
        const plate=field(3,w,v,8),grain=field(4,w+.004*plate,v,21);
        const fibre=field(5,w+.003*grain,v,47),speck=field(6,w,v,139);
        const groove=1-smooth(.045,.29,Math.abs(plate-.49)*1.8+.13*grain+.059*speck);
        const fissure=1-smooth(.13,.36,.68*grain+.22*fibre+.10*g);
        const flake=smooth(.48,.73,.43*fibre+.28*speck+.29*g);
        const patina=smooth(.51,.73,.34*n+.29*m+.21*f+.16*speck);
        value=58+23*n+15*plate+17*grain+13*fibre+15*(speck-.5)+12*(j-.5)
          +14*flake-36*groove-26*fissure;
        rgb=[value*(1.075-.12*patina),value*(.94+.095*patina),value*(.79+.09*patina)];
        relief=.23+.18*plate+.22*grain+.115*fibre+.085*speck+.088*flake-.28*groove-.20*fissure;
        r=.74+.10*groove+.09*patina-.08*flake;
        barkHeight.fill(Math.round(255*clamp(relief)),4*i,4*i+3);
        barkHeight[4*i+3]=255;
      }else if(kind==='soil'){
        value=35+34*n+20*f+20*j;
        rgb=[value*1.04,value*.86,value*.62];relief=.47*f+.29*g+.23*j;r=.8;
      }else if(kind==='moss'){
        const cushion=smooth(.26,.74,.38*n+.36*m+.19*f+.07*g);
        const tuft=smooth(.33,.71,.29*m+.39*f+.32*g);
        value=54+38*cushion+24*tuft+17*g+29*j;
        rgb=[value*(.78+.08*c),value*.91,value*(.59+.055*n)];
      }else{
        value=(kind==='slab'?62:52)+39*c+29*m+44*grit-16*seam;
        const ochre=smooth(.42,.76,n)*(.4+.6*f);
        rgb=[value*(1+.12*ochre),value*(.99-.035*ochre),value*(.90-.12*ochre)];
        const patina=lichen*(kind==='slab'?.28:.53);
        rgb=rgb.map((q,k)=>mix(q,[105,111,85][k]+36*(g-.5),patina));
        relief=.30*n+.21*m+.25*g+.16*j+.09*f-.13*seam;r=(kind==='slab'?.37:.63)+.17*grit+.12*lichen;
        if(rockGrain){
          const grain=rockGrain(rgb,u,v,n,m,f,g);
          relief+=grain.relief;r+=grain.roughness;
        }
      }
      if(!colorOnly){
        const aux=Math.floor(y/ratio)*size+Math.floor(x/ratio);
        h[aux]+=relief/(ratio*ratio);
        roughness[aux]+=clamp(r)/(ratio*ratio);
      }
      for(let k=0;k<3;k++)pixel.data[i*4+k]=rgb[k];
      pixel.data[i*4+3]=255;
    }
    ctx.putImageData(pixel,0,0);
    if(colorOnly){
      const map=new T.CanvasTexture(canvas);
      map.colorSpace=T.SRGBColorSpace;prepareTexture(T,map);
      return new T.MeshStandardMaterial({map,roughness:.91});
    }
    if(kind==='soil'){
      const r=Gorge.random(19,seed);
      for(let i=0;i<1250;i++){
        const x=r()*size,y=r()*size,len=1.7+r()**1.4*8.,a=r()*6.283,shade=37+Math.floor(r()*68);
        ctx.save();ctx.translate(x,y);ctx.rotate(a);
        ctx.fillStyle='rgb('+Math.round(shade*1.08)+','+Math.round(shade*.82)+','+Math.round(shade*.53)+')';
        ctx.beginPath();ctx.moveTo(-len,0);ctx.quadraticCurveTo(-len*.12,-len*.34,len,.25);ctx.quadraticCurveTo(0,len*.46,-len,0);ctx.fill();ctx.restore();
      }
    }
    const rough=new Uint8Array(size*size*4), nm=new Uint8Array(rough.length);
    const heightPixels=rockDetail?new Uint8Array(rough.length):null;
    const get=(x,y)=>h[(y&(size-1))*size+(x&(size-1))];
    for(let y=0;y<size;y++)for(let x=0;x<size;x++){
      const sx=get(x+1,y-1)+2*get(x+1,y)+get(x+1,y+1)-get(x-1,y-1)-2*get(x-1,y)-get(x-1,y+1);
      const sy=get(x-1,y+1)+2*get(x,y+1)+get(x+1,y+1)-get(x-1,y-1)-2*get(x,y-1)-get(x+1,y-1);
      const d=Math.hypot(sx,sy,1.15),i=(y*size+x)*4;
      nm.set([127.5-127.5*sx/d,127.5+127.5*sy/d,127.5+146.6/d,255],i);
      rough.fill(roughness[y*size+x]*255,i,i+3);rough[i+3]=255;
      if(heightPixels){
        heightPixels.fill(Math.round(255*clamp(h[y*size+x])),i,i+3);
        heightPixels[i+3]=255;
      }
    }
    const normal=new T.DataTexture(nm,size,size),rm=new T.DataTexture(rough,size,size);
    if(bark)normal.flipY=rm.flipY=true;
    const maps=[normal,rm];
    let base=canvas;
    if(rockDetail){
      // The bridge uses the 512-pixel base. Banks and boulders share the detailed version.
      base=document.createElement('canvas');base.width=base.height=size;
      base.getContext('2d').drawImage(canvas,0,0,size,size);
      rockDetail.map=new T.CanvasTexture(canvas);
      rockDetail.map.colorSpace=T.SRGBColorSpace;
      rockDetail.heightMap=new T.DataTexture(heightPixels,size,size);
      // Sample all auxiliary channels together on each of the three projection planes.
      const surface=nm.slice();
      for(let i=0;i<surface.length;i+=4){surface[i+2]=heightPixels[i];surface[i+3]=rough[i];}
      rockDetail.surface=new T.DataTexture(surface,size,size);
      rockDetail.surface.flipY=true;
      rockDetail.heightMap.flipY=normal.flipY=rm.flipY=true;
      maps.push(rockDetail.map,rockDetail.heightMap,rockDetail.surface);
    }
    const tex=new T.CanvasTexture(base);tex.colorSpace=T.SRGBColorSpace;maps.push(tex);
    for(const im of maps)prepareTexture(T,im);
    const mat=new T.MeshStandardMaterial({map:tex,normalMap:normal,roughnessMap:rm,roughness:.92,vertexColors:true});
    mat.normalScale.setScalar(bark?.54:kind==='slab'?.63:.9);
    if(bark){
      mat.bumpMap=new T.DataTexture(barkHeight,colorSize,colorSize);
      mat.bumpMap.flipY=true;
      prepareTexture(T,mat.bumpMap);
      mat.bumpScale=.85;
      // StandardMaterial otherwise ignores the height map when a normal map is present.
      mat.onBeforeCompile=shader=>{
        shader.fragmentShader=shader.fragmentShader.replace('#include <normal_fragment_maps>',`#include <normal_fragment_maps>
          #if defined(USE_NORMALMAP) && defined(USE_BUMPMAP)
            normal=perturbNormalArb(-vViewPosition,normal,dHdxy_fwd(),faceDirection);
          #endif`);
      };
    }
    return mat;
  }
  Gorge.makeMaterials=T=>{
    const rockDetail={};
    const materials=Object.fromEntries(['rock','slab','soil','moss','bark']
      .map((k,i)=>[k,material(T,k,7919+i*571,k==='rock'?rockDetail:null)]));
    materials.wetRock=Gorge.wetRock(materials,rockDetail);
    materials.canyon=Gorge.wetRock(materials,rockDetail,true);
    materials.bank=Gorge.bankMaterial(T,materials,rockDetail);
    materials.puddle=Gorge.puddleMaterial(T,materials.slab.map);
    materials.rope=Gorge.braidedRope(T,materials.slab.map);
    Gorge.rainFilm(materials.rock,materials.slab.map,'arch',.82,`
      // Seepage crosses the block joints, while the underside of the arch stays sheltered.
      vec2 streakUV = vec2(dot(rainP.xz, vec2(.62, .43)), rainP.y * .10);
      float streak = 1. - smoothstep(.09, .20, texture2D(map, streakUV).g);
      float pores = 1. - smoothstep(.07, .18, sampledDiffuseColor.g);
      float soaked = wetness * (.42 + .34 * streak + .24 * pores);
      diffuseColor.rgb *= mix(vec3(1.), vec3(.49, .54, .57), soaked);
      float film = soaked * (.22 + .78 * smoothstep(-.95, .28, rainUp));`);
    return Object.assign(materials,Gorge.bridgeWoodMaterials(T,materials.slab.map));
  };
})();
