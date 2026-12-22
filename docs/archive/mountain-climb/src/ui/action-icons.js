(() => {
  'use strict';
  const drawings={
    tour:'<circle cx="21.5" cy="7.5" r="3"/><path d="m2 19 8-12 5.5 8 3-4L26 19M3 22h11c5 0 4-4 .5-4H11c-1.5 0-1.5-2 0-2h2M14 26c4-1.5 9-1.5 10-4"/>',
    walk:'<circle cx="16" cy="4.5" r="2.2"/><path d="m6 15 3-5 5-2 4 5 4 1m-8-6-2 8 5 3 2 6M12 16l-2 5-5 4m18-14-2 14"/>',
    stop:'<circle cx="14" cy="14" r="11"/><path stroke-width="3" d="M11 10v8m6-8v8"/>',
    after:'<path d="M8 22a5 5 0 1 1 .7-10A7 7 0 0 1 22 14a4 4 0 0 1-.3 8zM4 8a5.5 5.5 0 0 1 9-3M2 3l1 1M8 1v1m13 3 2-2"/>',
    clear:'<circle cx="14" cy="14" r="6"/><path d="M14 2v3m0 18v3M2 14h3m18 0h3M5.5 5.5l2.1 2.1m12.8 12.8 2.1 2.1M5.5 22.5l2.1-2.1M20.4 7.6l2.1-2.1"/>',
    fog:'<path d="m3 14 7-10 6 9 4-6 5 7M2 17h14m4 0h6M7 21h17M4 25h8m4 0h4"/>',
    rain:'<path d="M7 17a5 5 0 1 1 .9-10A7 7 0 0 1 21.7 9a4 4 0 1 1 0 8zm2 4-1 3m7-3-1 5m7-5-1 3"/>'
  };
  TrailNature.icon=key=>'<svg viewBox="0 0 28 28" width="28" height="28" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+drawings[key]+'</svg>';
})();
