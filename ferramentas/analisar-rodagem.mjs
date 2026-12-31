// Abre as rodagens gravadas pelo app e monta uma pagina com a conclusao, os graficos e os momentos fora do normal.
// Uso: node analisar-rodagem.mjs rodagem.csv [outra.csv ...] [--saida pagina.html]   (aceita tambem uma pasta)
// Nada sai do computador: a pagina funciona sem internet.
import fs from 'node:fs';
import path from 'node:path';

const args = process.argv.slice(2);
const i = args.indexOf('--saida');
const saida = i >= 0 ? args.splice(i, 2)[1] : null;
const arquivos = args.flatMap((a) => fs.existsSync(a) && fs.statSync(a).isDirectory()
  ? fs.readdirSync(a).filter((f) => /^rodagem-i30-.*\.csv$/.test(f)).map((f) => path.join(a, f)) : [a]);
const faltando = arquivos.filter((a) => !fs.existsSync(a));
if (!arquivos.length || faltando.length) {
  console.error(faltando.length ? 'Não achei: ' + faltando.join(', ') : 'Uso: node analisar-rodagem.mjs rodagem.csv [outra.csv ...] [--saida pagina.html]');
  process.exit(1);
}

const seg = (t) => t.split(':').reduce((s, x) => s * 60 + +x, 0);

function ler(arquivo) {
  const linhas = fs.readFileSync(arquivo, 'utf8').split(/\r?\n/);
  const texto = linhas.filter((l) => l.startsWith('#')).map((l) => l.slice(1).replace(/^ /, ''));
  const series = {};
  for (const l of linhas) {
    const [t, sensor, v] = l.split(';');
    if (v === undefined || !Number.isFinite(+t) || t === '') continue;
    (series[sensor] ??= []).push([+t, +v]);
  }
  // A mistura que interessa e a soma das duas correcoes.
  const mistura = [];
  let curto = 0, longo = null;
  for (const [t, v, c] of [...(series.correcao_curta_pct ?? []).map((p) => [...p, 1]), ...(series.correcao_longa_pct ?? []).map((p) => [...p, 0])].sort((a, b) => a[0] - b[0])) {
    if (c) curto = v; else longo = v;
    if (longo !== null) mistura.push([t, +(curto + longo).toFixed(2)]);
  }
  const parte = (titulo) => { const a = texto.findIndex((l) => l.startsWith(titulo)); return a < 0 ? [] : texto.slice(a + 1, texto.findIndex((l, n) => n > a && l === '') >>> 0); };
  const conclusao = parte('CONCLUSÃO');
  return {
    nome: path.basename(arquivo), texto, conclusao,
    inicio: texto.find((l) => l.includes('início em'))?.split('início em ')[1] ?? '',
    duracao: texto.find((l) => l.startsWith('Duração'))?.match(/\d+:\d+/)?.[0] ?? '',
    codigos: [...new Set(texto.filter((l) => /^(Códigos de falha|Aos )/.test(l)).join(' ').match(/\b[PCBU][0-3][0-9A-F]{3}\b/g) ?? [])],
    eventos: parte('FORA DO NORMAL').filter((l) => /^\d+:\d\d /.test(l)).map((l) => [seg(l.split(' ')[0]), l]),
    series: { ...series, mistura }
  };
}

const rodagens = arquivos.map(ler).sort((a, b) => a.nome < b.nome ? -1 : 1);

function pagina(rodagens) {
  const paineis = [
    { titulo: 'Sondas (V)', min: 0, max: 1.1, linhas: [['sonda1_v', 'Sonda 1, antes do catalisador', 's1'], ['sonda2_v', 'Sonda 2, depois', 's2']], guias: [.45] },
    { titulo: 'Mistura, correção total (%)', min: -25, max: 25, linhas: [['mistura', '', 's1']], guias: [-10, 0, 10] },
    { titulo: 'Rotação (rpm)', min: 0, max: 6000, linhas: [['giro_rpm', '', 's1']], guias: [1500, 3400] },
    { titulo: 'Temperatura (°C)', min: 0, max: 140, linhas: [['oleo_c', 'Óleo', 's1'], ['agua_c', 'Arrefecimento', 's2']], guias: [74] },
    { titulo: 'Velocidade (km/h)', min: 0, max: 160, linhas: [['velocidade_kmh', '', 's1']], guias: [] }
  ];
  const tela = document.querySelector('main'), dica = document.querySelector('#dica');
  const css = (n) => getComputedStyle(document.body).getPropertyValue('--' + n).trim();
  const hora = (t) => String(Math.floor(t / 60)).padStart(2, '0') + ':' + String(Math.floor(t % 60)).padStart(2, '0');
  const el = (tag, texto, classe) => { const e = document.createElement(tag); if (texto) e.textContent = texto; if (classe) e.className = classe; return e; };
  const numero = (v) => v.toLocaleString('pt-BR', { maximumFractionDigits: 2 });
  let atual = null;

  const corpo = document.querySelector('#lista tbody');
  rodagens.forEach((r, n) => {
    const tr = el('tr');
    const b = el('button', r.inicio || r.nome); b.onclick = () => abrir(n);
    const td = el('td'); td.append(b);
    tr.append(td, el('td', r.duracao), el('td', r.codigos.join(', ') || 'nenhum'), el('td', r.conclusao[0] ?? 'Arquivo sem relatório'));
    corpo.append(tr);
  });

  function abrir(n) {
    const r = rodagens[n];
    [...corpo.children].forEach((tr, k) => tr.classList.toggle('aqui', k === n));
    const fim = Math.max(1, ...Object.values(r.series).map((s) => s.at(-1)?.[0] ?? 0));
    atual = { r, fim, de: 0, ate: fim, cursor: null };
    tela.replaceChildren();
    tela.append(el('h2', r.conclusao[0] ?? r.nome));
    // A causa principal e o que conferir ficam abertos; as outras causas, recolhidas.
    const resto = r.conclusao.slice(1), causas = resto.flatMap((l, k) => l.startsWith('- ') ? [k] : []);
    const conferir = resto.findIndex((l) => l.startsWith('Conferir')), corte = conferir < 0 ? resto.length : conferir, segunda = causas[1] ?? corte;
    tela.append(el('pre', [...resto.slice(0, segunda), ...resto.slice(corte)].join('\n')));
    if (segunda < corte) { const d = el('details'); d.append(el('summary', 'Outras causas possíveis'), el('pre', resto.slice(segunda, corte).join('\n'))); tela.append(d); }

    const eventos = el('section'); eventos.append(el('h3', 'Momentos fora do normal'));
    if (!r.eventos.length) eventos.append(el('p', 'Nenhum.'));
    r.eventos.forEach(([t, texto]) => { const b = el('button', texto, 'evento'); b.onclick = () => ver(t - 20, t + 40); eventos.append(b); });
    tela.append(eventos);

    const barra = el('div', '', 'barra');
    barra.append(el('h3', 'Gráficos'), el('span', 'Arraste sobre um gráfico para aproximar'));
    const tudo = el('button', 'Ver tudo'); tudo.onclick = () => ver(0, fim); barra.append(tudo); tela.append(barra);
    atual.telas = paineis.filter((p) => p.linhas.some(([s]) => r.series[s]?.length)).map((p) => {
      const f = el('figure'), c = el('figcaption', p.titulo);
      if (p.linhas.length > 1) p.linhas.forEach(([, nome, cor]) => { const s = el('span', nome, 'legenda ' + cor); c.append(s); });
      const cv = el('canvas'); f.append(c, cv); tela.append(f);
      let desde = null;
      const tempo = (e) => { const q = cv.getBoundingClientRect(); return atual.de + (atual.ate - atual.de) * Math.min(1, Math.max(0, (e.clientX - q.left - 52) / (q.width - 60))); };
      cv.onpointerdown = (e) => { desde = tempo(e); cv.setPointerCapture(e.pointerId); };
      cv.onpointerup = (e) => { const a = tempo(e); if (desde !== null && Math.abs(a - desde) > (atual.ate - atual.de) / 100) { atual.cursor = null; dica.hidden = true; ver(Math.min(a, desde), Math.max(a, desde)); } desde = null; };
      cv.onpointermove = (e) => { atual.cursor = tempo(e); atual.sel = desde; mostrar(e, r); desenhar(); };
      cv.onpointerleave = () => { atual.cursor = null; dica.hidden = true; desenhar(); };
      return { p, cv };
    });
    const det = el('details'); det.append(el('summary', 'Relatório completo'), el('pre', r.texto.join('\n'))); tela.append(det);
    desenhar();
  }

  function ver(de, ate) { atual.de = Math.max(0, de); atual.ate = Math.min(atual.fim, Math.max(ate, de + 2)); atual.sel = null; desenhar(); }

  const perto = (s, t) => { let a = 0, b = s.length - 1; while (a < b) { const m = (a + b) >> 1; if (s[m][0] < t) a = m + 1; else b = m; } return a > 0 && t - s[a - 1][0] < s[a][0] - t ? s[a - 1] : s[a]; };

  function mostrar(e, r) {
    dica.replaceChildren(el('b', hora(atual.cursor)));
    for (const [s, nome] of [['sonda1_v', 'Sonda 1 (V)'], ['sonda2_v', 'Sonda 2 (V)'], ['mistura', 'Mistura (%)'], ['giro_rpm', 'Rotação'], ['carga_pct', 'Esforço (%)'], ['velocidade_kmh', 'Velocidade'], ['agua_c', 'Arrefecimento (°C)'], ['oleo_c', 'Óleo (°C)']]) {
      if (!r.series[s]?.length) continue;
      const d = el('div'); d.append(el('span', nome), el('span', numero(perto(r.series[s], atual.cursor)[1]))); dica.append(d);
    }
    dica.hidden = false;
    dica.style.left = Math.min(innerWidth - 230, e.clientX + 18) + 'px'; dica.style.top = Math.min(innerHeight - dica.offsetHeight - 10, e.clientY + 18) + 'px';
  }

  function desenhar() {
    for (const { p, cv } of atual.telas) {
      const L = cv.clientWidth, A = cv.clientHeight, dpr = devicePixelRatio || 1;
      if (cv.width !== L * dpr || cv.height !== A * dpr) { cv.width = L * dpr; cv.height = A * dpr; }
      const g = cv.getContext('2d'); g.setTransform(dpr, 0, 0, dpr, 0, 0); g.clearRect(0, 0, L, A);
      const x = (t) => 52 + (L - 60) * (t - atual.de) / (atual.ate - atual.de), y = (v) => 8 + (A - 30) * (1 - (Math.min(p.max, Math.max(p.min, v)) - p.min) / (p.max - p.min));
      g.font = '13px system-ui, sans-serif'; g.lineWidth = 1;
      for (const v of [p.min, ...p.guias, p.max]) {
        g.strokeStyle = css('grade'); g.beginPath(); g.moveTo(52, y(v)); g.lineTo(L - 8, y(v)); g.stroke();
        g.fillStyle = css('fraco'); g.textAlign = 'right'; g.textBaseline = 'middle'; g.fillText(numero(v), 46, y(v));
      }
      g.textBaseline = 'alphabetic';
      for (let k = 0; k <= 6; k++) { const t = atual.de + (atual.ate - atual.de) * k / 6; g.textAlign = k === 0 ? 'left' : k === 6 ? 'right' : 'center'; g.fillText(hora(t), x(t), A - 4); }
      g.save(); g.beginPath(); g.rect(52, 0, L - 60, A - 20); g.clip();
      g.strokeStyle = css('marca'); g.setLineDash([4, 4]);
      for (const [t] of atual.r.eventos) { g.beginPath(); g.moveTo(x(t), 0); g.lineTo(x(t), A - 20); g.stroke(); }
      g.setLineDash([]); g.lineWidth = 2; g.lineJoin = 'round';
      for (const [s, , cor] of [...p.linhas].reverse()) {
        g.strokeStyle = css(cor); g.beginPath();
        let antes = null;
        for (const [t, v] of atual.r.series[s] ?? []) {
          if (t < atual.de - 30 || t > atual.ate + 30) continue;
          if (antes !== null && t - antes < 40) g.lineTo(x(t), y(v)); else g.moveTo(x(t), y(v));
          antes = t;
        }
        g.stroke();
      }
      if (atual.cursor !== null) {
        if (atual.sel != null) { g.fillStyle = css('selecao'); g.fillRect(x(atual.sel), 0, x(atual.cursor) - x(atual.sel), A - 20); }
        g.lineWidth = 1; g.strokeStyle = css('fraco'); g.beginPath(); g.moveTo(x(atual.cursor), 0); g.lineTo(x(atual.cursor), A - 20); g.stroke();
      }
      g.restore();
    }
  }
  addEventListener('resize', () => atual && desenhar());
  matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => atual && desenhar());
  abrir(rodagens.length - 1);
}

const html = `<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Rodagens do i30</title>
<style>
:root{color-scheme:light dark}
body{--fundo:#fcfcfb;--texto:#1b1b1a;--fraco:#62615d;--grade:#dddcd6;--s1:#d03b3b;--s2:#2a78d6;--marca:#8a5a00;--selecao:#2a78d633;--botao:#f0efec;margin:0;background:var(--fundo);color:var(--texto);font:16px/1.5 system-ui,sans-serif}
@media (prefers-color-scheme:dark){body{--fundo:#1a1a19;--texto:#f3f2ee;--fraco:#b5b3ab;--grade:#3a3936;--s1:#e66767;--s2:#3987e5;--marca:#e0a13a;--selecao:#3987e544;--botao:#2b2a28}}
#pagina{max-width:1180px;margin:auto;padding:24px}h1{font-size:26px}h2{font-size:22px;margin:28px 0 8px}h3{font-size:17px;margin:20px 0 8px}
table{border-collapse:collapse;width:100%}th,td{text-align:left;padding:8px 10px;border-bottom:1px solid var(--grade);vertical-align:top}.aqui{background:var(--botao)}
button{font:inherit;color:inherit;background:var(--botao);border:1px solid var(--grade);border-radius:6px;padding:5px 12px;cursor:pointer;text-align:left}.evento{display:block;margin:6px 0}
pre{white-space:pre-wrap;font:inherit;margin:0}.barra{display:flex;gap:16px;align-items:baseline}.barra span{color:var(--fraco);flex:1}
figure{margin:0 0 18px}figcaption{font-weight:600;margin-bottom:4px}canvas{width:100%;height:190px;display:block;touch-action:pan-y;cursor:crosshair}
.legenda{font-weight:400;margin-left:18px}.legenda::before{content:"";display:inline-block;width:18px;height:3px;border-radius:2px;margin-right:7px;vertical-align:middle;background:var(--s1)}.legenda.s2::before{background:var(--s2)}
#dica{position:fixed;pointer-events:none;background:var(--fundo);border:1px solid var(--grade);border-radius:8px;padding:8px 12px;width:190px;font-size:14px;box-shadow:0 4px 14px #0003}#dica div{display:flex;justify-content:space-between}
summary{cursor:pointer;margin:16px 0;font-weight:600}
</style><div id="pagina"><h1>Rodagens do i30</h1>
<table id="lista"><thead><tr><th>Início<th>Duração<th>Códigos<th>Conclusão</thead><tbody></tbody></table><main></main></div><div id="dica" hidden></div>
<script>(${pagina})(${JSON.stringify(rodagens).replace(/</g, '\\u003c')})</script></html>`;

const destino = path.resolve(saida ?? path.join(path.dirname(arquivos[0]), 'analise-i30.html'));
fs.writeFileSync(destino, html);
for (const r of rodagens) console.log(`${r.inicio || r.nome}  ${r.duracao}  ${r.codigos.join(', ') || 'sem códigos'}\n  ${r.conclusao[0] ?? 'Arquivo sem relatório'}`);
console.log('\nPágina pronta: ' + destino);
