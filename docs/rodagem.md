# Rodagem, análise e relatório

O app acompanha as duas sondas e a mistura durante a rodagem, aponta a causa mais provável de uma luz de injeção com `P0133` e guarda tudo em um arquivo para analisar depois.

## Gravar

Não precisa fazer nada: a gravação começa quando o motor liga e termina 1 minuto depois que ele para. Rodagens de menos de 1 minuto são descartadas. Em **Ajustes** dá para desligar a opção **Gravar toda rodagem sozinho**.

Também dá para usar os botões **Gravar rodagem** e **Parar gravação** nas telas Sondas e Análise. Se você parar, ela só recomeça sozinha na próxima vez que ligar o motor.

Se a central desligar antes do fim, o arquivo é recuperado na próxima vez que o app abrir.

## Ver a causa provável

A tela **Análise** mostra a causa com mais pistas, o motivo e o que conferir primeiro. Ao lado ficam as outras causas possíveis e o que já foi medido:

| Medida | Como conseguir |
|---|---|
| Motor quente | arrefecimento em 74 °C ou mais |
| Giro constante | 1 minuto entre 1.500 e 3.400 rpm, sem mexer no pé |
| Marcha lenta | 30 segundos parado |
| Acelerar e soltar | 3 vezes, parado e em ponto morto: ir a 3.500 rpm e soltar |

Quase tudo isso acontece em uma viagem comum. Para fazer parado, escolha um lugar aberto e ventilado.

Enquanto a rodagem atual ainda junta dados, a tela mostra a conclusão da anterior. As regras estão em [Sondas do i30 2.0 e o código P0133](sondas-i30.md).

## Quando a luz acende

Durante a gravação, o app consulta os códigos a cada 30 segundos. Se um código aparecer, o relatório marca o minuto e como o motor estava: giro, velocidade, carga, temperatura e mistura.

## Enviar

Toque em **Enviar para a nuvem** e escolha a última rodagem ou todas. O app abre a tela de envio do Google Drive com os arquivos, e falta só escolher a pasta e salvar. É preciso ter o Google Drive instalado e uma conta na central. Sem ele, o Android pergunta por onde enviar. Em **Ajustes** dá para perguntar sempre.

O app não tem acesso à conta nem à senha, e só sai da central o arquivo que você enviar. Ele não contém localização.

Uma cópia fica na pasta **Download**, para levar por pendrive. O app guarda as 20 rodagens mais novas, e as cópias em Download não são apagadas.

## Analisar no computador

Com o Node.js instalado:

```
node ferramentas/analisar-rodagem.mjs rodagem-i30-20260101-080000.csv
```

Aceita vários arquivos ou uma pasta inteira, o que ajuda a comparar rodagens quando a falha vai e volta. O comando cria `analise-i30.html`, uma página que abre sem internet, com:

- tabela das rodagens com códigos e conclusão
- gráficos das sondas, da mistura, da rotação, das temperaturas e da velocidade
- lista dos momentos fora do normal; tocar em um deles aproxima os gráficos naquele ponto
- relatório completo

## O arquivo

É um `.csv` em texto simples. O relatório vem em cima, em linhas que começam com `#`:

| Parte | O que traz |
|---|---|
| Início | luz da injeção, códigos de falha, retrato do momento da falha e testes que o próprio carro faz na sonda 1 |
| Conclusão | causa mais provável, pontos e motivo de cada causa e o que conferir primeiro |
| O que foi medido | quanto já há de cada medida e o que falta |
| Sonda 1 e sonda 2 | trocas em trechos de 10 segundos, tempo de troca e horário dos trechos ruins |
| Mistura | correção na marcha lenta, andando e com carga alta |
| Padrão usado | valores do manual |
| Fora do normal | o que passou do limite, quando e por quanto tempo |
| Sensores | mínimo, média, máximo e leituras por segundo |

Embaixo ficam todas as leituras, no formato `tempo em segundos;sensor;valor`:

```
tempo_s;sensor;valor
0.08;sonda2_v;0.700
0.23;sonda1_v;0.830
0.39;correcao_curta_pct;4.688
```
