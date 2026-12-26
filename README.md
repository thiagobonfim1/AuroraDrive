# Aurora Drive — launcher para central multimídia Android

Esqueleto (v0.1) de um launcher offline-first para centrais Android automotivas.
Alvo inicial: tela de ~9" (1024×600 ou 1280×720), Android 13. `minSdk 24`.

## O que já existe
- Tela inicial: relógio (respeita 12h/24h), cartão de mídia e barra de apps.
- Mídia universal: título, artista, capa e controles de qualquer player (via `MediaSession`).
- Gaveta com todos os apps; **segure um app para fixar/desafixar** na barra (salvo em DataStore).
- Registrado como app de tela inicial (HOME) e travado em paisagem.
- Botões grandes (≥ 72 dp) pensados para uso dirigindo.

## Como rodar
1. Abra a pasta no **Android Studio** (versão recente) e aguarde o Gradle sync.
   O Studio baixa o Gradle sozinho; se pedir, rode `gradle wrapper` para gerar o `gradlew`.
2. Gere o APK: `Build > Build APK(s)` (ou `./gradlew assembleDebug`).
   Saída: `app/build/outputs/apk/debug/app-debug.apk`.
3. Instale na central (pendrive, ou `adb connect <IP>` + `adb install -r app-debug.apk`).
4. Aperte HOME na central e escolha **Aurora Drive** como padrão ("Sempre").
5. Libere o acesso a notificações (para ler a música). Se a tela não abrir na sua central:
   ```
   adb shell cmd notification allow_listener app.aurora.drive/app.aurora.drive.service.MediaNotificationListener
   ```

## Compilar sem Android Studio (GitHub Actions)
Suba a pasta para um repositório no GitHub. O workflow `.github/workflows/build.yml` instala JDK, Android SDK e Gradle,
compila e publica o APK em **Actions > (última execução) > Artifacts > aurora-drive-debug-apk**.
Se o build falhar, abra o log da execução e envie o erro para ajuste.

## Testar sem a central
Crie um emulador "Tablet" (1024×600, API 33) e instale o app nele.

## Estrutura
```
app/src/main/java/app/aurora/drive/
├── MainActivity.kt          # entrada (HOME), onNewIntent fecha a gaveta
├── LauncherViewModel.kt     # estado: apps, barra fixada, mídia
├── data/                    # AppRepository, MediaRepository, SettingsStore
├── service/                 # MediaNotificationListener (necessário p/ mídia)
└── ui/                      # HomeScreen, ClockWidget, MediaCard, Dock, AppDrawer, theme/
```

## Fase 1 (v0.2.0) — concluída
- Clima na tela inicial (Open-Meteo, sem chave; mostra o último valor salvo quando está offline)
- Tela **Ajustes e diagnóstico**: launcher padrão, acesso à mídia, sobreposição e localização, com botão para corrigir cada um
- **Partida automática**: abre até 2 apps (ex.: música e navegação) a cada reinício do sistema
- Configurações salvas (barra de apps, partida, último clima) e restauradas após reinício

## Fase 2A (v0.3.0)
- Temas: escuro, claro e **automático** (sensor de luz com histerese; sem sensor, escurece das 18h às 6h) e 6 cores de destaque
- **Editor no celular**: servidor local protegido por PIN (Ajustes > Editor no celular); edita barra de apps, partida automática e tema
- **Backup/restauração** pelo editor (arquivo JSON)
- Widgets de terceiros (AppWidgetHost) ficam para a Fase 2B

## v0.3.1 — Abrir ao ligar
- `BootReceiver` + `BootStartService`: ao ligar a central, o Aurora Drive se traz para frente após um atraso configurável
  (necessário em centrais que abrem o launcher original por conta própria). Exige a permissão "Sobrepor outros apps".
- Ajustes mostra o último aviso de partida recebido, para diagnosticar centrais que não enviam BOOT_COMPLETED.

## v0.3.2 — Despertar da central (TS18 e similares)
- `WakeMonitorService` (serviço em primeiro plano): escuta tela ligada, energia conectada e avisos de quickboot e traz o launcher para frente.
- Log em Ajustes com cada aviso recebido e o resultado de cada tentativa (`visivel=sim/nao`), para ajustar por modelo de central.

## v0.3.3 — Vigilância ao ligar/acordar
- Depois de um aviso de partida/despertar, o launcher confere a cada 3 s por 40 s se está na frente e volta se o launcher original da central o cobrir
  (para se o usuário abrir outro app pelo launcher ou se a partida automática abrir apps).
- Ajustes > Diagnóstico mostra a versão instalada e quando foi instalada.

## v0.3.4 — Diagnóstico de partida
- Log registra quando o processo do app nasce ("processo ... iniciado") e Ajustes mostra há quanto tempo a central está ligada
  e há quanto tempo o Aurora Drive está em execução (indica se o firmware encerrou o app).

## v0.3.5 — Relatório de diagnóstico
- Ajustes > Relatório de diagnóstico: exporta um .txt (dispositivo, permissões, launchers HOME do sistema, configuração, log completo e apps instalados)
  para um destino escolhido; também pode ser baixado pelo editor no celular.
- Cada tentativa de trazer o launcher para frente agora registra `visivel=sim/nao`; as pares usam uma janela invisível de 1 px.

## v0.3.6 — Guarda do launcher (acessibilidade) — REMOVIDA na v0.3.9
- Serviço de acessibilidade que o próprio Android inicia e reinicia; ao ver uma janela do launcher original (HOME de outro pacote),
  traz o Aurora Drive de volta. Só lê o nome do app dono da janela (sem acesso ao conteúdo da tela).
- Log registra reconexões do serviço de mídia e da guarda.

## v0.3.7 — Gancho pelo serviço de mídia
- O serviço de acesso a notificações (mídia) é religado pelo sistema assim que o firmware encerra o app. `onListenerConnected`
  agora decide se o launcher deve voltar para frente: com "Acesso ao uso" liberado, só quando o launcher original estiver na frente;
  sem ele, quando o Aurora estava na frente ao ser encerrado.
- O serviço de Acessibilidade continua opcional (o Android o desativa a cada encerramento nesta central).

## v0.3.8
- Declara `PACKAGE_USAGE_STATS` no manifest; sem isso o app não aparece em Configurações > Acesso ao uso.

## v0.3.9
- Modo estrito: com "Acesso ao uso", o launcher só volta quando o app na frente é o launcher ORIGINAL (nunca por cima do instalador, Ajustes etc.).
  Sem a permissão: só a primeira tentativa (não insiste).
- Ignora o "renascimento" do processo logo após uma atualização do app e ganhou o botão "Pausar por 10 min".
- Guarda por Acessibilidade removida (o Android a desativava a cada encerramento do app).

## v0.3.10 — Decisão ao ligar mais robusta
- O app na frente é o último `ACTIVITY_RESUMED` das últimas 12 h (antes eram 2 min: se a central dormia por horas, a decisão dava "nada indica").
- A janela de "app recém-atualizado" caiu de 2 min para 30 s; a barra de status (systemui) não encerra mais a vigilância.
- O log de decisão agora mostra o que o app enxergou (acesso ao uso, app na frente e horário, estado salvo).

## Fase 2B (v0.4.0) — Widgets de outros apps
- Botão **Widgets** na barra abre uma página com widgets de qualquer app instalado (AppWidgetHost). Adicionar, configurar e remover.
- Os widgets só são atualizados enquanto o Aurora Drive está visível; os IDs ficam salvos e não entram no backup do editor (são específicos desta central).

## v0.5.0
- Widgets: tamanho natural em células (como nos celulares), com botões de largura/altura e ordem no modo Editar; página rola quando há muitos.
- Tema automático pelo **farol**: assistente de 3 passos compara as configurações do sistema com o farol desligado/ligado/desligado e aprende o sinal.
  Prioridade no Automático: farol > sensor de luz > horário.
- **Cor de destaque personalizada** (arco-íris, cores prontas, intensidade e brilho; também no editor do celular com seletor de cor).

## v0.5.1
- Widgets em **grade**: o launcher mede a área útil e oferece 5 grades (de "muito grande" a "muito pequena"); o conteúdo de cada widget é ampliado
  para preencher as células (ScaledWidgetFrame). Largura/altura no modo Editar agora são em células da grade.
- Ao acordar, se o firmware abrir um app dele (ex.: com.tw.music) e o Aurora estava na frente ao desligar, o Aurora volta para frente.

## v0.5.2
- Widgets: a escolha da grade saiu da página e virou um **menu lateral** (botão "Grade c × l" no cabeçalho), com as 5 grades sugeridas pela medida da tela
  e uma opção **personalizada** (colunas e linhas à escolha, com o tamanho aproximado da célula).

- **Cor dos botões da central** (Ajustes): atalho para o app Cor (`com.tw.color`) e, opcionalmente, o Aurora Drive aprende em 3 passos
  (vermelho, verde, azul) onde a central guarda essa cor e a sincroniza com a cor de destaque. Só grava depois de você permitir
  "Modificar configurações do sistema" e confirmar o sinal aprendido.
- A calibragem do farol agora indica quando uma configuração candidata não voltou ao valor original.

## v0.5.3
- **Cor dos botões**: agora grava no nó `/sys/class/tw/misc/led` (o que o app Cor da central faz: `0x00RRGGBB`, com o branco puro trocado por `0x78B4D2`) e mantém a cópia `COLOR_VALUE`.
  Antes só a cópia era gravada, então os botões não mudavam. A cor é reaplicada ao ligar/acordar (o app Cor devolve a cor dele a cada ligada).
- Dica de Ajustes: "Hibernar software" da central (lista de apps que não são encerrados ao dormir).

## Próximos passos (roadmap)
- [ ] Tema claro/escuro automático (sensor de luz / sinal do farol) e temas do usuário
- [ ] Editor de layout no celular (QR code/Wi-Fi) e backup/restauração de layout
- [ ] Widgets de terceiros (`AppWidgetHost`) — ex.: widget do Google Maps
- [ ] Mini-mapa offline (osmdroid) + atalho Waze/Maps
- [ ] OBD-II via Bluetooth (ELM327) com medidores
- [ ] Tela de diagnóstico: "por que não sou o launcher padrão?"
- [ ] Modo leve automático para centrais com pouca RAM
- [ ] Trocar para a sessão de mídia que começar a tocar (ver TODO em `MediaRepository`)

## Observações
- As versões de AGP/Kotlin/Compose no `build.gradle.kts` são fixas; atualize para as mais recentes se o Studio sugerir.
- Sem anúncios e sem telemetria por padrão.
