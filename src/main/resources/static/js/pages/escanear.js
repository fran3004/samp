/* =====================================================================
   SAMP · Escáner de cámara (BarcodeDetector + respaldo servidor ZXing)
   ===================================================================== */
(() => {
  const video = document.getElementById('cam-video');
  const canvas = document.getElementById('cam-canvas');
  const placeholder = document.getElementById('cam-placeholder');
  const btnStart = document.getElementById('btn-cam-start');
  const btnCapture = document.getElementById('btn-cam-capture');
  const btnStop = document.getElementById('btn-cam-stop');
  if (!video || !btnStart) return;

  let stream = null;
  let scanning = false;

  function stopCamera() {
    scanning = false;
    if (stream) {
      stream.getTracks().forEach(t => t.stop());
      stream = null;
    }
    video.style.display = 'none';
    if (placeholder) placeholder.style.display = '';
    btnStart.hidden = false;
    if (btnCapture) btnCapture.hidden = true;
    if (btnStop) btnStop.hidden = true;
  }

  async function sendFrameToZxing() {
    if (!video.videoWidth || !video.videoHeight) return;
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    canvas.getContext('2d').drawImage(video, 0, 0);
    const blob = await new Promise(resolve => canvas.toBlob(resolve, 'image/jpeg', 0.9));
    if (!blob) return;

    const formData = new FormData();
    formData.append('image', blob, 'frame.jpg');
    try {
      const res = await fetch('/api/escanear/codigo', { method: 'POST', body: formData });
      const data = await res.json();
      if (data.found && data.code) {
        stopCamera();
        window.location.href = data.redirectUrl || ('/escanear?gtin=' + encodeURIComponent(data.code));
      } else {
        window.toast && window.toast(data.message || 'No se detectó código; acércalo e intenta de nuevo.', { icon: 'info' });
      }
    } catch {
      window.toast && window.toast('No se pudo analizar la captura con ZXing.', { icon: 'alert' });
    }
  }

  async function startNativeLoop() {
    if (!('BarcodeDetector' in window)) return;
    try {
      const detector = new window.BarcodeDetector({ formats: ['ean_13', 'ean_8', 'upc_a', 'code_128'] });
      while (scanning && video.readyState >= 2) {
        const barcodes = await detector.detect(video);
        if (barcodes.length > 0 && barcodes[0].rawValue) {
          stopCamera();
          window.location.href = '/escanear?gtin=' + encodeURIComponent(barcodes[0].rawValue);
          return;
        }
        await new Promise(r => setTimeout(r, 350));
      }
    } catch {
      // Si el navegador no soporta el formato nativo, queda disponible el botón ZXing.
    }
  }

  btnStart.addEventListener('click', async () => {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      window.toast && window.toast('Tu navegador no permite acceso a cámara; sube una foto del código.', { icon: 'info' });
      return;
    }
    try {
      stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
      video.srcObject = stream;
      await video.play();
      video.style.display = 'block';
      if (placeholder) placeholder.style.display = 'none';
      btnStart.hidden = true;
      if (btnCapture) btnCapture.hidden = false;
      if (btnStop) btnStop.hidden = false;
      scanning = true;
      startNativeLoop();
    } catch {
      window.toast && window.toast('Permiso de cámara denegado o sin cámara disponible.', { icon: 'alert' });
    }
  });

  if (btnCapture) btnCapture.addEventListener('click', sendFrameToZxing);
  if (btnStop) btnStop.addEventListener('click', stopCamera);
  window.addEventListener('beforeunload', stopCamera);
})();
