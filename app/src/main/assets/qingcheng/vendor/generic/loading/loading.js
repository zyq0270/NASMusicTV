(() => {
  'use strict';

  function create(container, {stages, title = '正在加载…'}) {
    const doc = container.ownerDocument;
    const status = doc.createElement('p');
    status.className = 'generic-loading__status';
    status.setAttribute('role', 'status');
    status.textContent = container.hasAttribute('data-page-title') ? doc.title : title;

    const list = doc.createElement('dl');
    list.className = 'generic-loading__stages';
    list.setAttribute('aria-label', '各部分加载进度');
    const rows = new Map();
    for (const {id, label} of stages) {
      if (typeof id !== 'string' || !id || rows.has(id)) {
        throw new TypeError('加载阶段需要使用非空且唯一的 id');
      }
      const term = doc.createElement('dt');
      term.textContent = label;
      const value = doc.createElement('dd');
      value.textContent = '0%';
      rows.set(id, value);
      list.append(term, value);
    }

    container.classList.add('generic-loading');
    container.replaceChildren(status, list);
    container.hidden = false;
    let settled = false;

    function stage(id) {
      const row = rows.get(id);
      if (!row) throw new RangeError('未知加载阶段 · ' + id);
      return row;
    }

    function update(id, completed, total = 1) {
      if (settled) return;
      const row = stage(id);
      if (!Number.isFinite(completed) || !Number.isFinite(total) || total <= 0) {
        throw new RangeError('加载进度需要有限数值，且总量需大于零');
      }
      const scaled = completed * 100;
      const percent = Number.isFinite(scaled) ? scaled / total : (completed / total) * 100;
      const value = (completed >= total ? 100 : Math.max(0, Math.min(99, Math.floor(percent)))) + '%';
      if (row.textContent !== value) row.textContent = value;
    }

    function finish() {
      if (settled) return;
      settled = true;
      for (const row of rows.values()) row.textContent = '100%';
      container.hidden = true;
    }

    function fail(error) {
      if (settled) return;
      settled = true;
      const message = error?.message ?? error;
      status.textContent = message ? '加载失败 · ' + message : '加载失败';
    }

    async function watchScripts(id, selector = 'script[defer][src]') {
      stage(id);
      if (doc.readyState !== 'loading') {
        throw new Error('请在解析 HTML 时开始监听延迟脚本');
      }
      // Validate the selector now. Count the scripts only once HTML parsing has finished.
      doc.querySelector(selector);

      return new Promise((resolve, reject) => {
        const events = new AbortController();
        const options = {capture: true, signal: events.signal};
        let loaded = 0, total;
        function track(event) {
          const script = event.target;
          if (script.tagName !== 'SCRIPT' || !script.matches(selector)) return;
          if (event.type === 'error') {
            events.abort();
            reject(new Error('程序脚本加载失败 · ' + script.getAttribute('src')));
            return;
          }
          total ??= doc.querySelectorAll(selector).length;
          update(id, ++loaded, total);
          if (loaded === total) {
            events.abort();
            resolve();
          }
        }
        doc.addEventListener('load', track, options);
        doc.addEventListener('error', track, options);
        doc.addEventListener('DOMContentLoaded', () => {
          events.abort();
          if (doc.querySelector(selector)) {
            reject(new Error('未收到所选程序脚本的全部加载事件'));
          } else {
            update(id, 1);
            resolve();
          }
        }, {once: true, signal: events.signal});
      });
    }

    return {update, finish, fail, watchScripts};
  }

  window.GenericLoading = {create};
})();
