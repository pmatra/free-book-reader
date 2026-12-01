(saved => {
  if (location.origin !== 'https://read.amazon.com') return {};
  const docs = [document];
  for (const frame of document.querySelectorAll('iframe')) {
    try {
      if (frame.clientHeight && frame.contentDocument) docs.push(frame.contentDocument);
    } catch (_) {}
  }
  const clean = value => (value || '').replace(/\s+/g, ' ').trim().slice(0, 250);
  const valid = id => /^[A-Z0-9]{10}$/i.test(id || '');
  function metadata(selector) {
    for (const doc of docs) {
      const node = doc.querySelector(selector);
      if (node) return clean(node.content || node.textContent);
    }
    return '';
  }
  let asin = '';
  for (const doc of docs) {
    const url = new URL(doc.URL);
    const id = url.searchParams.get('asin') || url.pathname.match(/\/reader\/([A-Z0-9]{10})(?:\/|$)/i)?.[1];
    if (valid(id)) { asin = id.toUpperCase(); break; }
  }
  if (!asin) {
    const books = [];
    for (const doc of docs) {
      for (const node of doc.querySelectorAll('[id^="title-"],img[id^="cover-"]')) {
        const id = node.id.slice(6);
        if (!valid(id)) continue;
        const title = clean(doc.getElementById('title-' + id)?.textContent);
        if (title) books.push({id:id.toUpperCase(),title,
          author:clean(doc.getElementById('author-' + id)?.textContent)});
      }
    }
    return {books};
  }

  let label = '', distance = Infinity, target = null;
  for (const doc of docs) {
    const height = doc.defaultView.innerHeight;
    for (const node of doc.querySelectorAll('[data-testid="footer"],.footer-label,[class*="position-label"],ion-footer')) {
      const text = clean(node.innerText);
      if (text.length > 80 || !/\d\s*(?:of|\/)\s*\d|(?:loc(?:ation)?\.?|page)\s*\d|\d\s*%/i.test(text)) continue;
      const rect = node.getBoundingClientRect();
      if (!rect.height) continue;
      if (saved && asin === saved.id && text === saved.label) target = node;
      if (rect.bottom <= 0 || rect.top >= height) continue;
      const score = Math.abs(height - rect.bottom);
      if (score < distance) { distance = score; label = text; }
    }
  }
  if (target && label !== saved.label) target.scrollIntoView({block:'end',behavior:'instant'});
  return {id:asin,title:metadata('.fixed-book-title,.top-chrome__book-title'),
    author:metadata('.fixed-book-author,.top-chrome__book-author,meta[name="author"]'),label};
})
