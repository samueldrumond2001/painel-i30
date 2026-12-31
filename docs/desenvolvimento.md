# Arquitetura e desenvolvimento

Kotlin e Jetpack Compose, sem bibliotecas de terceiros além das do AndroidX e das corrotinas do Kotlin.

## Organização

| Arquivo | Responsabilidade |
|---|---|
| `obd/Transporte.kt` | canal com o adaptador: Bluetooth clássico ou Wi-Fi |
| `obd/Elm.kt` | interpretação das respostas do ELM327 |
| `obd/Sessao.kt` | sequência de comandos, ciclo de leitura e diagnóstico |
| `Modelo.kt` | estados, limites, alarme e curvas da demonstração |
| `Saude.kt` | sensores lidos, avaliação da tela Motor e análise das sondas |
| `Codigos.kt` | explicação dos códigos de falha |
| `Rodagem.kt` | arquivo da gravação |
| `Investigador.kt` | regras que juntam as pistas e apontam a causa mais provável do `P0133` |
| `Relatorio.kt` | relatório montado no fim da gravação |
| `Monitor.kt` | conexão, reconexão, validade das leituras, gravação e som |
| `App.kt` | serviço em segundo plano, notificações e início com a central |
| `Preferencias.kt` | adaptador escolhido, limites e opções |
| `Registro.kt` | conversa com o OBD para o diagnóstico |
| `ui/` | telas de conexão, Temperaturas, Motor, Sondas, Análise, ajustes e diagnóstico |

`Monitor` publica um `EstadoPainel`, e as telas apenas o desenham. Tudo é desenhado em 1280×720 e redimensionado para a tela real.

O `Investigador` recebe uma leitura por vez, tanto ao vivo quanto do arquivo gravado. Por isso a tela Análise e o relatório chegam à mesma conclusão. Os valores e a tabela de pistas estão em [Sondas do i30 2.0 e o código P0133](sondas-i30.md).

## Compilar

Requer JDK 17 ou mais novo e o Android SDK com a plataforma 37.

```
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

O APK sai em `app/build/outputs/apk/release/`. Ele é assinado com a chave de debug da máquina, o que basta para uso pessoal, mas não para publicar em loja.

No Windows, se o caminho do projeto for muito longo, use uma pasta de saída curta: `-Psaida=C:/saida`.

## Testar sem o carro

`ferramentas/obd-simulado.mjs` imita um adaptador Wi-Fi e requer Node.js:

```
node ferramentas/obd-simulado.mjs normal
```

No emulador, conecte em `10.0.2.2:35000`. Com `--controle arquivo.txt`, o cenário muda em tempo real conforme o texto do arquivo. Com `--roteiro`, o carro anda em giro constante, fica parado e depois acelera e solta três vezes. Duas voltas, cerca de 4 minutos, dão à tela Análise tudo de que ela precisa.

| Cenário | O que imita |
|---|---|
| `normal`, `quente` | carro bom e superaquecendo |
| `chave`, `desligado` | chave ligada com o motor parado e carro desligado |
| `semoleo`, `semsondas` | carro que não informa esses sensores |
| `p0133` | sonda gasta |
| `conector` | sinal da sonda some por instantes |
| `aquecedor` | sonda lenta só em marcha lenta |
| `escape`, `arfalso` | vazamento no escape e entrada falsa de ar |
| `combustivel` | falta de combustível com o carro andando |

## Ícone

O desenho está em `ferramentas/gerar-icone.mjs`, que gera os vetores do Android.
