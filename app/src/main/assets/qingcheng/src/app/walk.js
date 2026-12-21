(() => {
  'use strict';
  const canvas=document.getElementById('view');
  const loader=createMountainLoading(document.getElementById('loading'));
  async function boot(){
    // Give the loading screen a chance to paint before preparing the scene.
    await new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)));
    await loadTrailModules((done,total)=>loader.update('scripts',done,total));
    window.TrailNature={};
    await loadLocalScripts([
      'src/platform/toy.js','src/ui/follow-panel.js','src/player/sightseeing.js','src/ui/touch-walk.js',
      'src/ui/fps-display.js',
      'src/ui/action-icons.js','src/ui/effects-settings.js','src/effects/batch.js',
      'src/ui/trail-journal.js','src/effects/mountain-letters.js','src/effects/creek-leaf.js',
      'src/effects/trail-guide.js','src/effects/trail-keepsakes.js','src/effects/trail-moments.js',
      'src/ui/weather.js','src/effects/atmosphere/weather.js','src/effects/rain/drizzle.js',
      'src/effects/wind/foliage.js','src/effects/wind/leaves.js',
      'src/effects/rain/anchors.js','src/effects/rain/showers.js',
      'src/effects/atmosphere/valley.js','src/effects/wildlife/woodland.js',
      'src/effects/spectrum.js','src/effects/runtime.js'
    ]);
    const T=window.THREE,seed=TrailScene.seed();
    // Off-screen MSAA is used; the default framebuffer only receives the fullscreen grade.
    const renderer=new T.WebGLRenderer({canvas,antialias:false,powerPreference:'high-performance',alpha:false});
    renderer.outputColorSpace=T.SRGBColorSpace;
    renderer.toneMapping=T.NoToneMapping;
    renderer.shadowMap.enabled=true; renderer.shadowMap.type=T.PCFShadowMap; renderer.shadowMap.autoUpdate=false;
    {
      const gl=renderer.getContext();
      const dbg=gl.getExtension('WEBGL_debug_renderer_info');
      const gpu=dbg?gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL):gl.getParameter(gl.RENDERER);
      console.info('Qingcheng gpu='+gpu+' cores='+(navigator.hardwareConcurrency||0)+
        ' memory='+(navigator.deviceMemory||0)+' touch='+!!TrailScreen.touch);
    }
    const {scene,world,materialSettings}=await TrailScene.create(T,seed,(done,total)=>loader.update('scene',done,total));
    const camera=new T.PerspectiveCamera(62,1,.10,160);
    const light=createTrailDaylight(T,scene,renderer);
    const capture=world.water?Gorge.createCapture(T,renderer,scene,camera,world,light.sun):null;
    function refreshMaterials(key){materialSettings.refresh(key);capture?.invalidate();}
    window.addEventListener('storage',event=>refreshMaterials(event.key));
    window.addEventListener('pageshow',event=>{if(event.persisted)refreshMaterials();});
    const distantShadows=Gorge.createDistantShadows(T,renderer,scene,world);
    const walker=createTrailWalker(camera,canvas,world);
    const metrics=null;
    const prefs=TrailQuality.read();
    const adaptive=TrailQuality.mount(prefs,applyQuality);
    const fps=createTrailFpsDisplay(document.getElementById('tools'));
    let post,viewWidth,viewHeight;
    function resize() {
      walker.controls.setScreenRotated(document.documentElement.classList.contains('trail-rotated'));
      const w=TrailScreen.width||canvas.clientWidth,h=TrailScreen.height||canvas.clientHeight;
      if(!w||!h)return;
      const profile=TrailQuality.profiles[prefs.quality];
      const ratio=Math.min(devicePixelRatio,profile.pixelRatio,Math.sqrt(profile.maxPixels/(w*h)))*prefs.scale;
      if(w===viewWidth && h===viewHeight && ratio===renderer.getPixelRatio())return;
      viewWidth=w;viewHeight=h;
      renderer.setDrawingBufferSize(w,h,ratio);
      camera.aspect=w/h; camera.updateProjectionMatrix();
      post?.resize();
      adaptive.reset();
    }
    function applyPostQuality() {
      if(!post)return;
      const bloom=Boolean(TrailQuality.profiles[prefs.quality].bloom);
      const current=post.getSettings();
      if(current.enabled?.bloom===bloom)return;
      post.setSettings({...current,enabled:{...current.enabled,bloom}});
    }
    function applyQuality() {
      world.setQuality(prefs.quality);
      distantShadows.setQuality(prefs.quality);
      const size=TrailQuality.profiles[prefs.quality].nearShadow;
      const shadow=light.sun.shadow;
      if(shadow.mapSize.x!==size){shadow.mapSize.set(size,size);shadow.map?.dispose();shadow.map=null;}
      light.update(camera.position,world.station,true);
      capture?.invalidate();
      resize();
      if(post)applyPostQuality();
      console.info('Qingcheng profile='+prefs.quality+' mode='+prefs.mode+
        ' buffer='+renderer.domElement.width+'x'+renderer.domElement.height);
    }
    applyQuality();
    window.addEventListener('resize',resize);
    window.addEventListener('trail-layout',resize);
    // Mobile browser bars can resize the dynamic viewport without a window resize.
    const resizeObserver=new ResizeObserver(resize);
    resizeObserver.observe(canvas);
    if(location.protocol==='file:')await loadLocalScripts(['config/process-offline.js']);
    function applyFog(){world.setFog(post.getSettings());capture?.invalidate();}
    post=await TrailVendor.createPostProcessing({
      THREE:T,renderer,scene,camera,mount:document.getElementById('post'),
      configUrl:window.trailPostDefaults?null:'config/process.json',defaults:window.trailPostDefaults||{},
      storageKey:window.TrailSettings?'gorge-display-v1':null,measureExposure:TrailVendor.cameraPitchExposure,
      onChange:applyFog,
      getSampleLimit:()=>TrailQuality.profiles[prefs.quality].samples,
      beginSceneRender:metrics?.beginMainScene,endSceneRender:metrics?.endMainScene
    });
    applyFog();
    applyPostQuality();
    window.TrailSettings?.mount({seed,prefs,walker,route:world.route,waterEnabled:Boolean(world.water),change:resize});
    document.getElementById('tools').hidden=false;
    const initialStream=world.update(camera,0);
    const nature=TrailNature.create({T,scene,world,camera,prefs,capture,access:walker.access});
    window.Qingcheng?.attach({audio:nature.spectrum,weather:nature.weather,walker});
    walker.startTour();
    const drawSize=new T.Vector2();
    const frameDue=TrailQuality.createFrameLimiter();
    let totalTime=0,lastTime=performance.now(),frameCount=0;
    let wideShadowMs,reflectionMs,reflectionCalls,reflectionFaces;
    function updateShadows(streamed,force=false) {
      light.update(camera.position,world.station,force||streamed);
      return distantShadows.update(camera.position,streamed,force);
    }
    function render(timestamp) {
      if(!frameDue(timestamp,TrailQuality.profiles[prefs.quality].maxFps))return;
      const monitoring=metrics?.isOpen();
      const cpu=monitoring?performance.now():0,dt=Math.max(0,(timestamp-lastTime)/1000);
      lastTime=timestamp;totalTime+=Math.min(dt,.1);
      const previousStation=world.station;
      window.Qingcheng?.frame(timestamp);
      nature.spectrum.update();
      walker.update(dt);
      const streamed=world.update(camera,totalTime);
      if(frameCount)adaptive.sample(dt,Math.abs(world.station-previousStation)>.0001);
      nature.prepare(totalTime);
      post.updateExposure(dt);
      const shadowStart=monitoring?performance.now():0;
      const shadowUpdated=updateShadows(streamed);
      const reflectionStart=monitoring?performance.now():0;
      const reflectionUpdated=capture?.(prefs.quality,streamed||shadowUpdated);
      nature.draw(totalTime);
      const compositionStart=monitoring?performance.now():0;
      if(monitoring){
        if(shadowUpdated)wideShadowMs=reflectionStart-shadowStart;
        if(reflectionUpdated){
          reflectionMs=compositionStart-reflectionStart;
          reflectionCalls=renderer.info.render.calls;
          reflectionFaces=renderer.info.render.triangles;
        }
      }
      const stats=post.render(dt,12);
      fps.sample(timestamp);
      if(monitoring){
        const end=performance.now();
        renderer.getDrawingBufferSize(drawSize);
        metrics.sample({timestamp,cpuMs:end-cpu,worldMs:shadowStart-cpu,
          compositionMs:end-compositionStart,wideShadowMs,reflectionMs,reflectionCalls,reflectionFaces,
          ...stats,width:drawSize.x,height:drawSize.y,...renderer.info.memory});
      }
      frameCount++;
    }
    updateShadows(initialStream);
    loader.update('light',.45);
    await post.prepareScene();
    render(performance.now());
    loader.finish();
    renderer.setAnimationLoop(render);
    canvas.addEventListener('webglcontextlost',ev=>{
      ev.preventDefault();
      renderer.setAnimationLoop(null);
      fps.reset();
    });
    canvas.addEventListener('webglcontextrestored',()=>location.reload());
    window.addEventListener('pagehide',event=>{
      if(event.persisted)return;
      renderer.setAnimationLoop(null);
      resizeObserver.disconnect();
      window.removeEventListener('resize',resize);
      window.removeEventListener('trail-layout',resize);
      post.dispose();
      capture?.dispose();
      distantShadows.dispose();
      light.sun.shadow.dispose();
      world.dispose();
      renderer.dispose();
    });
    
  }
  boot().catch(error=>{console.error(error);loader.fail(error);});
})();
