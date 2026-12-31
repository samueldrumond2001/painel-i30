# Comunicação com o OBD

O ELM327 é um tradutor: o app manda um comando em texto terminado por `\r`, o adaptador consulta o carro e devolve a resposta terminada por `>`.

## Início da conexão

| Comando | Função |
|---|---|
| `ATZ` | reinicia o adaptador |
| `ATE0` `ATL0` `ATS0` `ATH0` | respostas sem eco, sem linhas extras, sem espaços e sem cabeçalho |
| `ATSP0` | detecta o protocolo do carro |
| `0100` `0120` `0140` | confirma que o módulo do motor responde e quais sensores ele tem |
| `01051` | testa se o adaptador aceita esperar uma resposta só, o que acelera as leituras |

## Leituras

| Comando | Leitura | Conta |
|---|---|---|
| `0105` | arrefecimento | A − 40 °C |
| `015C` | óleo do motor | A − 40 °C |
| `010C` | rotação | (256 × A + B) ÷ 4 |
| `0103` | se a injeção está usando a sonda 1 | 2 = usando |
| `0104` | carga do motor | A × 100 ÷ 255 % |
| `0106` `0107` | correção da mistura, curta e longa | (A − 128) × 100 ÷ 128 % |
| `010D` | velocidade | A km/h |
| `010F` | ar que entra | A − 40 °C |
| `0114` `0115` | sonda 1 e sonda 2 | A ÷ 200 V |
| `ATRV` | bateria | medida pelo próprio adaptador |

Rotação e temperaturas são lidas em todos os ciclos, e as demais se revezam. Com a tela Sondas ou Análise aberta, ou durante uma gravação, a sonda 1 passa a ser lida entre todas as outras.

## Falhas

Durante uma gravação, os códigos são consultados a cada 30 segundos, para marcar quando um deles aparece.

| Comando | Leitura |
|---|---|
| `0101` | luz da injeção |
| `03` `07` | códigos confirmados e pendentes |
| `020200` e outros `02` | retrato do motor no momento da falha |
| `0601` | teste da sonda 1 feito pelo carro, com o limite aceito |
| `050501` `050601` | o mesmo teste em carros sem CAN |

O serviço `04`, que apaga os códigos, não existe no app, e um teste automático garante isso.

Exemplo: `0105` devolve `410584`. O byte `84` vale 132 em decimal, e 132 − 40 = 92 °C.

## Cuidados

- **Sensor ausente:** os bytes `00` e `FF` são descartados, porque alguns módulos os usam quando não há sensor.
- **Óleo não declarado:** o app tenta o `015C` mesmo assim e desiste depois de três ciclos sem valor válido.
- **Leitura antiga:** um valor com mais de 10 segundos sai da tela.
- **Alarme falso:** o estado crítico exige duas leituras seguidas, e só é desfeito 2 °C abaixo do limite.
- **Motor desligado:** o app passa a consultar só a voltagem. Ele volta a ler quando ela sobe, e nos primeiros 5 minutos também tenta o carro a cada 20 segundos.
- **Conexão caída:** três comandos sem resposta derrubam a conexão, e o app reconecta.

## Códigos da Hyundai

O diagnóstico também tenta `22E001`, relatado por donos de i30 N como temperatura do óleo, e o bloco `2101`. São mostrados apenas no diagnóstico e não alimentam o painel, porque não há confirmação deles no i30 2.0.
