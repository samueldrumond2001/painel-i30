# Instalação e uso

## Instalar na central

1. Copie o APK para um pendrive.
2. Conecte o pendrive na central e abra o arquivo pelo gerenciador de arquivos.
3. Se o Android pedir, autorize a instalação de fontes desconhecidas para o gerenciador de arquivos.
4. Abra o **Painel i30** e permita o acesso ao Bluetooth e às notificações.

Para atualizar, instale o APK novo por cima. Ele precisa ter sido assinado com a mesma chave.

## Conectar o OBD

1. Encaixe o adaptador na entrada OBD do carro.
2. Ligue a chave ou o motor.
3. Toque em **Procurar aparelhos** e escolha o adaptador, que costuma aparecer como `OBDII`.
4. Se for pedida uma senha, tente `1234` ou `0000`.

Nas próximas vezes o app conecta sozinho. Feche outros apps de OBD, porque esses adaptadores costumam aceitar uma conexão por vez.

Para adaptador Wi-Fi, conecte a central à rede dele e use o campo **OBD Wi-Fi**. O endereço mais comum é `192.168.0.10:35000`.

## Entender o painel

| Estado | Óleo | Arrefecimento |
|---|---|---|
| Frio | abaixo de 75 °C | abaixo de 75 °C |
| Ideal | 75 a 114 °C | 75 a 103 °C |
| Atenção | 115 a 129 °C | 104 a 111 °C |
| Crítico | 130 °C ou mais | 112 °C ou mais |

Os limites de atenção e crítico podem ser mudados em **Ajustes**.

Arraste para o lado para trocar entre **Temperaturas**, **Motor**, **Sondas** e **Análise**, ou toque no nome da tela. O arrastar pode ser desligado em **Ajustes**.

## Entender a tela Motor

| Cartão | O que mostra | Fica em atenção |
|---|---|---|
| Bateria | tensão com o motor ligado | fora de 13,2 a 14,9 V por 20 s |
| Mistura | quanto a injeção está corrigindo | acima de 10 % para mais ou para menos |
| Esforço | carga do motor | não gera aviso |
| Aquecimento | tempo de motor frio até 80 °C | mais de 15 min |
| No trânsito | maior temperatura com o carro parado | no limite de atenção do arrefecimento |
| Ar que entra | temperatura do ar na admissão | não gera aviso |

Toque em **Mistura** para abrir as sondas. A barra de baixo mostra os códigos de falha, e tocar nela abre a tela **Análise**. Um código **pendente** apareceu, mas ainda não se repetiu o bastante para o carro confirmar.

As rodagens são gravadas sozinhas. Para entender a tela Análise e enviar uma rodagem, veja [Rodagem, análise e relatório](rodagem.md).

## Se algo der errado

| O que aparece | O que fazer |
|---|---|
| O adaptador não está na lista | Pareie pelas configurações de Bluetooth da central. Algumas centrais só aceitam celulares; nesse caso use um adaptador Wi-Fi |
| "Não consegui falar com..." | Tire e recoloque o adaptador e feche outros apps de OBD |
| "O adaptador respondeu, mas o carro não" | Ligue a chave ou o motor e toque em Tentar agora |
| Óleo "Não disponível" | O carro não informa essa leitura pelo código padrão. Faça o diagnóstico para ver as respostas |
| Um cartão com "Não informado" | O carro não tem essa leitura |
| Sonda 1 "Sem avaliar" | Segure 2.500 rpm com o motor quente. Se disser que o adaptador lê devagar, ele não serve para julgar a sonda |
| Não abre sozinho com a central | O Android pode impedir a tela de abrir. A leitura começa em segundo plano, e muitas centrais têm uma opção própria de início automático |

Em **Ajustes > Diagnóstico**, toque em **Testar** com o carro ligado e depois em **Salvar**. O registro vai para a pasta Download.

![Carro desligado](prints/8-carro-desligado.png)

## Bateria

O adaptador continua ligado com o carro desligado. Se o carro for ficar vários dias parado, retire-o.
