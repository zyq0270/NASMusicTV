(() => {
'use strict';
const radius = 0.145;
const dragThreshold = 6;
const defaultWalkSpeed = 1.45;
const movementKeys = new Set([
  'KeyW', 'KeyA', 'KeyS', 'KeyD', 'ArrowUp', 'ArrowLeft', 'ArrowDown', 'ArrowRight', 'ShiftLeft', 'ShiftRight',
]);
const center = Object.freeze({ x: 0, y: 0 });

function createFirstPersonControls({
  camera, canvas, mount = canvas.parentElement,
  canWalk = () => true, onChange = () => {}, onInteract, getInteractionLabel, showCrosshair = true,
  walkSpeed = defaultWalkSpeed, runSpeed, eyeHeight = 1.48,
  lookSensitivity = 0.0027, maxPitch = 1.43, maxDelta = 0.05, arrowTurnSpeed = 0,
  getGroundHeight, bobAmplitude = 0, bobSpeedLimit = Infinity, hud, mouseWalk,
}) {
  function checkSpeed(speed) {
    if (!Number.isFinite(speed) || speed <= 0) throw new RangeError('步行速度需要是正数。');
  }
  function setWalkSpeed(speed) {
    checkSpeed(speed);
    walkSpeed = speed;
  }
  function setRunSpeed(speed) {
    checkSpeed(speed);
    runSpeed = speed;
  }
  checkSpeed(walkSpeed);
  if (runSpeed !== undefined) checkSpeed(runSpeed);
  const document = canvas.ownerDocument;
  const view = document.defaultView;
  const touchPointer = view.matchMedia(view.navigator.maxTouchPoints > 0
    ? '(pointer: coarse), (pointer: none)' : '(pointer: coarse)');
  const listeners = new view.AbortController();
  const options = { signal: listeners.signal };
  const keys = new Set();
  let yaw = 0, pitch = 0, drag, padPointer;
  let stickX = 0, stickY = 0;
  let stride = 0;
  let touchMode = false, containerTouch = false, screenRotated = false;
  let lockRequested = false, boundedLook = false;
  let atPreset = true, disposed = false;
  let enabled = true;
  let started = false;
  let promptNeedsUpdate = false;
  let movementMode;
  let mouseWalking = false;

  let overlay, prompt, help, pad;
  const start = hud?.start;
  if (hud) {
    ({ prompt, help, pad } = hud);
  } else {
    overlay = document.createElement('div');
    overlay.className = 'first-person-overlay';
    overlay.innerHTML = `
      <span class="first-person-crosshair" aria-hidden="true"></span>
      <button class="first-person-prompt" type="button" hidden></button>
      <span class="first-person-help"></span>
      <div class="first-person-pad" aria-label="触屏移动" hidden><span></span></div>`;
    let crosshair;
    [crosshair, prompt, help, pad] = overlay.children;
    crosshair.hidden = !showCrosshair;
    mount.append(overlay);
  }
  const promptLabel = hud?.promptLabel ?? prompt;
  const knob = pad.firstElementChild;

  const tabIndex = canvas.getAttribute('tabindex');
  if (tabIndex === null) canvas.tabIndex = 0;
  canvas.classList.add('first-person-canvas');

  function locked() {
    return document.pointerLockElement === canvas;
  }

  function touchControls() {
    return containerTouch || touchPointer.matches || touchMode;
  }

  function looking() {
    return (lockRequested && locked()) || boundedLook;
  }

  function refreshPrompt() {
    promptNeedsUpdate = false;
    if (getInteractionLabel && enabled) {
      camera.updateMatrixWorld();
      const label = getInteractionLabel(center);
      prompt.hidden = !label;
      if (label) promptLabel.textContent = hud ? label : `${label} · ${touchControls() ? '轻触操作' : 'E 操作'}`;
    } else {
      prompt.hidden = true;
    }
    if (start) start.hidden = !enabled || touchControls() || started || !prompt.hidden;
  }

  function refreshControls() {
    const active = looking();
    canvas.classList.toggle('first-person-looking', active);
    if (overlay) overlay.hidden = !enabled;
    else help.hidden = !enabled;
    pad.hidden = !enabled || !touchControls();
    refreshPrompt();
    if (!enabled) return;
    const modeHint = movementMode?.help?.(touchControls(), active);
    if (modeHint) {
      help.textContent = modeHint;
      return;
    }
    if (mouseWalk && !touchControls()) {
      help.textContent = active ? '按住左键前进 · 松开移动鼠标环顾 · Esc 释放鼠标'
        : '按住左键沿山路走 · 松开移动鼠标环顾';
      return;
    }
    const interactionHint = onInteract ? (touchControls() ? ' · 轻触操作' : ' · E 操作') : '';
    const lookHint = active ? 'WASD 移动 · Esc 释放鼠标'
      : touchControls() ? '摇杆移动 · 滑动环顾' : '拖动环顾 · WASD 移动';
    const canRun = runSpeed === undefined || runSpeed > walkSpeed;
    const runHint = hud && !touchControls() && canRun ? ` · Shift ${hud.runLabel ?? '快步'}` : '';
    help.textContent = lookHint + runHint + interactionHint;
  }

  function startWalking() {
    if (!start || started) return;
    started = true;
    refreshPrompt();
  }

  function stopWalking() {
    if (!start) return;
    started = false;
    start.textContent = hud.resumeLabel ?? '继续漫游';
  }

  function interact(point) {
    if (!enabled || !onInteract) return false;
    camera.updateMatrixWorld();
    const handled = onInteract(point) === true;
    if (handled) {
      refreshPrompt();
      onChange();
    }
    return handled;
  }

  function setRotation() {
    camera.rotation.set(pitch, yaw, 0, 'YXZ');
    promptNeedsUpdate = true;
    onChange();
  }

  function turn(dx, dy) {
    if (!dx && !dy) return;
    yaw -= dx * lookSensitivity;
    pitch = Math.max(-maxPitch, Math.min(maxPitch, pitch - dy * lookSensitivity));
    setRotation();
  }

  function pointOnElement(event, element) {
    const rect = element.getBoundingClientRect();
    // Invert the clockwise quarter turn to get the element’s landscape coordinates.
    return screenRotated
      ? { x: event.clientY - rect.top, y: rect.right - event.clientX, width: rect.height, height: rect.width }
      : { x: event.clientX - rect.left, y: event.clientY - rect.top, width: rect.width, height: rect.height };
  }

  function clearDrag() {
    const pointer = drag?.id;
    drag = undefined;
    if (pointer !== undefined && canvas.hasPointerCapture(pointer)) canvas.releasePointerCapture(pointer);
  }

  function clearPad() {
    const pointer = padPointer;
    padPointer = undefined;
    stickX = stickY = 0;
    knob.style.transform = '';
    if (pointer !== undefined && pad.hasPointerCapture(pointer)) pad.releasePointerCapture(pointer);
  }

  function resetInput() {
    clearDrag();
    clearPad();
    keys.clear();
    mouseWalking = false;
    movementMode?.stop?.();
  }

  function releaseLook() {
    if (lockRequested || boundedLook) stopWalking();
    lockRequested = boundedLook = false;
    resetInput();
    if (locked()) document.exitPointerLock?.();
    if (!disposed) refreshControls();
  }

  function fallbackLook() {
    if (!lockRequested || locked() || disposed) return;
    lockRequested = false;
    boundedLook = !hud;
    refreshControls();
  }

  function requestLook() {
    if (lockRequested || looking()) return;
    lockRequested = true;
    if (!canvas.requestPointerLock) {
      fallbackLook();
      return;
    }
    try {
      const request = canvas.requestPointerLock();
      request?.then(() => {
        if ((disposed || !lockRequested) && locked()) document.exitPointerLock?.();
      }, fallbackLook);
    } catch {
      fallbackLook();
    }
  }

  function held(key, alternative) {
    return Number(keys.has(key) || keys.has(alternative));
  }

  function forwardInput() {
    return held('KeyW', 'ArrowUp') - held('KeyS', 'ArrowDown') - stickY;
  }

  function recoverPosition(position) {
    if (!atPreset) return false;
    atPreset = false;
    if (canWalk(position.x, position.z, radius)) return false;
    for (let ring = 1; ring <= 16; ring++) {
      const distance = ring * 0.025;
      for (let index = 0; index < 16; index++) {
        const angle = yaw + index * Math.PI / 8;
        const x = position.x - distance * Math.sin(angle);
        const z = position.z - distance * Math.cos(angle);
        if (canWalk(x, z, radius)) {
          position.x = x;
          position.z = z;
          return true;
        }
      }
    }
    return false;
  }

  function move(deltaSeconds) {
    if (arrowTurnSpeed) {
      const turnInput = held('ArrowLeft') - held('ArrowRight');
      if (turnInput) {
        yaw += turnInput * deltaSeconds * arrowTurnSpeed;
        setRotation();
      }
    }
    const side = held('KeyD', arrowTurnSpeed ? undefined : 'ArrowRight')
      - held('KeyA', arrowTurnSpeed ? undefined : 'ArrowLeft') + stickX;
    const ahead = forwardInput();
    const inputLength = Math.hypot(side, ahead);
    const position = camera.position;
    let moved = false;
    if (inputLength) {
      const speed = held('ShiftLeft', 'ShiftRight') ? (runSpeed ?? walkSpeed * (2.18 / defaultWalkSpeed)) : walkSpeed;
      const distance = speed * deltaSeconds / Math.max(1, inputLength);
      const steps = Math.max(1, Math.ceil(distance * inputLength / 0.055));
      const dx = distance * (side * Math.cos(yaw) - ahead * Math.sin(yaw)) / steps;
      const dz = distance * (-side * Math.sin(yaw) - ahead * Math.cos(yaw)) / steps;
      moved = recoverPosition(position);
      for (let step = 0; step < steps; step++) {
        if (dx && canWalk(position.x + dx, position.z, radius)) {
          position.x += dx;
          moved = true;
        }
        if (dz && canWalk(position.x, position.z + dz, radius)) {
          position.z += dz;
          moved = true;
        }
      }
      if (bobAmplitude) stride += Math.min(distance * inputLength, bobSpeedLimit * deltaSeconds) * 2.8;
    }
    if (inputLength || getGroundHeight || bobAmplitude) {
      const bob = inputLength ? bobAmplitude * Math.sin(stride) : 0;
      const height = eyeHeight + (getGroundHeight?.(position.x, position.z) ?? 0) + bob;
      if (position.y !== height) {
        position.y = height;
        moved = true;
      }
    }
    return moved;
  }

  function update(deltaSeconds) {
    if (!(deltaSeconds > 0) || disposed || !enabled) return false;
    const dt = Math.min(maxDelta, deltaSeconds);
    let moved;
    if (mouseWalking) {
      mouseWalk.move(dt);
      readCameraAngles();
      moved = true;
    } else if (movementMode) {
      const {x,y,z} = camera.position;
      const side = held('KeyD', 'ArrowRight') - held('KeyA', 'ArrowLeft') + stickX;
      const yawDelta = movementMode.move({dt, forward:forwardInput(), side});
      if (yawDelta) {
        yaw += yawDelta;
        setRotation();
      }
      moved = Boolean(yawDelta) || x !== camera.position.x || y !== camera.position.y || z !== camera.position.z;
    } else moved = move(dt);
    const viewChanged = moved || promptNeedsUpdate;
    if (viewChanged) refreshPrompt();
    return viewChanged;
  }

  function readCameraAngles() {
    const { x, y, z, w } = camera.quaternion;
    yaw = Math.atan2(2 * (x * z + y * w), 1 - 2 * (x * x + y * y));
    pitch = Math.asin(Math.max(-1, Math.min(1, 2 * (x * w - y * z))));
  }

  function syncFromCamera() {
    readCameraAngles();
    resetInput();
    atPreset = true;
    refreshPrompt();
  }

  canvas.addEventListener('pointerdown', (event) => {
    if (!enabled || event.button !== 0 || drag) return;
    const touched = event.pointerType === 'touch';
    if (touched !== touchMode) {
      touchMode = touched;
      refreshControls();
    }
    startWalking();
    if (mouseWalk && !containerTouch && event.pointerType === 'mouse') {
      canvas.focus({ preventScroll: true });
      mouseWalk.start();
      mouseWalking = true;
      requestLook();
      return;
    }
    if (looking()) {
      if (!hud) interact(center);
      return;
    }
    canvas.focus({ preventScroll: true });
    drag = { id: event.pointerId, x: event.clientX, y: event.clientY, moved: false };
    canvas.setPointerCapture(event.pointerId);
  }, options);
  canvas.addEventListener('pointermove', (event) => {
    if (boundedLook && !containerTouch && event.pointerType === 'mouse') {
      if (!mouseWalking) turn(event.movementX, event.movementY);
      return;
    }
    if (event.pointerId !== drag?.id) return;
    const dx = event.clientX - drag.x;
    const dy = event.clientY - drag.y;
    if (!drag.moved && Math.hypot(dx, dy) < dragThreshold) return;
    drag.moved = true;
    drag.x = event.clientX;
    drag.y = event.clientY;
    if (screenRotated) turn(dy, -dx);
    else turn(dx, dy);
  }, options);
  canvas.addEventListener('pointerup', (event) => {
    if (event.pointerId !== drag?.id) return;
    const click = !drag.moved && Math.hypot(event.clientX - drag.x, event.clientY - drag.y) < dragThreshold;
    clearDrag();
    if (!click) return;
    if (!hud) {
      const { x, y, width, height } = pointOnElement(event, canvas);
      if (interact({ x: x / width * 2 - 1, y: 1 - y / height * 2 })) return;
    }
    if (event.pointerType === 'mouse' && !containerTouch && !screenRotated && (!hud || !touchControls())) requestLook();
  }, options);
  for (const type of ['pointercancel', 'lostpointercapture']) {
    canvas.addEventListener(type, (event) => {
      if (event.pointerId === drag?.id) clearDrag();
    }, options);
  }
  if (mouseWalk) {
    view.addEventListener('mouseup', (event) => {
      if (event.button === 0) mouseWalking = false;
    }, options);
    canvas.addEventListener('pointercancel', (event) => {
      if (event.pointerType === 'mouse') mouseWalking = false;
    }, options);
  }

  document.addEventListener('pointerlockchange', () => {
    if (locked() && !lockRequested) {
      document.exitPointerLock?.();
      return;
    }
    if (!lockRequested) return;
    lockRequested = locked();
    if (!lockRequested) {
      stopWalking();
      mouseWalking = false;
    }
    boundedLook = false;
    clearDrag();
    keys.clear();
    refreshControls();
  }, options);
  document.addEventListener('pointerlockerror', fallbackLook, options);
  document.addEventListener('mousemove', (event) => {
    if (mouseWalking && !(event.buttons & 1)) mouseWalking = false;
    if (!mouseWalking && enabled && lockRequested && locked()) turn(event.movementX, event.movementY);
  }, options);
  document.addEventListener('keydown', (event) => {
    if (!enabled) return;
    if (event.code === 'Escape') {
      if (looking() || lockRequested) {
        releaseLook();
        canvas.focus({ preventScroll: true });
      }
      return;
    }
    if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey || event.isComposing
      || event.target.closest?.('input, select, textarea, button, a, [contenteditable]:not([contenteditable="false"])')) return;
    if (event.code === 'KeyE' && onInteract) {
      event.preventDefault();
      startWalking();
      if (!event.repeat) interact(center);
    }
    if (movementKeys.has(event.code)) {
      event.preventDefault();
      startWalking();
      if (!keys.has(event.code)) {
        keys.add(event.code);
        onChange();
      }
    }
  }, options);
  document.addEventListener('keyup', (event) => {
    if (keys.delete(event.code)) onChange();
  }, options);
  view.addEventListener('blur', releaseLook, options);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) releaseLook();
  }, options);
  touchPointer.addEventListener('change', () => {
    clearPad();
    refreshControls();
  }, options);

  function steer(event) {
    const point = pointOnElement(event, pad);
    const reach = point.width * 0.34;
    const x = point.x - point.width / 2;
    const y = point.y - point.height / 2;
    const distance = Math.hypot(x, y);
    const travel = Math.min(distance, reach);
    const deadZone = reach * .12;
    const strength = Math.max(0, travel - deadZone) / (reach - deadZone);
    stickX = distance ? x / distance * strength : 0;
    stickY = distance ? y / distance * strength : 0;
    knob.style.transform = `translate(${stickX * reach}px, ${stickY * reach}px)`;
    onChange();
  }

  pad.addEventListener('pointerdown', (event) => {
    if (!enabled || event.button !== 0 || padPointer !== undefined) return;
    event.preventDefault();
    startWalking();
    padPointer = event.pointerId;
    pad.setPointerCapture(padPointer);
    steer(event);
  }, options);
  pad.addEventListener('pointermove', (event) => {
    if (event.pointerId === padPointer) steer(event);
  }, options);
  for (const type of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    pad.addEventListener(type, (event) => {
      if (event.pointerId !== padPointer) return;
      clearPad();
      onChange();
    }, options);
  }
  prompt.addEventListener('click', () => {
    interact(center);
    if (enabled) canvas.focus({ preventScroll: true });
  }, options);
  start?.addEventListener('click', () => {
    if (!enabled) return;
    startWalking();
    canvas.focus({ preventScroll: true });
    if (!touchControls()) requestLook();
  }, options);

  syncFromCamera();
  refreshControls();
  return {
    update,
    resetInput,
    setWalkSpeed,
    setRunSpeed,
    setMovementMode(mode) {
      if (disposed || movementMode === mode) return;
      movementMode?.stop?.();
      movementMode = mode;
      syncFromCamera();
      refreshControls();
    },
    setScreenRotated(active) {
      if (screenRotated === active || disposed) return;
      screenRotated = active;
      releaseLook();
    },
    setTouchControls(active) {
      if (containerTouch === active || disposed) return;
      containerTouch = active;
      if (!touchControls()) clearPad();
      refreshControls();
    },
    setEnabled(active, { keepPointerLock = false } = {}) {
      if (disposed) return;
      if (enabled === active) {
        if (!active && !keepPointerLock && locked()) releaseLook();
        return;
      }
      enabled = active;
      if (enabled) {
        syncFromCamera();
        refreshControls();
      } else if (keepPointerLock && locked()) {
        resetInput();
        refreshControls();
      } else releaseLook();
    },
    syncFromCamera,
    syncView:readCameraAngles,
    dispose() {
      if (disposed) return;
      disposed = true;
      releaseLook();
      listeners.abort();
      overlay?.remove();
      canvas.classList.remove('first-person-canvas', 'first-person-looking');
      if (tabIndex === null) canvas.removeAttribute('tabindex');
    },
  };
}

Object.assign(window.TrailVendor ||= {}, {createFirstPersonControls});
})();
