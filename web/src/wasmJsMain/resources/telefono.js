// Quello che la web app chiede al browser. Si carica prima di Imbusta.
const telefono = (() => {
  const ua = navigator.userAgent;
  // L'iPad si presenta come un Mac, ma con lo schermo da toccare.
  const iphone = /iPhone|iPad|iPod/.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1);
  const installed = navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;
  const inApp = iphone && !installed && (/FBAN|FBAV|Instagram|Telegram|Line\//.test(ua) || !/Safari\//.test(ua));

  async function give(names, all, mime) {
    const files = names.map((name, i) => new File([all[i]], name, { type: mime }));
    if (navigator.maxTouchPoints > 0 && navigator.canShare && navigator.canShare({ files })) {
      try {
        await navigator.share({ files });
        return true;
      } catch (e) {
        if (e.name === 'AbortError') return false;
        // Altri errori: si prova a scaricarli.
      }
    }
    for (const file of files) {
      const link = document.createElement('a');
      link.href = URL.createObjectURL(file);
      link.download = file.name;
      document.body.append(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(link.href), 60000);
      await new Promise((next) => setTimeout(next, 300));
    }
    return true;
  }

  function pick(many, file, done) {
    document.getElementById('scelta')?.remove();
    const input = document.createElement('input');
    input.type = 'file';
    input.id = 'scelta';
    input.multiple = many;
    input.style.display = 'none';
    input.onchange = async () => {
      try {
        for (const f of input.files) file(f.name, new Int8Array(await f.arrayBuffer()));
        done(true);
      } catch (e) {
        done(false);
      }
      input.remove();
    };
    document.body.append(input);
    input.click();
  }

  function copyLink(done) {
    const link = location.origin + location.pathname;
    const old = () => {
      const field = document.createElement('textarea');
      field.value = link;
      document.body.append(field);
      field.select();
      const fine = document.execCommand('copy');
      field.remove();
      done(fine);
    };
    if (navigator.clipboard) navigator.clipboard.writeText(link).then(() => done(true), old); else old();
  }

  // Safari non rimpicciolisce la pagina quando si apre la tastiera: lo si fa qui, così il campo resta visibile.
  function fit(changed) {
    const root = document.getElementById('imbusta');
    const view = window.visualViewport;
    let full = 0, width = 0;
    const update = () => {
      if (width !== innerWidth) { width = innerWidth; full = 0; }
      const height = view ? view.height : innerHeight;
      full = Math.max(full, height);
      const open = navigator.maxTouchPoints > 0 && full - height > 150;
      root.style.height = open ? height + 'px' : '';
      root.style.top = open && view ? view.offsetTop + 'px' : '';
      root.classList.toggle('tastiera', open);
      changed(open);
    };
    (view ?? window).addEventListener('resize', update);
    view?.addEventListener('scroll', update);
    update();
  }

  // Chiede di non cancellare i dati quando lo spazio finisce.
  if (installed) navigator.storage?.persist?.().catch(() => {});
  if ('serviceWorker' in navigator && location.protocol !== 'file:') navigator.serviceWorker.register('sw.js').catch(() => {});

  return { iphone, installed, inApp, give, pick, copyLink, fit };
})();
