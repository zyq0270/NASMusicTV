(() => {
  function waterMaterial(T){
    const material=new T.ShaderMaterial({name:'溪水',side:T.DoubleSide,fog:true,uniforms:{
      ...T.UniformsUtils.clone(T.UniformsLib.fog),
      waterTint:{value:new T.Color(0xffffff)},
      rippleSlopes:{value:Gorge.rippleSlopes(T)},
      localTime:{value:0},sceneColor:{value:null},sceneDepth:{value:null},hasCapture:{value:0},
      capturePV:{value:new T.Matrix4()},captureEye:{value:new T.Vector3()},
      nearFar:{value:new T.Vector2(.10,170)},eye:{value:new T.Vector3()}
    },vertexShader:`
      #include <fog_pars_vertex>
      attribute vec4 streamData; attribute float caveShade; varying vec3 P,F,flowCoord; varying float reachType,shelter;
      void main(){P=(modelMatrix*vec4(position,1.)).xyz;F=streamData.xyz;reachType=streamData.w;
        flowCoord=vec3(uv,F.z);shelter=caveShade;
        vec4 mvPosition=modelViewMatrix*vec4(position,1.);
        gl_Position=projectionMatrix*mvPosition;
        #include <fog_vertex>
      }`,
    fragmentShader:Gorge.streamSurfaceFragment});
    material.userData.curtain=Gorge.curtainMaterial(T,material.uniforms);
    material.userData.spray=Gorge.sprayMaterial(T,material.uniforms.localTime);
    return material;
  }
  function* stream(T,route,profile,sec,material,stone,channelBed){
    const stages=channelBed.stages||[channelBed];
    let bed=stages[0];
    if(!material){
      if(bed.quiet)return null;
      const rock=Gorge.fallSill(T,bed,stone);
      for(const stage of stages.slice(1))rock.add(Gorge.fallSill(T,stage,stone));
      return rock;
    }
    const b=Gorge.buffer(),flow=[],shade=[];
    // Tight world-space boxes along each bend, overlapping by one row at every join.
    const bounds=[],point=new T.Vector3();
    let boxStart=0;
    const regular=Array.from({length:49},(_,k)=>k/48);
    function row(columns,upper,station){
      const first=b.pos.length/3;
      // For a regular section all 49 vertices share one spline sample.
      const shared=bed.quiet?route.sample(station(bed.crest(0))):null;
      const fall=sec.sideFall;
      let lane,lip,basin;
      if(fall){
        const x=shared.s-fall.station;
        lane=1-Gorge.smooth(.31,.53,Math.abs(x)/fall.width);
        lip=Gorge.fallLip(fall,3,x)-.055;
        basin=.42*(1-Gorge.smooth(2.3,4.7,Math.abs(x)));
      }
      for(const u of columns){
        const c=bed.crest(u),p=shared||route.sample(station(c)),s=p.s;
        const h=shared?p.wetY:bed.surface(s,u,upper);
        const channel=(2*u-1)*(p.waterWidth+.65);
        const q=route.at(p,p.creek+channel);
        Gorge.vertex(b,[q.x,h,q.z],[channel,s],[1,1,1]);
        shade.push(p.cavern);
        let depth=h-profile.heightAt(p,p.creek+channel);
        if(upper&&bed.stage)depth=Math.min(depth,Math.max(.025,bed.head(u))+.13*(s-c)+.105*(s-c)**2);
        if(fall){
          flow.push(Math.max(0,depth),lane,(p.creek+channel)*fall.side-lip,basin);
        }else{
          flow.push(Math.max(0,depth),upper?0:bed.lane(u),s-c+bed.reach(u),
            p.tarn-p.shoal-.52*p.ford);
        }
      }
      return first;
    }
    function* strip(columns,upper,rows,station){
      let first;
      for(let j=0;j<=rows;j++){
        if(j%10===0)yield;
        const base=row(columns,upper,c=>station(c,j/rows));
        if((j && j%10===0) || j===rows){
          const box=new T.Box3();
          for(let i=boxStart;i<b.pos.length;i+=3)box.expandByPoint(point.fromArray(b.pos,i));
          bounds.push(box);
          boxStart=base*3;
        }
        if(j===0)first=base;
        else for(let k=1;k<columns.length;k++){
          const i=base+k;
          Gorge.quad(b,i-columns.length-1,i-columns.length,i,i-1);
        }
      }
      return first;
    }
    function* waterfall(start,end){
      yield* strip(regular,false,stages.length>1?26:60,(c,t)=>Gorge.mix(start,c+.025,t));
      // Resolve the irregular lip locally, then return to the same grid as the next reach.
      const lipRows=6;
      const lip=yield* strip(bed.columns,true,lipRows-1,(c,t)=>Gorge.mix(c,bed.poolStart,t*(lipRows-1)/lipRows));
      const last=lip+(lipRows-1)*bed.columns.length;
      const rows=bed.stage?Math.max(2,Math.ceil((end-bed.poolStart)*4)):60-lipRows;
      const pool=yield* strip(regular,true,rows,(_,t)=>Gorge.mix(bed.poolStart,end,t));
      let i=0,j=0;
      while(i+1<bed.columns.length||j+1<regular.length){
        if((bed.columns[i+1]??Infinity)<=(regular[j+1]??Infinity)){
          b.idx.push(last+i,last+i+1,pool+j);
          i++;
        }else{
          b.idx.push(last+i,pool+j+1,pool+j);
          j++;
        }
      }
    }
    if(bed.quiet)yield* strip(regular,false,96,(_,t)=>(sec.i+t)*route.length);
    else for(const [i,stage] of stages.entries()){
      bed=stage;
      // Adjacent strips meet on the same regular cross section with the same water level.
      yield* waterfall(i?stages[i-1].poolStart+.32:sec.i*route.length,
        i===stages.length-1?(sec.i+1)*route.length:bed.poolStart+.32);
    }
    yield;
    const geom=Gorge.finish(T,b);geom.setAttribute('streamData',new T.Float32BufferAttribute(flow,4));
    geom.setAttribute('caveShade',new T.Float32BufferAttribute(shade,1));
    const mesh=new T.Mesh(geom,material);mesh.name='曲溪与跌水';mesh.userData.category='水系';mesh.userData.owned=true;
    const fall=new T.Box3();
    if(sec.sideFall){
      const [curtain,spray]=yield* Gorge.bankCascade(T,route,sec,material);
      curtain.geometry.computeBoundingBox();
      fall.copy(curtain.geometry.boundingBox);
      mesh.name='对岸叠瀑与溪潭';
      mesh.add(curtain,spray);
    }else if(bed.quiet){
      mesh.name=({shoal:'浅滩清流',ford:'汀步水面',tarn:'幽潭水面'})[sec.key]||'林间缓溪';
    }else for(const stage of stages){
      const sill=Gorge.fallSill(T,stage,stone);
      sill.userData.omit=true;
      const [curtain,spray]=Gorge.fallMeshes(T,stage,material);
      curtain.geometry.computeBoundingBox();
      fall.union(curtain.geometry.boundingBox);
      mesh.add(sill,curtain,spray);
      yield;
    }
    mesh.userData.captureBounds={surface:bounds,fall:fall.expandByScalar(.05)};
    return mesh;
  }
  function createCapture(T,renderer,scene,camera,world,sun){
    const rt=new T.WebGLRenderTarget(4,4,{type:T.HalfFloatType,depthTexture:new T.DepthTexture(4,4,T.UnsignedIntType)});
    const u=world.water.uniforms,pv=new T.Matrix4(),frustum=new T.Frustum(),hidden=[];
    const capturePosition=u.captureEye.value,captureRotation=new T.Quaternion();
    let valid=false,prevKey='',captureTime=0;
    function inView(){
      frustum.setFromProjectionMatrix(pv);
      for(const chunk of world.active.values()){
        if(!chunk.captureBounds)continue;
        const {surface,fall}=chunk.captureBounds;
        if(!fall.isEmpty() && fall.distanceToPoint(camera.position)<Gorge.waterSampleRange && frustum.intersectsBox(fall))return true;
        for(const box of surface)if(box.distanceToPoint(camera.position)<Gorge.waterSampleRange && frustum.intersectsBox(box))return true;
      }
      return false;
    }
    function capture(quality,changed){
      camera.updateMatrixWorld();
      pv.multiplyMatrices(camera.projectionMatrix,camera.matrixWorldInverse);
      const {waterScale:scale,waterInterval}=TrailQuality.profiles[quality];
      const w=Math.max(2,Math.round(renderer.domElement.width*scale)),h=Math.max(2,Math.round(renderer.domElement.height*scale));
      if(changed || prevKey!==quality || rt.width!==w || rt.height!==h)valid=false;
      if(valid && pv.equals(u.capturePV.value)){u.hasCapture.value=1;return false;}
      if(!inView()){u.hasCapture.value=0;return false;}
      // The shader projects world points through the saved capture matrix. Reuse it
      // only during small movements so quick turns and jumps get fresh scenery.
      if(valid && waterInterval && u.localTime.value-captureTime+.001<waterInterval &&
          camera.position.distanceToSquared(capturePosition)<.2*.2 &&
          camera.quaternion.angleTo(captureRotation)<.05){
        u.hasCapture.value=1;
        return false;
      }
      rt.setSize(w,h);
      const prev=renderer.getRenderTarget();
      // Never let the reduced capture list affect the main camera's shadow map.
      const defer=renderer.shadowMap.needsUpdate && sun.shadow.map!==null;
      if(defer)renderer.shadowMap.needsUpdate=false;
      if(!renderer.shadowMap.needsUpdate){
        for(const chunk of world.active.values())for(const mesh of chunk.cover){
          if(mesh.visible && mesh.boundingSphere.distanceToPoint(camera.position)>24){
            hidden.push(mesh);mesh.visible=false;
          }
        }
      }
      world.water.visible=world.water.userData.curtain.visible=world.water.userData.spray.visible=false;
      try{renderer.setRenderTarget(rt);renderer.render(scene,camera);}finally{
        world.water.visible=world.water.userData.curtain.visible=world.water.userData.spray.visible=true;
        for(const mesh of hidden)mesh.visible=true;
        hidden.length=0;
        if(defer)renderer.shadowMap.needsUpdate=true;
        renderer.setRenderTarget(prev);
      }
      u.sceneColor.value=rt.texture;u.sceneDepth.value=rt.depthTexture;u.hasCapture.value=1;
      u.capturePV.value.copy(pv);u.nearFar.value.set(camera.near,camera.far);
      captureTime=u.localTime.value;
      capturePosition.copy(camera.position);
      captureRotation.copy(camera.quaternion);
      valid=!defer;prevKey=quality;
      return true;
    }
    capture.invalidate=()=>{valid=false;};
    capture.dispose=()=>{rt.dispose();u.sceneColor.value=u.sceneDepth.value=null;};
    return capture;
  }
  Object.assign(Gorge,{waterMaterial,stream,createCapture});
})();
