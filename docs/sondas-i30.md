# Sondas do i30 2.0 e o código P0133

Padrão usado pelo app para julgar as sondas e chegar à causa mais provável de um `P0133`.

## De onde vêm os números

Do manual de serviço do Hyundai Elantra Touring 2.0 de 2011, nome do i30 dessa geração nos Estados Unidos. O texto é igual nos anos de 2009 a 2012. O carro vendido no Brasil pode ter ajustes próprios, e o manual brasileiro não foi encontrado aberto na internet.

O que veio de outro lugar está marcado na tabela.

## Padrão

| Item | Valor | Origem |
|---|---|---|
| Sonda 1, mistura rica | 0,6 a 1,0 V | manual |
| Sonda 1, mistura pobre | 0 a 0,4 V | manual |
| Sonda 1 em marcha lenta, motor quente | troca de rica para pobre 3 vezes ou mais em 10 s | manual |
| Fio do sinal aberto | 0,37 a 0,49 V, sem variar | manual, `P0130` e `P0136` |
| Variação mínima do sinal | 0,25 V | manual, `P0134` |
| Sonda 2 em marcha lenta, motor quente | acima de 0,6 V | manual |
| Aquecedor | cerca de 9 Ω a 20 °C, entre os pinos 3 e 4 | manual |
| Pinos da sonda 1 | 1 sinal, 2 terra, 3 controle do aquecedor, 4 alimentação de 12 V | manual |
| Ao soltar o acelerador | até 0,2 V | manual do i20 de 2012 |
| Tempo de troca entre pobre e rica | até 0,5 s | manual do EON de 2012 |
| Mistura | aviso do app em 10 % para mais ou para menos | regra do app |

O próprio carro só grava código de mistura em +35 % (`P0171`) ou -25 % (`P0172`). O app avisa bem antes.

## Quando o carro grava o P0133

Ele compara a frequência da sonda 1 com um mínimo, nestas condições:

- injeção corrigindo pela sonda
- giro abaixo de 3.400 rpm, com carga média
- arrefecimento acima de 74 °C
- velocidade de 5 a 180 km/h
- bateria acima de 11 V

A luz só acende depois de **duas viagens com falha**. Por isso ela pode ir e voltar, e um código pendente aparece antes da luz.

O manual aponta três causas, nesta ordem:

1. vazamento na admissão ou no escape
2. mau contato ou chicote danificado
3. sonda contaminada

Quando a falha está gravada mas não aparece na hora, ele manda procurar mau contato no conector da sonda ou no do módulo.

## Como o app chega à causa

Cada pista soma pontos para uma ou mais causas. Até 3 pontos a pista é fraca, de 4 a 6 é média, e de 7 em diante é forte.

| Pista | Aponta para |
|---|---|
| Menos de 3 trocas em 10 s, em giro constante | sonda; um pouco para conector, escape e admissão |
| Mais de 0,5 s para trocar entre pobre e rica | sonda |
| Poucas trocas, mas cada uma é rápida | escape e admissão; alivia a sonda |
| Não cai a 0,2 V ao soltar o acelerador | sonda |
| Teste do próprio carro reprovado | sonda |
| Sinal que quase não varia | sonda |
| Sinal parado na tensão de fio aberto, andando | conector ou fiação |
| O mesmo, só em marcha lenta | aquecedor, depois conector |
| `P0133` gravado, mas a sonda respondendo bem | conector ou fiação |
| Sinal acima de 1 V | fiação encostando na alimentação |
| Lenta só em marcha lenta | aquecedor |
| Lenta só em alguns momentos | conector ou fiação |
| Mistura pobre parado e normal andando | entrada falsa de ar |
| Mistura pobre andando | falta de combustível |
| Mistura pobre com a sonda 2 em 0,82 V ou mais | vazamento no escape |
| Mistura pobre com a sonda 2 abaixo de 0,5 V | falta de combustível |
| Mistura rica | excesso de combustível |
| Códigos `P0030` a `P0032` e `P0135` | aquecedor |
| Códigos `P0300` a `P0304` | falha de ignição |

Só contam medidas com o motor quente e a injeção usando a sonda. A rapidez só é avaliada em giro constante e com pelo menos 4 leituras por segundo.

A conclusão ordena o que conferir primeiro. Ela não é um laudo, e os pontos foram definidos para este app e testados em simulação, não em carros com defeito conhecido.

## Ordem de conferência

1. Mangueiras de vácuo, mangueira do respiro do motor e vazamento no escape perto da sonda.
2. Sonda bem apertada, conector sem zinabre ou pino frouxo, fios inteiros e aterramento.
3. Aquecedor da sonda, com multímetro.
4. Ponta da sonda. Pó branco é contaminação por silicone e pede a troca.
5. Troca por uma sonda boa e nova gravação para comparar.
