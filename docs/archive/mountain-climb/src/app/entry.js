(() => {
  // Rotate the page itself so portrait WebViews work without fullscreen permissions.
  const coarse=matchMedia('(any-pointer: coarse), (pointer: coarse)');
  const root=document.documentElement;
  root.classList.toggle('trail-player',location.hash!=='#models'||!document.getElementById('models'));
  const orientationKey='qingcheng-orientation';
  const screenButton=document.createElement('button');
  screenButton.type='button';
  screenButton.id='trail-orientation';
  screenButton.innerHTML='<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="6.5" y="3" width="11" height="18" rx="2.5"/><path d="M11 18h2M2 12a10 10 0 0 1 2-6m16 12a10 10 0 0 0 2-6"/></svg><span></span>';
  document.getElementById('tools').prepend(screenButton);
  let preferPortrait=false;
  try{preferPortrait=localStorage.getItem(orientationKey)==='portrait';}catch{}
  let container,requestMode,lastTouch,lastRotation,logicalWidth,logicalHeight;
  const preference=()=>preferPortrait?'portrait':'landscape';
  function orient(){
    // Measure the untransformed viewport. The rotated canvas can keep its old
    // dimensions when the WebView and the CSS quarter turn change together.
    const w=root.clientWidth||window.innerWidth,h=root.clientHeight||window.innerHeight;
    if(!w||!h)return;
    const touch=coarse.matches||navigator.maxTouchPoints>0||!!container;
    const vertical=h>w;
    const useContainer=container&&(container.height>container.width)===vertical;
    const width=useContainer?container.width:w,height=useContainer?container.height:h;
    const mobile=touch||vertical&&w<=768;
    screenButton.hidden=!mobile;
    screenButton.lastElementChild.textContent=preferPortrait?'横屏':'竖屏';
    screenButton.setAttribute('aria-label',preferPortrait?'切换到横屏':'切换到竖屏');
    screenButton.dataset.target=preferPortrait?'landscape':'portrait';
    const rotate=mobile && vertical!==preferPortrait;
    const nextWidth=rotate?height:width,nextHeight=rotate?width:height;
    root.style.setProperty('--trail-w',width+'px');
    root.style.setProperty('--trail-h',height+'px');
    root.classList.toggle('trail-mobile',mobile);
    root.classList.toggle('trail-rotated',rotate);
    root.classList.toggle('trail-portrait',nextHeight>nextWidth);
    const inset=(edge)=>Number(root.style.getPropertyValue('--inset-'+edge).replace('px',''))||0;
    const usableHeight=nextHeight-(rotate?inset('left')+inset('right'):inset('top')+inset('bottom'));
    const usableWidth=nextWidth-(rotate?inset('top')+inset('bottom'):inset('left')+inset('right'));
    root.classList.toggle('trail-compact',usableHeight<330||usableWidth<360);
    root.classList.toggle('trail-short',usableHeight<265&&usableWidth>=460);
    // A native rotation can replace CSS rotation without changing canvas size.
    // In that case ResizeObserver alone would leave touch axes reversed.
    if(lastRotation!==rotate||lastTouch!==mobile||logicalWidth!==nextWidth||logicalHeight!==nextHeight){
      logicalWidth=nextWidth;logicalHeight=nextHeight;
      lastRotation=rotate;lastTouch=mobile;
      window.dispatchEvent(new Event('trail-layout'));
    }
  }
  window.TrailScreen={
    get touch(){return lastTouch;},
    get width(){return logicalWidth;},
    get height(){return logicalHeight;},
    setModeHandler(handler){requestMode=handler;handler(preference());},
    update(state){
      const {width,height}=state?.viewport||{};
      if(!(width>0&&height>0))return;
      container={width,height};
      const style=document.documentElement.style;
      for(const side of ['top','right','bottom','left']){
        const inset=state.safeArea?.[side];
        if(Number.isFinite(inset))style.setProperty('--inset-'+side,Math.max(0,inset)+'px');
      }
      orient();
    }
  };
  screenButton.onclick=()=>{
    preferPortrait=!preferPortrait;
    try{localStorage.setItem(orientationKey,preference());}catch{}
    orient();
    requestAnimationFrame(orient);
    requestMode?.(preference());
  };
  orient();
  window.addEventListener('resize',()=>{
    if(container)container={width:root.clientWidth,height:root.clientHeight};
    orient();
  });
  window.addEventListener('pageshow',orient);
  window.visualViewport?.addEventListener('resize',orient);
  coarse.addEventListener('change',orient);

  // BEGIN LOCAL ENTRY
  // Both entries use the same local document so saved materials also work over file://.
  loadLocalScripts(['src/app/walk.js']).catch(error => {
    document.body.hidden = false;
    document.getElementById('loading').textContent = error.message;
  });
  // END LOCAL ENTRY
})();
