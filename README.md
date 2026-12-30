# Painel i30

Painel de temperatura para o Hyundai i30 2.0 (2009 a 2012), feito para rodar direto na central multimídia Android do carro. Lê o adaptador OBD2 ELM327 por Bluetooth e mostra a temperatura do **óleo do motor** e do **líquido de arrefecimento** em um visual inspirado no painel original: luz azul e letras vermelhas.

![Painel](docs/prints/4-painel.png)

[Baixar o vídeo do fluxo completo](docs/fluxo.mp4?raw=true) (2,3 MB)

## O que ele faz

- Mostradores de óleo e arrefecimento com faixas de frio, ideal, atenção e crítico
- Rotação, voltagem da bateria e gráfico dos últimos 10 minutos
- Alerta com som, borda piscando e aviso grande, também com outro app na frente
- Limites de alerta ajustáveis
- Reconexão automática e início junto com a central
- Pausa das consultas ao carro quando o motor desliga
- Diagnóstico que mostra o que o carro responde e salva um registro
- Demonstração para ver o painel sem o carro

O app só usa comandos de leitura. Nada é gravado no carro.

## Telas

| Conectar | Conectando |
|---|---|
| ![Conectar](docs/prints/1-conectar.png) | ![Conectando](docs/prints/2-conectando.png) |
| **Conectado** | **Alerta** |
| ![Conectado](docs/prints/3-conectado.png) | ![Alerta](docs/prints/5-alerta.png) |
| **Ajustes** | **Diagnóstico** |
| ![Ajustes](docs/prints/6-ajustes.png) | ![Diagnóstico](docs/prints/7-diagnostico.png) |

Os prints e o vídeo foram feitos em emulador com um OBD simulado.

## Requisitos

- Central ou aparelho com Android 8 ou mais novo, tela na horizontal
- Adaptador ELM327 Bluetooth clássico ou Wi-Fi. Adaptadores só Bluetooth LE não são compatíveis

## Documentação

- [Instalação e uso](docs/instalacao.md)
- [Comunicação com o OBD](docs/protocolo-obd.md)
- [Arquitetura e desenvolvimento](docs/desenvolvimento.md)

## Limitações conhecidas

- **Temperatura do óleo:** depende de o módulo do carro responder ao código `015C`. Se ele não responder, o mostrador indica "Não disponível". O app nunca estima esse valor.
- **Ainda não testado em um carro.** Os testes até aqui usam um OBD simulado.
- Os limites de alerta de fábrica do app são pontos de partida, não valores da Hyundai.

Este app é um auxílio e não substitui os avisos do painel do carro. Projeto independente, sem vínculo com a Hyundai.

## Créditos

Fonte [Barlow](https://github.com/jpt/barlow), sob a [SIL Open Font License](app/src/main/assets/licenca-barlow.txt).
