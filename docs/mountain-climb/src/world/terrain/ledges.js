(() => {
  const {buffer,vertex,quad,finish,noise,smooth}=Gorge;
  // Lift successive bedding planes out of the bank. Longitudinal samples stay in trail coordinates.
  function ledges(T,route,profile,sec,seed,mats){
    const b=buffer(),end=(sec.i+1)*route.length;
    for(let bed=0;bed<6;bed++){
      const strips=[];
      for(let s=sec.i*route.length;s<=end;s+=.5){
        const p=route.sample(s),side=p.creek<0?1:-1;
        const patch=noise(s*.093,bed*.58,seed+84),along=noise(s*.46,bed*.91,seed+16);
        const face=Math.max(1.65+bed*.26,2.5+bed*.36+1.12*Math.sin(s*.19)+.46*Math.sin(s*.65)+.83*patch);
        const d=side*(face+.26*(along-.5));
        const presence=smooth(.17,.54,patch)*smooth(1.1,3.8,Math.abs(p.creek))*(1-Math.max(p.grove,p.forest,p.ford,p.roots,p.vista,p.fallen));
        if(presence<.025){strips.length=0;continue;}
        const y=p.y-.18+bed*.52+.32*Math.sin(s*.22+bed*.17)+.31*along;
        const thickness=(.46+.32*noise(s*.27,bed+6,seed))*presence;
        const back=1.2+.84*patch;
        const profiles=[[d+side*.58,y-.49],[d,y],[d+side*(.08+.13*along),y+thickness*.76],
          [d+side*.35,y+thickness],[d+side*back,Math.max(y+thickness-.15,profile.heightAt(p,d+side*back)-.04)]];
        const strip=[];
        for(let j=0;j<profiles.length;j++){
          const [l,h]=profiles[j],v=route.at(p,l);
          const light=[.47,.83,.95,1,.83][j]*(.88+.19*along);
          strip.push(vertex(b,[v.x,h-(1-presence)*2.7,v.z],[s*.52,h*.82],[light,light,light]));
        }
        if(strips.length){const prev=strips[strips.length-1];
          for(let j=1;j<strip.length;j++)quad(b,prev[j-1],strip[j-1],strip[j],prev[j],side>0);
        }
        strips.push(strip);
      }
    }
    const mesh=new T.Mesh(finish(T,b),mats);mesh.name='崖壁层理与岩棚';
    mesh.geometry.userData.rockStrip=4*6;
    mesh.userData.category='山石';mesh.userData.owned=true;mesh.castShadow=mesh.receiveShadow=true;return mesh;
  }
  Gorge.ledges=ledges;
})();
