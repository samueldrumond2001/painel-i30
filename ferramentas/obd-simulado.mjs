// OBD Wi-Fi de mentira para testar o app sem o carro: node obd-simulado.mjs [normal|semoleo|quente|desligado]
// O cenario muda em tempo real escrevendo o nome dele no arquivo passado em --controle.
import net from 'node:net';
import fs from 'node:fs';

let cenario = process.argv[2] ?? 'normal';
const i = process.argv.indexOf('--controle');
const controle = i > 0 ? process.argv[i + 1] : null;
const hex = (n) => n.toString(16).toUpperCase().padStart(2, '0');
let eco = true, agua = 88, oleo = 84;

setInterval(() => {
  if (controle && fs.existsSync(controle)) cenario = fs.readFileSync(controle, 'utf8').trim() || cenario;
  const [a, o] = cenario === 'quente' ? [116, 124] : [92, 98];
  agua += Math.sign(a - agua); oleo += Math.sign(o - oleo);
}, 400);

function responder(cmd) {
  if (cmd === 'ATZ') { eco = true; return 'ELM327 v2.1'; }
  if (cmd === 'ATE0') { eco = false; return 'OK'; }
  if (cmd === 'ATI') return 'ELM327 v2.1';
  if (cmd === 'ATDP') return 'AUTO, ISO 15765-4 (CAN 11/500)';
  if (cmd === 'ATRV') return cenario === 'desligado' ? '12.3V' : '14.1V';
  if (cmd.startsWith('AT')) return 'OK';
  if (cenario === 'desligado') return 'SEARCHING...\rUNABLE TO CONNECT';
  switch (cmd) {
    case '0100': return 'SEARCHING...\r4100BE3EB813';
    case '0120': return '4120800500 01'.replace(' ', '');
    case '0140': return cenario === 'semoleo' ? 'NO DATA' : '414000000010';
    case '0105': return '4105' + hex(agua + 40);
    case '010C': { const r = (cenario === 'quente' ? 3400 : 2100) * 4 + Math.floor(Math.random() * 200); return '410C' + hex(r >> 8) + hex(r & 255); }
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
