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
| `Relatorio.kt` | relatório montado no fim da gravação |
| `Monitor.kt` | conexão, reconexão, validade das leituras, gravação e som |
| `App.kt` | serviço em segundo plano, notificações e início com a central |
| `Preferencias.kt` | adaptador escolhido, limites e opções |
| `Registro.kt` | conversa com o OBD para o diagnóstico |
| `ui/` | telas de conexão, Temperaturas, Motor, Sondas, ajustes e diagnóstico |

`Monitor` publica um `EstadoPainel`, e as telas apenas o desenham. Tudo é desenhado em 1280×720 e redimensionado para a tela real.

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

No emulador, conecte em `10.0.2.2:35000`. Cenários: `normal`, `quente`, `semoleo`, `semsondas`, `p0133` e `desligado`. Com `--controle arquivo.txt`, o cenário muda em tempo real conforme o texto do arquivo.

## Ícone

O desenho está em `ferramentas/gerar-icone.mjs`, que gera os vetores do Android.
