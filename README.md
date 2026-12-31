# Painel i30

Painel para o Hyundai i30 2.0 (2009 a 2012), feito para rodar direto na central multimídia Android do carro. Lê o adaptador OBD2 ELM327 por Bluetooth e mostra a temperatura do **óleo do motor** e do **líquido de arrefecimento** em um visual inspirado no painel original: luz azul e letras vermelhas. Também acompanha a saúde do motor, mostra as sondas lambda ao vivo e grava cada rodagem com um relatório que aponta a causa mais provável do código `P0133`.

![Painel](docs/prints/4-painel.png)

[Baixar o vídeo do app funcionando](docs/fluxo.mp4?raw=true) (3 MB)

## O que ele faz

- Mostradores de óleo e arrefecimento com faixas de frio, ideal, atenção e crítico
- Rotação, voltagem da bateria e gráfico dos últimos 10 minutos
- Quatro telas que trocam arrastando para o lado: Temperaturas, Motor, Sondas e Análise
- Tela Motor com bateria, mistura, esforço, aquecimento, temperatura no trânsito, ar que entra e códigos de falha explicados
- Tela Sondas com o gráfico ao vivo das duas sondas lambda
- Tela Análise com a causa mais provável do `P0133`, os motivos e o que conferir primeiro
- Gravação automática de cada rodagem com relatório, para enviar ao Google Drive ou levar por pendrive
- Marcação do momento exato em que um código de falha aparece
- Script para analisar e comparar rodagens no computador, com gráficos
- Alerta com som, borda piscando e aviso grande, também com outro app na frente
- Limites de alerta ajustáveis
- Reconexão automática e início junto com a central
- Pausa das consultas ao carro quando o motor desliga
- Diagnóstico que mostra o que o carro responde e salva um registro
- Demonstração para ver o painel sem o carro

O app só usa comandos de leitura. Nada é gravado no carro, e ele não apaga códigos de falha.

## Telas

| Conectar | Conectando |
|---|---|
| ![Conectar](docs/prints/1-conectar.png) | ![Conectando](docs/prints/2-conectando.png) |
| **Conectado** | **Alerta** |
| ![Conectado](docs/prints/3-conectado.png) | ![Alerta](docs/prints/5-alerta.png) |
| **Motor** | **Motor com avisos** |
| ![Motor](docs/prints/9-motor.png) | ![Motor com avisos](docs/prints/10-motor-avisos.png) |
| **Sondas** | **Gravando, com a sonda 1 lenta** |
| ![Sondas](docs/prints/11-sondas.png) | ![Gravando](docs/prints/12-gravando.png) |
| **Análise** | **Análise no computador** |
| ![Análise](docs/prints/13-analise.png) | ![Análise no computador](docs/prints/14-computador.png) |
| **Ajustes** | **Diagnóstico** |
| ![Ajustes](docs/prints/6-ajustes.png) | ![Diagnóstico](docs/prints/7-diagnostico.png) |

Os prints e o vídeo foram feitos em emulador com um OBD simulado.

## Requisitos

- Central ou aparelho com Android 8 ou mais novo, tela na horizontal
- Adaptador ELM327 Bluetooth clássico ou Wi-Fi. Adaptadores só Bluetooth LE não são compatíveis

## Documentação

- [Instalação e uso](docs/instalacao.md)
- [Rodagem, análise e relatório](docs/rodagem.md)
- [Sondas do i30 2.0 e o código P0133](docs/sondas-i30.md)
- [Comunicação com o OBD](docs/protocolo-obd.md)
- [Arquitetura e desenvolvimento](docs/desenvolvimento.md)

## Limitações conhecidas

- **Temperatura do óleo:** depende de o módulo do carro responder ao código `015C`. Se ele não responder, o mostrador indica "Não disponível". O app nunca estima esse valor.
- **Ainda não testado em um carro.** Os testes até aqui usam um OBD simulado.
- **Sondas:** o adaptador lê um sensor por vez. Se ele for lento, o app mostra "Sem avaliar" em vez de julgar a sonda.
- Os limites de fábrica do app são pontos de partida, não valores da Hyundai.
- **Análise do P0133:** usa valores do manual do mesmo carro nos Estados Unidos, porque o brasileiro não foi encontrado. Ela ajuda a escolher o que conferir primeiro, mas não é um laudo.

Este app é um auxílio e não substitui os avisos do painel do carro. Projeto independente, sem vínculo com a Hyundai.

## Créditos

Fonte [Barlow](https://github.com/jpt/barlow), sob a [SIL Open Font License](app/src/main/assets/licenca-barlow.txt).
