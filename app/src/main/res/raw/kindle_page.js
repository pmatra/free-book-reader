(() => {
  if (location.origin !== 'https://read.amazon.com' ||
      (!new URLSearchParams(location.search).get('asin') &&
       !/^\/reader(?:\/|$)/.test(location.pathname))) return {state:'library'};

  const parts = [];
  let characters = 0;
  const excluded = 'script,style,noscript,input,textarea,select,button,nav,header,footer,[aria-hidden="true"],[role="button"],[role="dialog"]';
  const intersect = (a,b) => ({left:Math.max(a.left,b.left),top:Math.max(a.top,b.top),
      right:Math.min(a.right,b.right),bottom:Math.min(a.bottom,b.bottom)});
  const inside = (a,b) => a.right > b.left && a.left < b.right && a.bottom > b.top && a.top < b.bottom;

  function collect(doc, bounds, depth) {
    if (!doc.body || depth > 4 || characters >= 12000) return;
    const walker = doc.createTreeWalker(doc.body, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
    for (let node; (node = walker.nextNode()) && characters < 12000;) {
      const element = node.nodeType === Node.ELEMENT_NODE ? node : node.parentElement;
      if (!element || element.closest(excluded)) continue;
      if (element === node && element.tagName !== 'IFRAME') continue;
      const style = doc.defaultView.getComputedStyle(element);
      if (style.visibility !== 'visible' || style.display === 'none' || !element.getClientRects().length) continue;
      if (element === node) {
        const rect = element.getBoundingClientRect();
        if (!inside(rect,bounds)) continue;
        try {
          const clip = intersect(rect,bounds);
          if (element.contentDocument) collect(element.contentDocument, {
            left:clip.left-rect.left, top:clip.top-rect.top,
            right:clip.right-rect.left, bottom:clip.bottom-rect.top
          }, depth+1);
        } catch (_) {}
        continue;
      }
      if (!node.data.trim()) continue;
      const range = doc.createRange();
      range.selectNodeContents(node);
      if (![...range.getClientRects()].some(box => inside(box,bounds))) continue;
      const words = [];
      for (const word of node.data.matchAll(/\S+/g)) {
        range.setStart(node,word.index);
        range.setEnd(node,word.index + word[0].length);
        if ([...range.getClientRects()].some(box => inside(box,bounds))) words.push(word[0]);
      }
      const text = words.join(' ').slice(0,12000-characters);
      if (text) {
        parts.push(text);
        characters += text.length + 1;
      }
    }
  }
  const selection = getSelection();
  const selected = selection && selection.anchorNode &&
      !selection.anchorNode.parentElement?.closest(excluded) ? selection.toString().trim() : '';
  if (selected) return {state:'text', text:selected.slice(0,12000)};
  collect(document,{left:0,top:0,right:innerWidth,bottom:innerHeight},0);
  const text = parts.join(' ').trim();
  return text.length >= 40 ? {state:'text',text} : {state:'unavailable'};
})();
