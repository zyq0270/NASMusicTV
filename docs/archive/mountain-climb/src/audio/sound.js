(() => {
  'use strict';
  TrailNature.sound=function(ctx,status){
    const {settings:v,world}=ctx;
    const Audio=window.AudioContext||window.webkitAudioContext;
    let ac,mixer,forest,stride,music,next=0,muted=false,disposed=false,pauseTimer;
    const previous=ctx.camera.position.clone();
    if(!Audio)status('当前浏览器不支持环境声音');
    function report(){
      if(disposed||!ac)return;
      status(ac.state==='running'?'环境声音已开启':'轻触画面或按键恢复声音');
    }
    function unlock(){
      if(!Audio||disposed||document.hidden||!v.volume)return;
      clearTimeout(pauseTimer);
      if(ac?.state==='running')return;
      try{
        if(!ac){
          ac=new Audio({latencyHint:'interactive'});
          ac.onstatechange=report;
          mixer=TrailNature.mixer(ctx,ac);
          forest=TrailNature.forestSound(ctx,mixer);
          stride=TrailNature.stride(ctx,mixer);
          music=TrailNature.music(ctx,ac,mixer.musicOutput);
        }
        if(ac.state!=='running')ac.resume().catch(report);
        report();
      }catch(error){
        console.warn('环境声音初始化失败',error);
        status('浏览器未能开启环境声音');
        if(ac){ac.onstatechange=null;ac.close().catch(()=>{});ac=null;}
        listen(false);
      }
    }
    function visibility(){
      if(!ac)return;
      if(document.hidden){
        mixer.silence();next=0;
        ac.suspend().catch(()=>{});
      }
      else if(v.volume)ac.resume().catch(report);
    }
    function listen(enable){
      for(const event of ['pointerdown','pointerup','keydown','touchend','change','click']){
        const capture=event==='pointerdown'||event==='keydown'||event==='touchend';
        if(enable)window.addEventListener(event,unlock,{passive:true,capture});
        else window.removeEventListener(event,unlock,capture);
      }
    }
    if(Audio)listen(true);
    document.addEventListener('visibilitychange',visibility);
    return {
      update(areas,t){
        if(!ac||document.hidden)return;
        if(ac.state!=='running')return;
        const jumped=previous.distanceToSquared(ctx.camera.position)>4;
        previous.copy(ctx.camera.position);
        stride(t);
        const silent=!v.volume;
        if(silent){
          if(!muted){
            muted=true;mixer.silence();
            pauseTimer=setTimeout(()=>{
              if(!disposed&&!v.volume)ac.suspend().catch(()=>{});
            },160);
          }
          return;
        }
        if(!jumped&&t<next&&!muted)return;
        if(jumped)mixer.silence();
        const p=world.route.sample(world.station);
        mixer.mix(p);
        muted=false;
        forest.update(areas,t,p);
        music.update();
        next=t+.08;
      },
      drop(point,wet){
        if(ac?.state==='running'&&!document.hidden)forest.drop(point,wet);
      },
      chime(point){
        if(ac?.state!=='running'||document.hidden||!v.volume)return;
        const {pan,gain}=mixer.direction(point,18);
        for(const [hz,level,duration] of [[784,.22,4.3],[789,.084,3.6],[2117,.067,2.4],[3378,.021,1.4]]){
          mixer.voice('drips',pan,0,.009,duration,level*gain,hz,hz);
          mixer.voice('drips',pan,.43,.015,duration*.8,level*gain*.32,hz,hz);
        }
      },
      dispose(){
        disposed=true;clearTimeout(pauseTimer);listen(false);document.removeEventListener('visibilitychange',visibility);
        music?.dispose();
        if(ac){ac.onstatechange=null;ac.close().catch(()=>{});}
      }
    };
  };
})();
