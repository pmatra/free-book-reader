(turnPage => {
  const documents = [document];
  for (let i = 0; i < documents.length && i < 12; i++) {
    for (const frame of documents[i].querySelectorAll('iframe')) {
      if (frame.getBoundingClientRect().height < 1) continue;
      try {
        if (frame.contentDocument && !documents.includes(frame.contentDocument)) documents.push(frame.contentDocument);
      } catch (_) {}
    }
  }
  const readerChrome = 'ion-footer.reader-footer, .fixed-book-title, .top-chrome__book-title, [class*="kr-chevron-container"]';
  const visible = element => [...element.getClientRects()].some(r => r.width > 0 && r.height > 0);
  const hasReader = documents.some(doc => [...doc.querySelectorAll(readerChrome)].some(visible));
  if (location.origin !== 'https://read.amazon.com' ||
      (!hasReader && !new URLSearchParams(location.search).get('asin') &&
       !/^\/(?:reader|sample)(?:\/|$)/.test(location.pathname))) return {state:'library'};

  if (turnPage) {
    const next = '[aria-label="next page" i],#kr-chevron-right, [class*="page-turn-area-right"], [class*="pageTurnAreaRight"], [class*="kr-chevron-container-right"]';
    for (const doc of documents) {
      for (const control of doc.querySelectorAll(next)) {
        if (!visible(control) || control.closest('[disabled],[aria-disabled="true"],[inert]')) continue;
        control.click();
        return {turned:true};
      }
    }
    return {turned:false};
  }

  const parts = [];
  let characters = 0;
  const excluded = 'ion-footer,ion-header,ion-toolbar,.fixed-book-title,.top-chrome__book-title,[data-testid="footer"],script,style,noscript,input,textarea,select,button,nav,header,footer,[aria-hidden="true"],[role="button"],[role="dialog"]';
  const intersect = (a,b) => ({left:Math.max(a.left,b.left),top:Math.max(a.top,b.top),
      right:Math.min(a.right,b.right),bottom:Math.min(a.bottom,b.bottom)});
  const inside = (a,b) => a.right > b.left && a.left < b.right && a.bottom > b.top && a.top < b.bottom;

  // Read Aloud's Kindle adapter identifies image-backed pages by this reader element.
  // Crop to loaded, visible pixels and pass the result to the device's OCR engine.
  function pageImage(doc, bounds, depth) {
    const images = Array.from(doc.querySelectorAll('.kg-full-page-img > img'));
    function area(img) {
      const clip = intersect(bounds, img.getBoundingClientRect());
      return Math.max(0, clip.right - clip.left) * Math.max(0, clip.bottom - clip.top);
    }
    for (const img of images.sort((a,b) => area(b) - area(a))) {
      if (!img.complete || !img.naturalWidth || !img.naturalHeight) continue;
      const rect = img.getBoundingClientRect();
      if (!inside(rect, bounds) || doc.defaultView.getComputedStyle(img).visibility !== 'visible') continue;
      const clip = intersect(bounds, rect);
      const xScale = img.naturalWidth / rect.width;
      const yScale = img.naturalHeight / rect.height;
      const width = (clip.right - clip.left) * xScale;
      const height = (clip.bottom - clip.top) * yScale;
      if (width < 8 || height < 8) continue;
      const scale = Math.min(1, 1600 / Math.max(width, height));
      const canvas = doc.createElement('canvas');
      canvas.width = Math.round(width * scale) || 1;
      canvas.height = Math.round(height * scale) || 1;
      try {
        const ctx = canvas.getContext('2d');
        ctx.fillStyle = 'white';
        ctx.fillRect(0, 0, canvas.width, canvas.height);
        ctx.drawImage(img, (clip.left - rect.left) * xScale, (clip.top - rect.top) * yScale,
            width, height, 0, 0, canvas.width, canvas.height);
        const url = canvas.toDataURL('image/jpeg', 0.85);
        if (url.startsWith('data:image/jpeg;base64,') && url.length < 950000) return url.split(',')[1];
      } catch (_) {
        // WebView enforces the source image's canvas access policy.
      }
    }
    if (depth < 4) {
      for (const frame of doc.querySelectorAll('iframe')) {
        const rect = frame.getBoundingClientRect();
        if (!inside(rect, bounds) || !frame.contentDocument) continue;
        const clip = intersect(bounds, rect);
        const result = pageImage(frame.contentDocument, {left:clip.left-rect.left,top:clip.top-rect.top,
          right:clip.right-rect.left,bottom:clip.bottom-rect.top}, depth+1);
        if (result) return result;
      }
    }
    return '';
  }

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
  // Font-specific character codes have no usable pronunciation in Android TTS.
  function needsScan(text) {
    const encoded = text.match(/[\uE000-\uF8FF\uFFFD]/g);
    return encoded && encoded.length >= 3 && encoded.length * 8 >= text.length;
  }
  if (selected && !needsScan(selected)) return {state:'text', text:selected.slice(0,12000)};
  const viewport = {left:0,top:0,right:innerWidth,bottom:innerHeight};
  const image = pageImage(document, viewport, 0);
  if (image) return {state:'image', image};
  collect(document,viewport,0);
  const text = parts.join(' ').trim();
  return text.length >= 40 && !needsScan(text) ? {state:'text',text} : {state:'unavailable'};
})
