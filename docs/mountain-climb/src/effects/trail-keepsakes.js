(() => {
  'use strict';
  // A single reusable set of props. Only the stop alongside the player is drawn.
  TrailNature.trailKeepsakes=function(ctx){
    const {T,world}=ctx,shared=world.signMaterials;
    const owned=new Set(),surfaces=new Map();
    function surface(color,metalness=.03){
      if(!surfaces.has(color))surfaces.set(color,new T.MeshStandardMaterial({
        color,roughness:metalness>.2?.4:.79,metalness,side:T.DoubleSide
      }));
      return surfaces.get(color);
    }
    function group(parent,x=0,y=0,z=0){
      const g=new T.Group();
      g.position.set(x,y,z);parent.add(g);return g;
    }
    function mesh(parent,geometry,material,x=0,y=0,z=0){
      const m=new T.Mesh(geometry,material);
      owned.add(geometry);
      m.position.set(x,y,z);m.receiveShadow=true;
      parent.add(m);return m;
    }
    const sphere=new T.SphereGeometry(1,12,8);
    owned.add(sphere);
    function oval(parent,mat,x,y,z,w,h,d){
      const m=mesh(parent,sphere,mat,x,y,z);
      m.scale.set(w,h,d);return m;
    }
    function rod(parent,coords,radii,material,color=[.79,.72,.6]){
      const buf=Gorge.buffer();
      Gorge.tube(buf,coords.map(v=>new T.Vector3(...v)),radii,10,color,true);
      return mesh(parent,Gorge.finish(T,buf),material);
    }
    function pebble(parent,id,x,y,z,w,h,d){
      const m=mesh(parent,Gorge.stone(T,id),shared.stone,x,y,z);
      m.scale.set(w,h,d);m.rotation.y=id*2.7;return m;
    }
    function bell(parent){
      const timber=shared.rail,gold=surface(0xc99b4e,.53),bronze=surface(0x517369,.32);
      const red=surface(0xaa3623),dark=surface(0x433728,.32);
      rod(parent,[[0,-.23,0],[0,2.37,0]],[.071,.065],timber);
      rod(parent,[[-.12,2.23,0],[.66,2.25,0]],[.053,.043],timber);
      rod(parent,[[0,1.95,0],[.26,2.23,0]],[.042,.032],timber);
      for(const y of [.97,2.09,2.32]){
        rod(parent,[[0,y-.032,0],[0,y+.04,0]],[.074,.074],dark);
        rod(parent,[[0,y+.022,0],[0,y+.034,0]],[.076,.076],gold);
      }
      const swing=group(parent,.48,2.25);
      rod(swing,[[0,.06,0],[0,-.24,0]],[.012,.009],red);
      oval(swing,gold,0,-.2,0,.041,.049,.041);
      const contour=[[.012,-.23],[.087,-.25],[.125,-.295],[.143,-.37],[.14,-.45],
        [.165,-.51],[.185,-.527],[.186,-.55],[.164,-.55],[.122,-.47],[.11,-.33],[.012,-.25]];
      mesh(swing,new T.LatheGeometry(contour.map(([x,y])=>new T.Vector2(x,y)),32),bronze);
      for(const [y,r] of [[-.278,.119],[-.454,.143],[-.533,.185]]){
        const ring=mesh(swing,new T.TorusGeometry(r,.009,6,32),gold,0,y);
        ring.rotation.x=Math.PI/2;
      }
      for(let i=0;i<10;i++)oval(swing,gold,.142*Math.sin(i*.6283),-.37,.142*Math.cos(i*.6283),.016,.024,.016);
      const clapper=group(swing,0,-.435);
      rod(clapper,[[0,0,0],[0,-.34,0]],[.007,.007],red);
      oval(clapper,gold,0,-.116,0,.045,.049,.045);
      oval(clapper,red,0,-.238,0,.029,.038,.029);
      const sail=group(clapper,0,-.318);
      mesh(sail,new T.BoxGeometry(.118,.338,.009),red,0,-.16);
      for(const x of [-.047,.047])mesh(sail,new T.BoxGeometry(.004,.329,.012),gold,x,-.16);
      for(const y of [-.016,-.294])mesh(sail,new T.BoxGeometry(.094,.005,.012),gold,0,y);
      const charm=mesh(sail,new T.BoxGeometry(.046,.046,.012),gold,0,-.14);charm.rotation.z=.785;
      return (t,age)=>{
        const kick=Math.exp(-age*.86);
        swing.rotation.z=Math.sin(2*t)*.037+.29*kick*Math.sin(age*8);
        clapper.rotation.z=Math.sin(3*t)*.075+.58*kick*Math.sin(age*14);
        sail.rotation.y=.52*Math.sin(t*2.4)+kick*Math.sin(10*age);
      };
    }
    function stones(parent){
      pebble(parent,2,0,-.18,0,.58,.69,.49);
      pebble(parent,1,0,.39,0,.32,.143,.29);
      pebble(parent,2,.018,.558,0,.257,.105,.22);
      const cap=pebble(parent,1,-.008,.72,0,.197,.123,.164);
      return (t,age,done)=>{
        cap.visible=done;
        const f=Gorge.smooth(0,.86,age);
        cap.position.x=-.008+.32*(1-f);cap.position.y=.72+.55*(1-f*f);
        cap.rotation.z=(1-f)*.66;
        cap.scale.set(.197,.123,.164).multiplyScalar(.2+.8*Gorge.smooth(0,.28,age));
      };
    }
    function ribbon(parent){
      // The branch starts inside an actual elder tree instance on the ancient path.
      const red=surface(0xc73421),gold=surface(0xe6ad54,.36);
      rod(parent,[[0,.11,0],[.53,.08,.08],[.93,.22,.05],[1.24,.32,0],[1.53,.52,-.07]],
        [.155,.12,.086,.052,.021],shared.bark);
      rod(parent,[[.83,.18,.06],[1.01,.6,.04],[1.24,.86,0]],[.07,.038,.01],shared.bark);
      const knot=group(parent,1.19,.31,.012);
      const ring=mesh(knot,new T.TorusGeometry(.079,.029,8,16),red);
      ring.rotation.z=.34;ring.rotation.y=1.57;
      oval(knot,gold,0,-.085,.044,.035,.045,.04);
      const tails=[];
      for(const side of [-1,1]){
        const width=.091,tail=new T.PlaneGeometry(width,1,2,15);
        const cloth=mesh(knot,tail,red);
        cloth.frustumCulled=false;
        tails.push({side,tail});
      }
      return (t,age,done)=>{
        knot.visible=done;
        if(!done)return;
        const length=Gorge.smooth(0,1.12,age);
        for(const {side,tail} of tails){
          const vertices=tail.attributes.position;
          for(let i=0;i<vertices.count;i++){
            const u=Math.floor(i/3)/15,c=i%3-1,wave=Math.sin(3.6*t-u*6+side);
            const x=side*(.024+u*.096)+u*(.12+.14*wave);
            vertices.setXYZ(i,x+c*.048,-.058-u*(.87+.11*side)*length+.02*wave*u,
              .045+u*(.14+.13*Math.cos(2.6*t-u*7+side))+.025*wave*c);
          }
          vertices.needsUpdate=true;tail.computeVertexNormals();
        }
      };
    }
    function flock(parent){
      pebble(parent,2,0,-.06,0,.71,.98,.58);
      const feathers=surface(0x405459),chest=surface(0xefe4c7),ink=surface(0x202c2a),bill=surface(0xc28b46);
      const birds=[];
      for(let j=0;j<3;j++){
        const x=(j-1)*.34,z=j===1?.13:-.082;
        const bird=group(parent,x,.84,z),wings=[];
        bird.rotation.y=j===0?-1.25:j===1?.92:1.54;
        oval(bird,chest,0,0,0,.079,.086,.141);
        oval(bird,feathers,0,.035,-.021,.08,.073,.138);
        oval(bird,ink,0,.094,.087,.067,.069,.069);
        oval(bird,chest,0,.086,.104,.069,.042,.05);
        oval(bird,bill,0,.092,.165,.021,.016,.044);
        oval(bird,ink,0,.017,-.167,.055,.019,.118).rotation.x=.21;
        for(const s of [-1,1]){
          oval(bird,ink,s*.058,.106,.117,.012,.012,.013);
          const wing=group(bird,s*.04,.042,0);wings.push(wing);
          oval(wing,feathers,s*.112,0,-.023,.141,.025,.085);
          oval(wing,ink,s*.223,0,-.076,.107,.017,.05).rotation.y=s*.35;
          rod(bird,[[s*.037,-.026,0],[s*.041,-.154,0]],[.008,.006],ink);
        }
        birds.push({bird,wings,x,z,heading:bird.rotation.y});
      }
      return (t,age,done,side)=>{
        for(const [j,{bird,wings,x,z,heading}] of birds.entries()){
          const u=done?Math.max(0,age-.135*j):0;
          bird.visible=u<5;
          if(!bird.visible)continue;
          const lift=Gorge.smooth(0,.35,u),flap=(.18+Math.sin(22*u+j)*.85)*lift;
          bird.position.set(x+u*(2.05+j*.52),.84+u*1.56+.11*lift*Math.sin(u*4),z+side*u*(1.6-j*.74));
          bird.rotation.y=Gorge.mix(heading,1.58-side*.23,lift);
          bird.rotation.x=u?-.34:.055*Math.sin(3*t+j);
          for(const [i,wing] of wings.entries()){
            wing.rotation.order='YZX';
            wing.rotation.y=(i?1:-1)*1.37*(1-lift);
            wing.rotation.z=(i?1:-1)*Gorge.mix(-.21,flap,lift);
          }
        }
      };
    }
    return {bell,stone:stones,ribbon,birds:flock,dispose(){
      for(const geo of owned)geo.dispose();
      for(const mat of surfaces.values())mat.dispose();
    }};
  };
})();
