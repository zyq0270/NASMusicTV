(() => {
  'use strict';
  window.createTrailTouchWalk=function(canvas,controls,path,gate,tap){
    const overlay=canvas.parentElement.querySelector('.first-person-overlay');
    const pad=overlay.querySelector('.first-person-pad');
    const hint=document.createElement('output');
    hint.id='trail-walk-hint';
    hint.setAttribute('aria-live','polite');
    const label=document.createTextNode(''),bar=document.createElement('i');
    bar.setAttribute('aria-hidden','true');
    hint.append(label,bar);
    canvas.setAttribute('aria-describedby',hint.id);
    pad.setAttribute('aria-describedby',hint.id);
    pad.insertAdjacentHTML('beforeend',`<svg class="trail-directions" viewBox="0 0 100 100" aria-hidden="true">
      <path d="M45 13 50 8l5 5M87 45l5 5-5 5M45 87l5 5 5-5M13 45l-5 5 5 5"/>
      <circle cx="50" cy="50" r="30" stroke-opacity=".24" stroke-width="1"/>
    </svg>`);
    overlay.append(hint);
    overlay.querySelector('.first-person-help').remove();
    const actions=document.createElement('div');
    actions.className='trail-walk-actions';
    actions.setAttribute('role','group');
    actions.setAttribute('aria-label','徒步操作');
    actions.innerHTML='<button type="button" id="trail-tour" aria-pressed="false"></button>';
    overlay.append(actions);
    const tour=actions.firstElementChild;
    const holdMs=500;
    let mode='',finger=null,delay=0,hold=null,progress,skipTap=false;
    function cancelHold(){
      if(!hold)return;
      hold=null;
      progress.onfinish=null;
      if(progress.currentTime>0){
        progress.playbackRate=-3;
        progress.play();
      }else progress.cancel();
      if(mode==='walk'){
        // Preserve the live drag and pointer capture until the controller processes release.
        mode='';finger=null;delay=0;
        controls.syncView();display();
      }
    }
    function arm(event){
      if(overlay.hidden||event.isPrimary===false||event.button!==0||mode)return;
      const {pointerId:id,clientX:x,clientY:y}=event;
      const press=hold={id,x,y,dx:0,dy:0,start:event.timeStamp,onCanvas:event.currentTarget===canvas};
      progress?.cancel();
      progress=bar.animate([{transform:'scaleX(0)'},{transform:'scaleX(1)'}],
        {duration:holdMs,fill:'forwards'});
      progress.onfinish=()=>{
        if(hold!==press)return;
        if(overlay.hidden||document.hidden||mode){cancelHold();return;}
        skipTap=true;
        start('walk');
      };
    }
    document.addEventListener('pointerdown',()=>{
      if(mode!=='walk')cancelHold();
    },true);
    document.addEventListener('pointermove',e=>{
      if(hold?.id!==e.pointerId)return;
      if(e.pointerType==='mouse'&&!(e.buttons&1)){cancelHold();return;}
      if(mode==='walk'&&(!hold.onCanvas||finger===e.pointerId))return;
      // Pointer lock freezes client coordinates, but still reports relative motion.
      if(document.pointerLockElement===canvas){
        hold.dx+=e.movementX;hold.dy+=e.movementY;
      }else{
        hold.dx=e.clientX-hold.x;hold.dy=e.clientY-hold.y;
      }
      if(Math.hypot(hold.dx,hold.dy)<6)return;
      if(mode!=='walk'){cancelHold();return;}
      // After the hold, dragging takes over the view until release. Keep walking.
      controls.syncView();
      finger=e.pointerId;
    },true);
    for(const type of ['pointerup','pointercancel','lostpointercapture']){
      document.addEventListener(type,e=>{
        if(hold?.id!==e.pointerId)return;
        if(e.timeStamp-hold.start>=holdMs)skipTap=true;
        if(type==='pointerup'&&hold.aim&&!skipTap)tap(hold.aim);
        cancelHold();
      },true);
    }
    canvas.addEventListener('contextmenu',event=>event.preventDefault());
    pad.addEventListener('contextmenu',event=>event.preventDefault());
    function inputMode(){
      cancelHold();
      controls.setTouchControls(TrailScreen.touch);
      display();
    }
    inputMode();window.addEventListener('trail-layout',inputMode);
    document.addEventListener('pointerlockchange',cancelHold);
    function display(){
      pad.classList.toggle('trail-walking',mode==='walk');
      label.data=mode==='walk'?'沿路行走 · 松开停止':mode==='tour'?
        (TrailScreen.touch?'推摇杆接管':'按左键接管'):
        (TrailScreen.touch?'长按不动，自动行走':'按住左键不动，自动行走');
      tour.setAttribute('aria-pressed',String(mode==='tour'));
      tour.innerHTML=TrailNature.icon(mode==='tour'?'stop':'tour')+(mode==='tour'?'停止游览':'自动游览');
    }
    function stop(){
      cancelHold();
      gate.cancel();
      if(!mode)return;
      mode='';finger=null;delay=0;
      controls.syncFromCamera();display();
    }
    function start(next){
      if(overlay.hidden||document.hidden)return;
      if(next==='tour')controls.syncFromCamera();
      path.start();
      mode=next;finger=null;delay=0;display();
      document.body.classList.add('controls-used');
      canvas.focus({preventScroll:true});
    }
    tour.onclick=()=>{
      const enabled=mode==='tour';
      stop();
      if(!enabled)gate.check('coin',tour,()=>start('tour'));
    };
    // Give manual steering priority before the vendor pad captures the pointer.
    pad.addEventListener('pointerdown',event=>{
      if(mode==='walk'){event.stopImmediatePropagation();return;}
      const wasMoving=!!mode;
      stop();
      if(wasMoving)return;
      const rect=pad.getBoundingClientRect();
      // Use the physical centre so the same gesture works after a CSS quarter turn.
      if(Math.hypot(event.clientX-rect.left-rect.width/2,event.clientY-rect.top-rect.height/2)<=rect.width*.12)arm(event);
    },true);
    document.getElementById('settings-toggle')?.addEventListener('click',stop,true);
    document.addEventListener('keydown',e=>{
      if(e.code==='KeyE')skipTap=false;
      if(/^(Key[WASD]|Arrow\w+)$/.test(e.code)&&!overlay.hidden)document.body.classList.add('controls-used');
      if(/^(Key[WASD]|Arrow\w+|Escape)$/.test(e.code))stop();
    },true);
    canvas.addEventListener('pointerdown',e=>{
      if(mode==='walk')return;
      skipTap=!!mode&&e.pointerType==='mouse'&&!TrailScreen.touch;
      document.body.classList.add('controls-used');
      if(!mode){
        gate.cancel();
        arm(e);
        return;
      }
      if(e.pointerType==='mouse'&&!TrailScreen.touch){stop();return;}
      if(finger!==null)return;
      // The controller uses its own yaw/pitch while dragging. Start at the
      // current guided angle so taking over never snaps to an old direction.
      controls.syncFromCamera();
      path.resetView();
      finger=e.pointerId;
    },true);
    for(const type of ['pointerup','pointercancel','lostpointercapture']){
      canvas.addEventListener(type,e=>{
        if(e.pointerId===finger){finger=null;delay=.95;}
      });
    }
    window.addEventListener('blur',stop);
    window.addEventListener('pagehide',stop);
    document.addEventListener('visibilitychange',()=>{if(document.hidden)stop();});
    return {stop,interact(point){
      if(skipTap)return true;
      // The locked desktop view reports its centre on press. Wait until
      // release so the same button can still start a long walk.
      if(hold&&canvas.classList.contains('first-person-looking')){hold.aim=point;return true;}
      return tap(point);
    },update(dt){
      if(overlay.hidden){if(hold||mode)stop();return false;}
      if(!mode)return !!hold;
      delay=Math.max(0,delay-dt);
      const follow=finger!==null?0:1-Gorge.smooth(0,.65,delay);
      path.move(dt,follow,mode==='tour');
      return true;
    }};
  };
})();
