(function () {
  'use strict';

  // Local copies (optional, see SETUP.md) are tried first, then the CDN.
  var MATHJAX_SOURCES = [
    '/assets/mathjax/tex-svg.js',
    'https://cdn.jsdelivr.net/npm/mathjax@4/tex-svg.js'
  ];
  var HLJS_SOURCES = [
    '/assets/highlight/highlight.min.js',
    'https://cdnjs.cloudflare.com/ajax/libs/highlight.js/11.9.0/highlight.min.js'
  ];
  var MATH_REVEAL_TIMEOUT_MS = 6000;

  var root = document.getElementById('root');
  var content = document.getElementById('content');

  var token = 0;                 // generation of the message currently shown
  var mathState = 'loading';     // loading | ready | failed
  var mathWaiters = [];
  var lastReportedHeight = -1;
  var lastReportedToken = -1;
  var reportTimer = 0;

  // MathJax configuration. Kotlin already converted $...$ / $$...$$ to \( \) and \[ \], so only those
  // two delimiter pairs are enabled and a stray "$" in normal text is never treated as math.
  window.MathJax = {
    tex: {
      inlineMath: [['\\(', '\\)']],
      displayMath: [['\\[', '\\]']],
      processEscapes: true,
      processEnvironments: true
    },
    options: { enableMenu: false },
    svg: { fontCache: 'local' },
    startup: { typeset: false }
  };

  // ------------------------------------------------------------------ script loading

  function loadFirstAvailable(sources, isLoaded, onSuccess, onFailure) {
    var index = 0;
    (function tryNext() {
      if (index >= sources.length) { onFailure(); return; }
      var script = document.createElement('script');
      script.async = true;
      script.onload = function () {
        if (isLoaded()) { onSuccess(); } else { script.remove(); tryNext(); }
      };
      script.onerror = function () { script.remove(); tryNext(); };
      script.src = sources[index++];
      document.head.appendChild(script);
    })();
  }

  function setMathState(state) {
    mathState = state;
    var waiters = mathWaiters;
    mathWaiters = [];
    for (var i = 0; i < waiters.length; i++) { waiters[i](); }
  }

  function whenMathSettled(callback) {
    if (mathState === 'loading') { mathWaiters.push(callback); } else { callback(); }
  }

  loadFirstAvailable(
    MATHJAX_SOURCES,
    function () {
      return !!(window.MathJax && window.MathJax.startup && window.MathJax.startup.promise);
    },
    function () {
      window.MathJax.startup.promise.then(
        function () { setMathState('ready'); },
        function (err) { console.warn('MathJax startup failed: ' + err); setMathState('failed'); }
      );
    },
    function () { console.warn('MathJax could not be loaded (local or CDN)'); setMathState('failed'); }
  );

  loadFirstAvailable(
    HLJS_SOURCES,
    function () { return !!window.hljs; },
    function () { highlightAll(); },
    function () { console.warn('highlight.js could not be loaded; code is shown without colours'); }
  );

  // ------------------------------------------------------------------ height reporting

  function reportHeight() {
    reportTimer = 0;
    var height = Math.ceil(root.getBoundingClientRect().height);
    if (height === lastReportedHeight && token === lastReportedToken) { return; }
    lastReportedHeight = height;
    lastReportedToken = token;
    if (window.LearnFlow && typeof window.LearnFlow.onHeight === 'function') {
      window.LearnFlow.onHeight(token, height);
    }
  }

  function scheduleReport() {
    if (reportTimer) { return; }
    reportTimer = setTimeout(reportHeight, 30);
  }

  if (window.ResizeObserver) {
    new ResizeObserver(scheduleReport).observe(root);
  }
  window.addEventListener('load', scheduleReport);
  window.addEventListener('resize', scheduleReport);

  // ------------------------------------------------------------------ enhancements

  function enhanceTables() {
    var tables = content.querySelectorAll('table');
    for (var i = 0; i < tables.length; i++) {
      var table = tables[i];
      var parent = table.parentNode;
      if (parent && parent.classList && parent.classList.contains('table-wrap')) { continue; }
      var wrap = document.createElement('div');
      wrap.className = 'table-wrap';
      parent.insertBefore(wrap, table);
      wrap.appendChild(table);
    }
  }

  function copyCode(text, button) {
    var done = function () {
      button.textContent = 'Copied';
      setTimeout(function () { button.textContent = 'Copy'; }, 1600);
    };
    if (window.LearnFlow && typeof window.LearnFlow.copyText === 'function') {
      try { window.LearnFlow.copyText(text); done(); return; } catch (e) { /* fall through */ }
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done, function () {});
    }
  }

  function languageOf(codeElement) {
    var match = /language-([\w+#.-]+)/.exec(codeElement.className || '');
    return match ? match[1].toLowerCase() : '';
  }

  function enhanceCode() {
    var codes = content.querySelectorAll('pre > code');
    for (var i = 0; i < codes.length; i++) {
      var code = codes[i];
      var pre = code.parentNode;
      if (pre.parentNode && pre.parentNode.classList.contains('code-block')) { continue; }

      var wrap = document.createElement('div');
      wrap.className = 'code-block';

      var head = document.createElement('div');
      head.className = 'code-head';
      var label = document.createElement('span');
      label.textContent = languageOf(code) || 'code';
      var button = document.createElement('button');
      button.type = 'button';
      button.className = 'code-copy';
      button.textContent = 'Copy';
      (function (codeElement, copyButton) {
        copyButton.addEventListener('click', function () {
          copyCode(codeElement.textContent, copyButton);
        });
      })(code, button);

      head.appendChild(label);
      head.appendChild(button);
      pre.parentNode.insertBefore(wrap, pre);
      wrap.appendChild(head);
      wrap.appendChild(pre);
    }
    highlightAll();
  }

  function highlightAll() {
    if (!window.hljs) { return; }
    var codes = content.querySelectorAll('pre > code');
    for (var i = 0; i < codes.length; i++) {
      var code = codes[i];
      if (code.getAttribute('data-hl')) { continue; }
      code.setAttribute('data-hl', '1');
      var lang = languageOf(code);
      if (lang && window.hljs.getLanguage(lang)) {
        try { window.hljs.highlightElement(code); } catch (e) { /* keep plain text */ }
      }
    }
    scheduleReport();
  }

  function enhanceImages() {
    var images = content.querySelectorAll('img');
    for (var i = 0; i < images.length; i++) {
      (function (img) {
        img.referrerPolicy = 'no-referrer';
        img.addEventListener('error', function () {
          var fallback = document.createElement('span');
          fallback.className = 'img-fail';
          fallback.textContent = img.alt ? '[' + img.alt + ']' : '[image unavailable]';
          if (img.parentNode) { img.parentNode.replaceChild(fallback, img); }
          scheduleReport();
        });
      })(images[i]);
    }
  }

  // ------------------------------------------------------------------ math

  function typeset(currentToken) {
    if (mathState !== 'ready' || !window.MathJax || !window.MathJax.typesetPromise) {
      return Promise.resolve();
    }
    // Serialise typesetting on MathJax's own promise chain, as the MathJax docs recommend.
    window.MathJax.startup.promise = window.MathJax.startup.promise
      .then(function () {
        if (currentToken !== token) { return null; }
        return window.MathJax.typesetPromise([content]);
      })
      .catch(function (err) { console.warn('MathJax typeset error: ' + err); });
    return window.MathJax.startup.promise;
  }

  function clearMath() {
    if (mathState === 'ready' && window.MathJax && window.MathJax.typesetClear) {
      try { window.MathJax.typesetClear(); } catch (e) { /* ignore */ }
    }
  }

  // ------------------------------------------------------------------ public API (called from Kotlin)

  function setContent(newToken, html, hasMath) {
    token = newToken;
    clearMath();
    content.innerHTML = html; // already sanitized by jsoup in Kotlin
    enhanceTables();
    enhanceCode();
    enhanceImages();

    var waitForMath = !!hasMath && mathState !== 'failed';
    content.classList.toggle('pending', waitForMath); // hide raw TeX until typeset

    reportHeight();

    if (!hasMath) { return; }

    var currentToken = newToken;
    setTimeout(function () {
      if (currentToken === token) { content.classList.remove('pending'); scheduleReport(); }
    }, MATH_REVEAL_TIMEOUT_MS);

    whenMathSettled(function () {
      if (currentToken !== token) { return; }
      typeset(currentToken).then(function () {
        if (currentToken !== token) { return; }
        content.classList.remove('pending');
        scheduleReport();
      });
    });
  }

  function clear() {
    clearMath();
    content.classList.remove('pending');
    content.innerHTML = '';
    scheduleReport();
  }

  window.LF = { setContent: setContent, clear: clear };
})();