(function () {
  if (window.__wf) return;
  var SEL = 'a[href],button,input,select,textarea,[role="button"],[tabindex]:not([tabindex="-1"])';
  var current = null;

  var style = document.createElement('style');
  style.textContent =
    '.wf-focus{outline:4px solid #22d3ee!important;outline-offset:2px;transform:scale(1.08);' +
    'transition:transform .12s;position:relative;z-index:9999}';
  document.head.appendChild(style);

  function dialog() {
    var all = document.querySelectorAll('dialog[open],[role="dialog"],[aria-modal="true"]');
    for (var i = all.length - 1; i >= 0; i--) {
      // Solo cuenta si se ve y tiene algo que enfocar.
      if (visible(all[i]) && Array.prototype.some.call(all[i].querySelectorAll(SEL), visible)) return all[i];
    }
    return null;
  }
  function visible(e) {
    var r = e.getBoundingClientRect(), s = getComputedStyle(e);
    return r.width > 4 && r.height > 4 && s.visibility !== 'hidden' && s.display !== 'none' && !e.disabled;
  }
  function items() {
    return Array.prototype.filter.call((dialog() || document).querySelectorAll(SEL), visible);
  }
  function center(e) {
    var r = e.getBoundingClientRect();
    return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
  }
  function focus(e) {
    if (current) current.classList.remove('wf-focus');
    current = e;
    e.classList.add('wf-focus');
    e.scrollIntoView({ block: 'center', inline: 'nearest' });
  }
  function valid() {
    return current && current.isConnected && visible(current) && (!dialog() || dialog().contains(current));
  }
  function first() {
    return items().filter(function (e) {
      var c = center(e);
      return c.x > 0 && c.y > 0 && c.x < innerWidth && c.y < innerHeight;
    })[0];
  }

  window.__wf = {
    move: function (dir) {
      if (!valid()) { var f = first(); if (f) focus(f); return; }
      var from = center(current), best = null, score = Infinity;
      items().forEach(function (e) {
        if (e === current) return;
        var c = center(e), dx = c.x - from.x, dy = c.y - from.y;
        var main = dir === 'left' ? -dx : dir === 'right' ? dx : dir === 'up' ? -dy : dy;
        var side = dir === 'left' || dir === 'right' ? Math.abs(dy) : Math.abs(dx);
        if (main < 5) return;
        var s = main + side * 3;
        if (s < score) { score = s; best = e; }
      });
      if (best) focus(best);
      else if (dir === 'up' || dir === 'down') scrollBy(0, dir === 'up' ? -300 : 300);
    },
    point: function () {
      if (!valid()) return null;
      var c = center(current), v = window.visualViewport;
      return { x: c.x / (v ? v.width : innerWidth), y: c.y / (v ? v.height : innerHeight) };
    },
    back: function () {
      var d = dialog();
      if (!d) return false;
      var b = d.querySelector('[aria-label*="close" i],[aria-label*="cerrar" i],[data-dismiss],.close');
      if (!b) return false;
      b.click();
      return true;
    }
  };
})();
