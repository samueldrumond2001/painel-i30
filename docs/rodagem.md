# Rodagem e relatório

A gravação guarda o que os sensores mostraram durante uma rodagem e monta um relatório para achar defeitos, como uma luz de injeção que acende com `P0133`.

## Gravar

1. Com o motor ligado e o OBD conectado, abra **Sondas** e toque em **Gravar rodagem** antes de sair.
2. Rode normalmente. Pode trocar de tela ou de app, a gravação continua.
3. Ao chegar, com o carro parado, toque em **Parar gravação**.

Para avaliar as sondas, o motor precisa estar quente e em giro constante, entre 1.500 e 3.500 rpm. Um trecho de estrada serve. Parado, segure 2.500 rpm por 1 minuto.

Se o carro for desligado sem parar a gravação, ela termina sozinha depois de 2 minutos. Se a central desligar antes, o arquivo é recuperado na próxima vez que o app abrir.

## Enviar

Toque em **Enviar para a nuvem**. O app abre a tela de envio do Google Drive com o arquivo, e falta só escolher a pasta e salvar. É preciso ter o Google Drive instalado e uma conta na central. Sem ele, o Android pergunta por onde enviar. Em **Ajustes** dá para perguntar sempre.

O app não tem acesso à conta nem à senha, e só sai da central o arquivo que você enviar. Ele não contém localização.

Uma cópia fica na pasta **Download**, para levar por pendrive. O app guarda as 20 rodagens mais novas, e as cópias em Download não são apagadas.

## O arquivo

É um `.csv` em texto simples. O relatório vem em cima, em linhas que começam com `#`:

| Parte | O que traz |
|---|---|
| Início | luz da injeção, códigos de falha, retrato do momento da falha e testes que o próprio carro faz na sonda 1 |
| Pistas | o que conferir primeiro |
| Sonda 1 e sonda 2 | comportamento em trechos de 10 segundos, com o horário dos trechos ruins |
| Mistura | correção na marcha lenta, andando e com carga alta |
| Fora do normal | o que passou do limite, quando e por quanto tempo |
| Sensores | mínimo, média, máximo e leituras por segundo |

Embaixo ficam todas as leituras, no formato `tempo em segundos;sensor;valor`:

```
tempo_s;sensor;valor
0.08;sonda2_v;0.700
0.23;sonda1_v;0.830
0.39;correcao_curta_pct;4.688
```

## Como as sondas são avaliadas

A sonda 1 fica antes do catalisador e deve oscilar entre pobre (perto de 0,1 V) e rica (perto de 0,8 V). Um ciclo é ir de menos de 0,35 V a mais de 0,55 V.

| Ciclos em 10 s | Resultado |
|---|---|
| 5 ou mais | Rápida |
| 3 ou 4 | Normal |
| menos de 3, entre 1.500 e 3.500 rpm | Lenta |

O app não julga a sonda com o motor frio, com a injeção sem usar a sonda ou com menos de 4 leituras por segundo.

A sonda 2 fica depois do catalisador e deve quase não oscilar em giro constante.

Uma sonda 1 lenta nem sempre é defeito da sonda. Vazamento no escape perto dela, conector, fiação e mistura fora do normal causam o mesmo sintoma.
