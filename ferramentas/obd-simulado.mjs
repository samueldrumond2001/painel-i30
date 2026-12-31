// OBD Wi-Fi de mentira para testar o app sem o carro: node obd-simulado.mjs [cenario] [--roteiro] [--controle arquivo.txt]
// Cenarios: normal, semoleo, quente, chave (ligada, com o motor parado), desligado, semsondas e os defeitos que levam ao P0133: p0133 (sonda gasta), conector, aquecedor, escape, arfalso, combustivel.
// Com --roteiro o carro anda em giro constante, fica parado e depois acelera e solta tres vezes. Duas voltas dao tudo o que a analise pede. Trocar de cenario recomeca a volta.
// O cenario muda em tempo real escrevendo o nome dele no arquivo passado em --controle.
import net from 'node:net';
import fs from 'node:fs';

let cenario = process.argv[2] ?? 'normal';
const i = process.argv.indexOf('--controle');
const controle = i > 0 ? process.argv[i + 1] : null;
const hex = (n) => n.toString(16).toUpperCase().padStart(2, '0');
let eco = true, agua = 88, oleo = 84;

// Lista de PIDs para o mapa de 4 bytes que o carro devolve em 0100, 0120 e 0140.
const mapa = (base, pids) => [0, 1, 2, 3].map((i) => hex(pids.reduce((b, p) => { const n = p - base - 1; return n >> 3 === i ? b | (0x80 >> (n & 7)) : b; }, 0))).join('');
const PIDS = [0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x0C, 0x0D, 0x0E, 0x0F, 0x11, 0x13, 0x14, 0x15, 0x1C, 0x20];
// ciclo da oscilacao andando e em marcha lenta (s), atraso da sonda gasta (s), sonda 2 (V), correcao da mistura parado e andando (%)
const BOM = { ciclo: 1.25, lenta: 2, atraso: .05, dois: .72, parado: 2, andando: 3 };
const DEFEITOS = {
  p0133: { ciclo: 5, lenta: 6, atraso: 1.1, parado: 5, andando: 6 },
  conector: {}, aquecedor: { lenta: 7 },
  escape: { ciclo: 3.8, parado: 15, andando: 12, dois: .88 },
  arfalso: { ciclo: 3.6, parado: 15, andando: 3 },
  combustivel: { parado: 3, andando: 15, dois: .3 }
};
const falha = () => cenario in DEFEITOS;
const motor = () => ({ ...BOM, ...DEFEITOS[cenario] });
const perc = (v) => hex(Math.round(v * 1.28 + 128));

const roteiro = process.argv.includes('--roteiro');
let inicio = Date.now();
function fase() {
  const t = (Date.now() - inicio) / 1000 % 114;
  if (cenario === 'chave') return { giro: 0, vel: 0, carga: 0 };
  if (!roteiro) return { giro: cenario === 'quente' ? 3400 : 2100, vel: cenario === 'quente' ? 110 : 58, carga: 80 };
  if (t < 46) return { giro: 2300, vel: 72, carga: 92 };
  if (t < 84) return { giro: 780, vel: 0, carga: 58 };
  const p = (t - 84) % 10;
  return { vel: 0, carga: 60, giro: p < 3 ? 800 + p * 900 : p < 4 ? 3500 - (p - 3) * 2700 : 800, pe: p < 3.3 ? 'rica' : p < 5.5 ? 'pobre' : null };
}

let sinal = .5, antes = Date.now() / 1000;
setInterval(() => {
  const t = Date.now() / 1000, m = motor(), f = fase(), ciclo = f.giro < 1200 ? m.lenta : m.ciclo;
  const rica = f.pe ? f.pe === 'rica' : t % ciclo < ciclo / 2;
  sinal += ((rica ? .85 : .08) - sinal) * (1 - Math.exp(-(t - antes) / m.atraso)); antes = t;
}, 20);

function sonda(n) {
  const t = Date.now() / 1000;
  if (n === 2) return hex(Math.round((motor().dois + .02 * Math.sin(t)) * 200));
  if (cenario === 'conector' && t % 25 < 6) return hex(90); // 0,45 V: fio aberto por instantes
  return hex(Math.round(sinal * 200));
}

setInterval(() => {
  const novo = controle && fs.existsSync(controle) ? fs.readFileSync(controle, 'utf8').trim() : '';
  if (novo && novo !== cenario) { cenario = novo; inicio = Date.now(); }
  const [a, o] = cenario === 'quente' ? [116, 124] : [92, 98];
  agua += Math.sign(a - agua); oleo += Math.sign(o - oleo);
}, 400);

function responder(cmd) {
  if (cmd === 'ATZ') { eco = true; return 'ELM327 v2.1'; }
  if (cmd === 'ATE0') { eco = false; return 'OK'; }
  if (cmd === 'ATI') return 'ELM327 v2.1';
  if (cmd === 'ATDP') return 'AUTO, ISO 15765-4 (CAN 11/500)';
  if (cmd === 'ATRV') return cenario === 'desligado' || cenario === 'chave' ? '12.3V' : '14.1V';
  if (cmd.startsWith('AT')) return 'OK';
  if (cenario === 'desligado') return 'SEARCHING...\rUNABLE TO CONNECT';
  if (/^01[0-9A-F]{2}1$/.test(cmd)) cmd = cmd.slice(0, 4); // ultimo digito: quantas respostas esperar
  const f = fase(), mistura = f.vel ? motor().andando : motor().parado;
  switch (cmd) {
    case '0100': return 'SEARCHING...\r4100' + mapa(0, cenario === 'semsondas' ? PIDS.filter((p) => p !== 0x14 && p !== 0x15) : PIDS);
    case '0101': return '4101' + (falha() ? '81' : '00') + '076500';
    case '03': return falha() ? '43010133' : '4300';
    case '07': return cenario === 'escape' || cenario === 'arfalso' || cenario === 'combustivel' ? '47010171' : '4700';
    case '020200': return falha() ? '4202000133' : '4202000000';
    case '020C00': return '420C00' + '2328';
    case '020500': return '42050084';
    case '020400': return '42040050';
    case '020D00': return '420D0040';
    case '020600': return '420600' + perc(5);
    case '020700': return '420700' + perc(6);
    // Teste da propria injecao, em varios quadros: id, teste, unidade, valor, minimo, maximo.
    case '0601': return cenario === 'p0133' ? '013\r0:460105100120\r1:000000C80106100118\r2:000000C8' : '013\r0:460105100050\r1:000000C80106100048\r2:000000C8';
    case '0103': return '41030200';
    case '0104': return '4104' + hex(f.carga);
    case '0106': return '4106' + perc(1);
    case '0107': return '4107' + perc(mistura - 1);
    case '010D': return '410D' + hex(f.vel);
    case '010F': return '410F' + hex(74);
    case '0114': return cenario === 'semsondas' ? 'NO DATA' : '4114' + sonda(1) + 'FF';
    case '0115': return cenario === 'semsondas' ? 'NO DATA' : '4115' + sonda(2) + 'FF';
    case '0120': return '4120' + mapa(0x20, [0x21, 0x2E, 0x30, 0x40]);
    case '0140': return cenario === 'semoleo' ? 'NO DATA' : '414000000010';
    case '0105': return '4105' + hex(agua + 40);
    case '010C': { const r = f.giro ? Math.round(f.giro) * 4 + Math.floor(Math.random() * 120) : 0; return '410C' + hex(r >> 8) + hex(r & 255); }
    case '015C': return cenario === 'semoleo' ? 'NO DATA' : '415C' + hex(oleo + 40);
    case '22E001': return '7F2211';
    case '2101': return '7F2111';
    default: return 'NO DATA';
  }
}

net.createServer((s) => {
  console.log('app conectado');
  let fila = '';
  s.on('error', () => {}); s.on('close', () => console.log('app desconectado'));
  s.on('data', (d) => {
    fila += d.toString('ascii');
    let p;
    while ((p = fila.indexOf('\r')) >= 0) {
      const cmd = fila.slice(0, p).replace(/\s/g, '').toUpperCase(); fila = fila.slice(p + 1);
      const ecoar = eco; const r = responder(cmd);
      setTimeout(() => s.write((ecoar ? cmd + '\r' : '') + r + '\r\r>'), { ATZ: 1000, '0100': 2500 }[cmd] ?? 60);
    }
  });
}).listen(35000, '127.0.0.1', () => console.log('OBD simulado na porta 35000, cenario ' + cenario));
