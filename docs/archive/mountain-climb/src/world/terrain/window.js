(() => {
  function create(T,scene,seed,mats,leafCanvas,vista){
    const route=Gorge.createRoute(seed),profile=Gorge.createProfile(route,seed),lib=Gorge.library(T,mats,leafCanvas);
    const bank=mats.bank,ledge=lib.rock0.mat,active=new Map();
    const margin=1.5, fog=Gorge.createTrailFog(T,route,margin);
    const water=window.TrailSettings&&new URLSearchParams(location.search).get('water')==='0'?null:Gorge.waterMaterial(T);
    Gorge.wetPaving(mats.slab,mats.moss.map);
    let center=null,quality='high',revision=0;
    function limit(sec){
      const separation=Math.abs(sec.i-center);
      const density=TrailQuality.profiles[quality].groundCover;
      for(const mesh of sec.group.children){const k=mesh.userData.kind;
        if(!k)continue;
        const cover=mesh.userData.groundCover;
        // Keep plants stable across section changes. Trail fog hides the streaming edges.
        const levels=mesh.userData.detail;
        if(levels)mesh.geometry=levels[mesh.userData.slope||quality==='low' ? 1 : 0];
        let frac=cover ? density : 1;
        if(separation>=3&&k.startsWith('rock')&&!mesh.userData.largeRock)frac=.24;
        mesh.count=Math.ceil(mesh.userData.fullCount*frac);}
    }
    // Build off-scene so neither collision nor rendering sees a partial section.
    function* build(chunk){
      const sec=route.segment(chunk.i),g=chunk.group;
      const terrain=yield* Gorge.banks(T,route,profile,sec,seed,bank);
      chunk.terrain=terrain;
      g.add(terrain);
      yield;
      const bed=sec.hasWater?Gorge.fallBed(route,profile,sec):null;
      const canyon=yield* Gorge.canyon(T,route,sec,seed,mats.canyon);
      g.add(canyon||Gorge.ledges(T,route,profile,sec,seed,ledge));
      chunk.canyon=!!canyon;
      yield;
      const path=yield* Gorge.path(T,route,sec,mats);
      g.add(...path);
      const stream=bed ? yield* Gorge.stream(T,route,profile,sec,water,ledge,bed) : null;
      if(stream){
        if(water){chunk.surface=stream;chunk.bed=bed;}
        chunk.captureBounds=stream.userData.captureBounds;g.add(stream);
      }
      yield;
      const dressing=yield* Gorge.dress(T,world,sec,seed,lib,terrain.geometry,bed,canyon?.userData.ferns);
      chunk.blocks=dressing.blocks;
      chunk.cover=dressing.meshes.filter(mesh=>mesh.userData.groundCover);
      g.add(...dressing.meshes);
      yield;
      chunk.rocks=yield* Gorge.bambooObstacles(T,g);
      chunk.settleBamboo=dressing.settleBamboo;
      g.traverse(fog.patch);
    }
    function prepare(i){
      const chunk={i,group:new T.Group()};
      chunk.group.name=Gorge.routeNames[route.segment(i).key]+' '+i;
      chunk.steps=build(chunk);
      return chunk;
    }
    function advance(chunk,deadline){
      while(chunk.steps){
        if(chunk.steps.next().done)chunk.steps=null;
        if(deadline && performance.now()>=deadline)break;
      }
    }
    function drop(chunk){
      chunk.steps?.return();
      scene.remove(chunk.group);
      for(const mesh of chunk.group.children){
        // Water owns its sheets, sills and spray. Vegetation shares library
        // geometry across the entire trail and owns only its instance buffers.
        if(mesh.userData.owned)mesh.traverse(part=>part.geometry?.dispose());
        if(mesh.isInstancedMesh)mesh.dispose();
      }
      chunk.group.clear();
    }
    let pending=null,previousS=0;
    function prefetch(s,delta){
      const local=s-center*route.length;
      let index;
      if(delta>0 && local>route.length-11)index=center+route.ahead+1;
      if(delta<0 && local<11 && center>route.firstPlayable)index=center-route.behind-1;
      if(index!==undefined && pending?.i!==index){
        if(pending)drop(pending);
        pending=prepare(index);
      }
      if(pending?.steps)advance(pending,performance.now()+1.2);
    }
    function streamAt(s){
      fog.update(s);
      const delta=s-previousS;
      previousS=s;
      if(center!==null && s>=center*route.length-margin && s<(center+1)*route.length+margin){
        prefetch(s,delta);
        return;
      }
      const key=Math.max(route.firstPlayable,Math.floor(s/route.length));
      if(key===center)return;
      center=key;
      const first=key-route.behind,last=key+route.ahead,changed=new Set();
      for(const [id,c] of active)if(id<first||id>last){drop(c);active.delete(id);}
      for(let i=first;i<=last;i++){
        if(!active.has(i)){
          const chunk=pending?.i===i?pending:prepare(i);
          if(chunk===pending)pending=null;
          // Initial load and teleports must finish before the next rendered frame.
          advance(chunk);
          scene.add(chunk.group);active.set(i,chunk);
          changed.add(i-1);changed.add(i);changed.add(i+1);
        }
      }
      // Resolve only new sections and their seams, before any of them can be drawn.
      for(const i of changed)active.get(i)?.settleBamboo([i-1,i,i+1].map(j=>active.get(j)?.rocks).filter(Boolean));
      for(const chunk of active.values())limit(chunk);
      if(pending){drop(pending);pending=null;}
      revision++;
      return true;
    }
    const hitRay=new T.Raycaster(),down=new T.Vector3(0,-1,0);
    function footing(x,z){
      const {p,d}=route.locate(x,z);
      if(Math.abs(d)<=p.width+.029)return Gorge.deckHeight(route,p.s);
      const c=active.get(p.i);
      // Only intersect the two triangles of the projected cell and its immediate neighbours.
      if(c){
        const pos=c.terrain.geometry.attributes.position,cols=profile.cells+1,idx=c.terrain.geometry.index;
        const row=Math.floor(p.t*route.length/profile.step),col=Math.floor((d+profile.strip)/profile.step);
        const a=new T.Vector3(),b=new T.Vector3(),e=new T.Vector3(),hit=new T.Vector3();
        hitRay.set(new T.Vector3(x,p.y+80,z),down);
        for(let r=Math.max(0,row-1);r<=Math.min(row+1,route.length/profile.step-1);r++)
          for(let k=Math.max(0,col-1);k<=Math.min(col+1,cols-2);k++)
            for(let tri=0;tri<2;tri++){const o=(r*(cols-1)+k)*6+tri*3;
              a.fromBufferAttribute(pos,idx.getX(o));b.fromBufferAttribute(pos,idx.getX(o+1));e.fromBufferAttribute(pos,idx.getX(o+2));
              if(hitRay.ray.intersectTriangle(a,b,e,false,hit))return hit.y;}
      }
      return profile.heightAt(p,d);
    }
    const body=new T.Box3();
    function canWalk(x,z,r){
      const {p,d}=route.locate(x,z);
      if(p.s<route.firstPlayable*route.length+.4||Math.abs(d)>23)return false;
      if(p.highland>.02)return Math.abs(d)<p.width-r*.85;
      if(Math.abs(d)<p.width-.04)return true;
      if(p.bridge||p.board>.3||p.ford>.9){if(Math.abs(d)<p.width+.25)return false;}
      if(p.channel>0 && profile.heightAt(p,d)<p.wetY+.08)return false;
      if(active.get(p.i)?.canyon||p.t<.18||p.t>.82){
        const ground=profile.heightAt(p,d);
        body.min.set(x-r,ground+.12,z-r);body.max.set(x+r,ground+1.82,z+r);
        for(let i=p.i-1;i<=p.i+1;i++){
          const chunk=active.get(i);
          if(chunk?.canyon&&chunk.rocks(body))return false;
        }
      }
      const blocks=active.get(p.i)?.blocks||[];
      return !blocks.some(b=>(x-b.x)**2+(z-b.z)**2<(r+b.r)**2);
    }
    const world={route,profile,water,active,canWalk,walkHeight:footing,setFog:fog.configure,
      signMaterials:{rail:mats.rail,stone:mats.wetRock,bark:mats.bark},
      get station(){return previousS;},
      get revision(){return revision;},
      height(x,z){const {p,d}=route.locate(x,z);return profile.heightAt(p,d);},
      update(camera,time){
        const p=route.locate(camera.position.x,camera.position.z).p;
        vista.value=p.vista;
        const changed=streamAt(p.s);
        if(water){water.uniforms.eye.value.copy(camera.position);water.uniforms.localTime.value=time;}
        return changed;},
      setQuality(q){quality=q;for(const c of active.values())limit(c);},
      dispose(){
        if(pending){drop(pending);pending=null;}
        for(const c of active.values())drop(c);
        active.clear();
        water?.uniforms.rippleSlopes.value.dispose();
        for(const d of Object.values(lib)){
          for(const geometry of d.detail||[d.geo])geometry.dispose();
          d.shadow?.dispose();
        }
      }
    };
    streamAt(0);return world;
  }
  Gorge.createWorld=create;
})();
