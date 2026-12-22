(() => {
  const {buffer,vertex,mix,random}=Gorge;

  // Puddles have their own random stream, so they cannot move planks, stones or railings.
  Gorge.planPuddles=function(sec,courses){
    const r=random(sec.i,Math.round(sec.phase*1e7)^58173);
    const water=buffer(),rows=new Map();
    function choose(row){
      rows.set(row,{water,r,across:.29+.42*r(),plank:Math.floor(3*r())});
    }
    if(sec.key==='ropeBridge'){
      choose(r()<.5?1:courses-2);
      return {water,rows};
    }
    const first=Math.floor(courses*(sec.type==='pool' ? .44+.12*r() : .15+.70*r()));
    choose(first);
    if(sec.key==='woodland'||sec.key==='bambooWalk'||r()<.28)choose((first+Math.floor(courses*.5))%courses);
    return {water,rows};
  };

  // Sink only the centre of this tread. Keep the water level inside its bevels and joints.
  Gorge.fillPuddle=function(pool,ground,center,rim){
    const {water,r}=pool,points=ground.pos;
    const x=points[center*3],z=points[center*3+2],top=points[rim[0]*3+1];
    points[center*3+1]=top-.006;
    const level=top-.0006;
    const middle=vertex(water,[x,level,z],[0,0],[1,1,1]);
    const phase=r()*Math.PI*2,reach=.46+.17*r(),steps=40/rim.length;
    for(let i=0;i<40;i++){
      const edge=Math.floor(i/steps),t=i/steps-edge;
      const a=rim[edge]*3,b=rim[(edge+1)%rim.length]*3;
      const angle=i*Math.PI/20;
      const radius=reach*(.91+.12*Math.sin(3*angle+phase)+.10*Math.cos(5*angle-phase)+.08*(r()-.5));
      const px=mix(x,mix(points[a],points[b],t),radius);
      const pz=mix(z,mix(points[a+2],points[b+2],t),radius);
      vertex(water,[px,level,pz],[1,0],[1,1,1]);
      water.idx.push(middle,middle+1+i,middle+1+(i+1)%40);
    }
  };

  Gorge.puddleMaterial=function(T,canopy){
    const material=new T.MeshBasicMaterial({
      name:'路面积水',transparent:true,depthWrite:false,
      polygonOffset:true,polygonOffsetFactor:-1,polygonOffsetUnits:-1
    });
    const strength={value:.92};
    material.userData.surfaceUniforms={puddleStrength:strength};
    const vary='varying vec3 poolP; varying float poolRadius;';
    material.onBeforeCompile=shader=>{
      shader.uniforms.puddleStrength={get value(){return strength.value*Gorge.surfaceWeather.puddles;}};
      shader.uniforms.poolCanopy={value:canopy};
      shader.vertexShader=shader.vertexShader
        .replace('#include <common>','#include <common>\n'+vary)
        .replace('#include <begin_vertex>',`#include <begin_vertex>
          poolP=(modelMatrix*vec4(position,1.)).xyz;
          poolRadius=uv.x;`);
      shader.fragmentShader=shader.fragmentShader
        .replace('#include <common>',`#include <common>
          ${vary}
          uniform float puddleStrength;
          uniform sampler2D poolCanopy;`)
        .replace('#include <opaque_fragment>',`
          vec3 eye=normalize(cameraPosition-poolP);
          float grazing=1.-clamp(eye.y,0.,1.);
          vec2 skyUV=poolP.xz*.059-eye.xz*(.18/(max(.16,eye.y)+.27));
          float gap=smoothstep(.133,.221,texture2D(poolCanopy,skyUV).g+.020*sin(19.*skyUV.y));
          vec3 reflection=mix(vec3(.023,.031,.028),vec3(.25,.29,.30),gap);
          float fresnel=.027+.64*pow(grazing,4.);
          // Let the dark tread show through, feathering the water out along the wet grain.
          float grain=texture2D(poolCanopy,poolP.xz*1.8).g;
          float edge=poolRadius+.18*(smoothstep(.08,.23,grain)-.5);
          float coverage=(1.-smoothstep(.65,1.,edge))*(1.-smoothstep(.93,1.,poolRadius));
          outgoingLight=diffuse*mix(vec3(.006,.008,.009),reflection,fresnel);
          diffuseColor.a=puddleStrength*coverage*(.46+.57*fresnel);
          #include <opaque_fragment>`);
    };
    return material;
  };
})();
