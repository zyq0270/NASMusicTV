window.Gorge = (() => {
  const clamp=(x,a=0,b=1)=>Math.max(a,Math.min(b,x));
  const mix=(a,b,t)=>a+(b-a)*t;
  const smooth=(a,b,x)=>{const t=clamp((x-a)/(b-a));return t*t*(3-2*t);};
  function hash(x,y,seed=0){
    let n=Math.imul(x^seed,0x85ebca6b)^Math.imul(y,0xc2b2ae35);
    n=Math.imul(n^(n>>>16),0x7feb352d);n=Math.imul(n^(n>>>15),0x846ca68b);
    return ((n^(n>>>16))>>>0)/4294967296;
  }
  function noise(x,y,seed=0){
    const i=Math.floor(x),j=Math.floor(y),a=smooth(0,1,x-i),b=smooth(0,1,y-j);
    return mix(mix(hash(i,j,seed),hash(i+1,j,seed),a),mix(hash(i,j+1,seed),hash(i+1,j+1,seed),a),b);
  }
  function random(i,seed){let n=0;return ()=>hash(i,n++,seed);}
  return {clamp,mix,smooth,noise,hash,random};
})();
