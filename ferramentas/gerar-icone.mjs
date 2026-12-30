// Gera o icone do app (vetor do Android). Rode na raiz do projeto: node ferramentas/gerar-icone.mjs
import fs from 'node:fs';
const p = (g, r, cx = 54, cy = 74) => { const a = g * Math.PI / 180; return (cx + r * Math.cos(a)).toFixed(2) + ',' + (cy + r * Math.sin(a)).toFixed(2); };
const arco = (a, b, r) => `M${p(a, r)}A${r},${r} 0,0 1 ${p(b, r)}`;
const caixa = (x, y, w, h, r) => `M${x + r},${y}H${x + w - r}A${r},${r} 0,0 1 ${x + w},${y + r}V${y + h - r}A${r},${r} 0,0 1 ${x + w - r},${y + h}H${x + r}A${r},${r} 0,0 1 ${x},${y + h - r}V${y + r}A${r},${r} 0,0 1 ${x + r},${y}Z`;
let pinos = '';
for (const y of [31.6, 38]) for (let i = 0; i < 8; i++) pinos += caixa(+(38.1 + i * 4.2).toFixed(2), y, 2.4, 3.6, .7);
const grad = (y0, y1, a, b) => ({ y0, y1, a, b });
const partes = [
  { d: 'M37.5,26.5H70.5Q72.6,26.5 73,28.5L75.6,43.5Q76,46 73.6,46H34.4Q32,46 32.4,43.5L35,28.5Q35.4,26.5 37.5,26.5Z', f: '#0A1638', s: '#A9CDFF', w: 1.8 },
  { d: pinos, f: '#C9DEFF' },
  { d: caixa(35, 45, 38, 6, 1.5), f: '#1536A0' },
  { d: caixa(31, 49, 46, 34, 7), f: grad(49, 83, '#5C93FF', '#1C4BDC') },
  { d: caixa(35.5, 53.5, 37, 25, 4), f: '#050F33' },
  { d: arco(180, 243, 14.5), s: '#A9CDFF', w: 3 },
  { d: arco(249, 306, 14.5), s: '#2F6BFF', w: 3 },
  { d: arco(312, 360, 14.5), s: '#FF3B30', w: 3 },
  { d: `M${p(205, 1.9)}L${p(294, 12.2)}L${p(25, 1.9)}Z`, f: '#FF4B3C' },
  { d: 'M51.4,74a2.6,2.6 0,1 1 5.2,0a2.6,2.6 0,1 1 -5.2,0Z', f: '#FF4B3C' }
];
const fundo = { cor0: '#12349C', cor1: '#03050B' };
const vetor = (corpo) => `<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"\n    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n${corpo}\n</vector>\n`;
const gradXml = (g) => `<aapt:attr name="android:fillColor">${g}</aapt:attr>`;
const frente = partes.map((q) => {
  const traco = q.s ? ` android:strokeColor="${q.s}" android:strokeWidth="${q.w}" android:strokeLineJoin="round"` : '';
  if (q.f?.a) return `    <path android:pathData="${q.d}">${gradXml(`<gradient android:type="linear" android:startX="54" android:endX="54" android:startY="${q.f.y0}" android:endY="${q.f.y1}" android:startColor="${q.f.a}" android:endColor="${q.f.b}" />`)}</path>`;
  return `    <path android:pathData="${q.d}"${q.f ? ` android:fillColor="${q.f}"` : ''}${traco} />`;
}).join('\n');
const tras = `    <path android:pathData="M0,0H108V108H0Z">${gradXml(`<gradient android:type="radial" android:centerX="54" android:centerY="50" android:gradientRadius="50" android:startColor="${fundo.cor0}" android:endColor="${fundo.cor1}" />`)}</path>`;
const destino = 'app/src/main/res/drawable/';
fs.writeFileSync(destino + 'ic_scanner.xml', vetor(frente));
fs.writeFileSync(destino + 'ic_scanner_fundo.xml', vetor(tras));
