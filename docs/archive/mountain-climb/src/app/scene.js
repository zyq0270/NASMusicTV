(() => {
  window.TrailScene={
    randomSeed(previous){
      const value=new Uint32Array(1);
      do{crypto.getRandomValues(value);}while(value[0]===previous||Gorge.isSampleSeed(value[0]));
      return value[0];
    },
    seed(){return this.randomSeed();},
    async create(T,seed,progress){
      const scene=new T.Scene();scene.fog=new T.FogExp2(0x94aba3,.024);
      function stage(i){progress(i,2);return new Promise(r=>requestAnimationFrame(r));}
      const vista=Gorge.sky(T,scene,seed);await stage(0);
      const leafCanvas=await Gorge.prepareLeafAtlas(seed);
      const mats=Gorge.makeMaterials(T,seed);await stage(1);
      const names={wetRock:'溪石与崖壁',canyon:'峡谷岩壁',rock:'石桥拱券',slab:'石板路面',bark:'乔木树皮',timber:'栈道木板'};
      mats.bark.userData.settingsKey='树皮与栏木';
      for(const [key,name] of Object.entries(names))mats[key].name=name;
      const world=Gorge.createWorld(T,scene,seed,mats,leafCanvas,vista);await stage(2);
      const materialSettings=Gorge.createMaterialSettings(scene,Object.values(mats));
      return {scene,world,materialSettings};
    }
  };
})();
