(() => {
  // Shallow water gathers on the flat treads. Reflect the sky openings through a broken canopy.
  Gorge.wetPaving=function(material,mossMap){
    material.onBeforeCompile=shader=>{
      shader.uniforms.treadGreen={value:mossMap};
      shader.uniforms.treadWetness=Gorge.surfaceWeather.wetness;
      const vary='varying vec3 treadP,treadEdge;';
      shader.vertexShader=shader.vertexShader.replace('#include <common>','#include <common>\nattribute vec3 treadMoss; '+vary)
        .replace('#include <begin_vertex>','#include <begin_vertex>\ntreadEdge=treadMoss;treadP=(modelMatrix*vec4(position,1.)).xyz;');
      shader.fragmentShader=shader.fragmentShader.replace('#include <common>','#include <common>\nuniform sampler2D treadGreen; uniform float treadWetness; '+vary)
        .replace('#include <map_fragment>',`#include <map_fragment>
          vec2 mossUV=treadP.xz*.71+treadP.y*vec2(.32,.66);
          vec3 mossTone=texture2D(treadGreen,mossUV).rgb;
          float spread=texture2D(treadGreen,mossUV*.34).g+texture2D(treadGreen,mossUV*3.1).g*.45;
          float velvet=smoothstep(.46,.88,abs(treadEdge.x)+(spread-.18)*1.65)*treadEdge.y;
          float damp=smoothstep(.065,.24,texture2D(map,treadP.xz*.47).g);
          diffuseColor.rgb*=mix(vec3(1.),mix(vec3(.68,.76,.80),vec3(.90,.93,.94),damp),treadEdge.z*treadWetness);
          diffuseColor.rgb=mix(diffuseColor.rgb,mossTone*.87,velvet*.94);`)
        .replace('#include <roughnessmap_fragment>',`#include <roughnessmap_fragment>
          roughnessFactor=mix(max(.77,roughnessFactor),mix(roughnessFactor,max(.31,roughnessFactor*(.76+.16*velvet)),treadEdge.z),treadWetness);`)
        .replace('#include <opaque_fragment>',`vec3 eyeDir=normalize(cameraPosition-treadP);
        float low=texture2D(map,treadP.xz*.29+treadP.y*.019).g;
        float grain=low+texture2D(map,treadP.xz*1.8).g*.14;
        float film=treadWetness*mix(smoothstep(.095,.18,grain),.25+.75*smoothstep(.09,.19,grain),treadEdge.z)
          *smoothstep(.42,.90,normalize(cross(dFdx(treadP),dFdy(treadP))).y);
        vec3 worldN=normalize((vec4(normal,0.)*viewMatrix).xyz);
        vec3 refl=reflect(-eyeDir,normalize(mix(vec3(0.,1.,0.),worldN,.22)));
        vec2 envUV=treadP.xz*.059+refl.xz/(max(.16,refl.y)+.27)*.18;
        float skyGap=smoothstep(.133,.221,texture2D(map,envUV).g+.020*sin(19.*envUV.y));
        vec3 reflected=mix(vec3(.058,.084,.052),vec3(.48,.57,.58),skyGap);
        float fres=.051+.021*treadEdge.z+(.57+.07*treadEdge.z)*pow(1.-max(0.,eyeDir.y),3.);
        outgoingLight=mix(outgoingLight,mix(outgoingLight*.73,reflected,fres),film*(.70+.08*treadEdge.z-.48*velvet));
        #include <opaque_fragment>`);
    };
  };
})();
