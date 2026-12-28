# Entrega — app Android standalone/offline (Collector Inventory)

> Data: 2026-12-28. Base: `main` → branch de integração `feat/android` (worktree atual em `docs/android-delivery`). O web (`backend/`, `frontend/`, `docker-compose.yml`) não foi alterado.
> Módulo: `mobile/` (Gradle Kotlin DSL próprio, `:app`, `applicationId` `com.collector.inventory`, `minSdk 26`, `compileSdk` 37.2 / `targetSdk` 37).

## 1. O que foi entregue

- **Projeto Android nativo** em `mobile/`: Compose + Material 3, Navigation Compose com rotas type-safe, Room 2.8.5 + KSP + SQLite empacotado (`BundledSQLiteDriver`), `kotlinx.serialization`, Coroutines/Flow, ViewModel, DI manual (`AppContainer`), Coil 3 para arquivos locais. Sem Hilt, sem INTERNET, sem telemetria, `allowBackup=false` + `dataExtractionRules` bloqueando cloud backup/device transfer, `usesCleartextTraffic=false`.
- **Domínio portado do backend**: `FieldValueValidator` (9 tipos, limites, defaults, `false`/`0`, datas reais, URL `http(s)`, tags existentes, decimais `BigDecimal`), regras de campos de sistema (`name`/`conservation`), views 1–10 com bloqueios, itens com PUT/substituição total, tags inline com reuso case-insensitive, exclusões em cascata/forçada, códigos/`details.field` equivalentes.
- **Persistência**: schema Room com FKs CASCADE/RESTRICT, índices, uniques case-insensitive (`*_key` NFC + lowercase), triggers SQLite (quantidade ≥1, tipos, system_key, nomes, JSON válido) criados no `onCreate` e reproduzidos em migrations; `PRAGMA foreign_keys=ON`, WAL, `exportSchema` com `schemas/.../1.json`.
- **Filtros**: tabela interna `item_values` + `items.name_search`; decimal exato em micros (`Long`), busca `contains`/`q` com normalização Unicode em Kotlin, tags filtradas por campo; `FilterValidator`/`ItemFilterSql` com matriz estrita de operadores, SQL 100% parametrizado, totais `COUNT`/`SUM(quantity)` e página em lote na mesma transação; ordenação `(created_at DESC, id DESC)`.
- **Imagens**: `LocalImageStore` com staging (`filesDir/staging`), validação de magic bytes JPEG/PNG/WebP, limite 10 MB (rejeita >10 MB, não trunca), checagem de dimensões (decompression bomb), `usableSpace`, cópia para `filesDir/images/items/{itemId}/{viewId}/{uuid}.{ext}` com rollback preservando staging, resolução validada contra path traversal, sweep de staging com TTL/quarentena de órfãos.
- **Rascunhos**: `DraftStore` atômico em `filesDir/drafts`; formulário do item persiste snapshot/baseline/staging keys com debounce e restaura após morte de processo; `SavedStateHandle` só com `draftId`/metadados.
- **UI Compose**: telas de Tipos (criar/listar/excluir com bloqueio → Ajustes), Editor do tipo (abas Campos/Imagens/Ajustes, campos de sistema bloqueados, opções/default/posição, reordenação atômica, views com pendência/limites, zona de risco com exclusão forçada digitando o nome), Catálogo (seletor de tipo, busca, filtros em modal tela cheia no compacto, chips, paginação, totais com plurais, cards com thumbnail/placeholder de pendência, menu de ações), Formulário de item (campos na ordem `(position,id)`, defaults, quantidade com stepper, data com picker pt-BR + limpar, booleano três estados, select acessível, tags inline, slots de imagem com Photo Picker/GetContent fallback, staging, descarte, resumo de erros, foco/rolagem, guarda de alterações e diálogo de descarte), tema “ficha de catálogo” com todos os papéis M3 mapeados, layout adaptativo por largura/altura/fonte, insets/IME, edge-to-edge, recursos de plural pt-BR.
- **Observabilidade/erros**: `AppLogger` estruturado sem dados do acervo (só IDs/códigos/contagens/duração), tela bloqueante para falha de abertura/migração do DB com `opId` (sem fallback destrutivo), mapeamento de `DomainError`/exceções.
- **Planejamento/revisões**: `docs/plans/android-sketch.md`, `android-implementation.md`, `android-reviews.md` (com os Must resolvidos nos planos) e este relatório.

## 2. Branches e commits

- `docs/android-planning` — planos + revisões (merge `fefb13b` em `feat/android`).
- `feat/android-scaffold` — Gradle/version catalog/wrapper, manifest/backup rules, tema/tokens, navegação shell, `AppLogger`.
- `feat/android-data` — Room/schema/DAOs/migrations/triggers, repositórios, `LocalImageStore`, `DraftStore`, testes.
- `feat/android-domain` — validador, filtros SQL sobre `item_values`/`name_search`, serviços de tipos/itens/tags/manutenção, testes.
- `feat/android-ui` — ViewModels + telas Compose (tipos, editor, catálogo/filtros, formulário de item).
- `feat/android-hardening` — guardas do editor, foco/rolagem, plurais, testes de foco/dialog/Manifest.
- `docs/android-delivery` — README + este relatório.
- Tudo integrado em `feat/android` (merge commits); branches de fatia mantidas. Nada foi enviado ao `origin` (`scripts/push-branches.sh` só sob pedido).

## 3. Verificação executada (host, 2026-12-28)

Ambiente instalado/validado fora do repo: JDK 21 Temurin em `~/.local/share/jdk21`, Android SDK em `~/Android/Sdk` (`platforms/android-37.0`, `platforms/android-37.2`, `build-tools/37.0.0`, `platform-tools`), Gradle wrapper 9.9.4.

Comandos executados em `mobile/` (com `JAVA_HOME=~/.local/share/jdk21` e `ANDROID_HOME=~/Android/Sdk`):

| Comando | Resultado |
|---|---|
| `./gradlew testDebugUnitTest` | **32 testes, 0 falhas** |
| `./gradlew lintDebug` | **BUILD SUCCESSFUL** (sem erros fatais) |
| `./gradlew assembleDebug` | **APK debug** em `mobile/app/build/outputs/apk/debug/app-debug.apk` (~20 MB) |
| `./gradlew assembleRelease` | **APK release unsigned** em `mobile/app/build/outputs/apk/release/app-release-unsigned.apk` (~15 MB) |

Classes de teste (JVM/Robolectric): `FieldValueValidatorTest` (validador, opções, defaults, tags, decimais, datas/URL), `ItemFilterSqlTest` (matriz de filtros, injeção, `in`, decimais, erros), `RoomDatabaseTest` (FKs, triggers não-JSON, cascatas, paginação determinística, `item_values`), `JdbcSqlTest` (schema Room exportado + triggers completos + JSON1 `json_remove`/`json_valid` em SQLite real via sqlite-jdbc), `LocalImageStoreTest` (magic bytes, 10 MB, path traversal, cópia/substituição, sweep/quarentena, DraftStore), `MaintenanceServiceTest` (draft mantém staging, TTL, quarentena), `ServiceDomainTest` (seed de sistema, regras de sistema/opções, views, itens, filtros por `item_values`/tags em dois campos, defaults, PUT total, atualização/substituição/exclusão de imagens, exclusão forçada de tipo), `TokenParityTest` (tokens CSS × paleta/M3), `ManifestTest` (sem permissões `android.permission.*`, allowBackup=false, cleartext=false, `data_extraction_rules`), `BundledDriverTest` (fluxo completo com `BundledSQLiteDriver` real via `sqlite-bundled-jvm`: criar tipo, campo, tags, item com imagem, filtros, triggers JSON1, `json_remove`, reabertura WAL, FK e exclusão forçada), `AppLoggerTest` (campos estruturados), `ComposeSmokeTest` (diálogos e campos com semântica), `AppUiTest` (fluxo Robolectric: catálogo vazio → formulário → erro de imagem/sumário → descarte → tipos → editor → criar campo e persistir).

## 4. Critérios de aceite — status

| Critério | Status |
|---|---|
| `./gradlew assembleDebug` gera APK; app sem INTERNET/permissões; backup desligado | **Verificado no host** |
| Paridade de domínio (validação, sistema, tags, filtros, paginação/totais, exclusões, imagens) | **Verificado por testes JVM/Robolectric + JDBC SQL** (detalhes acima) |
| Fluxo UI básico (catálogo vazio → form → validação → descarte → editor → campo) | **Verificado em teste Compose/Robolectric** |
| Criação/edição de item com imagens reais via Photo Picker, filtros pela UI | **Verificado parcialmente em aparelho (Android 13)**: criar tipo/campo/view, item com 2 imagens reais via Photo Picker, catálogo/totais, edição e abertura de filtros; exclusão forçada pela UI ainda pendente |
| Rotação/morte de processo com rascunho + imagem em staging | **Implementado; teste manual de processo pendente** (testes de DraftStore/LocalImageStore/sweep cobrem as peças) |
| Responsividade, fonte 200%, 320dp, paisagem, tablet simulado e anel de foco por teclado | **Verificado em aparelho (Android 13)** em 393dp/320dp, fonte 200%, paisagem 785×339dp e tablet simulado 800dp; foco visível com TAB |
| TalkBack, foco inicial/retorno em diálogos, IME/insets, back preditivo, API 26 e morte de processo | **Pendente de verificação em aparelho/emulador** (gate obrigatório do plano) |
| SQLite empacotado com JSON1 e WAL | **Verificado no host** (`BundledDriverTest` com `sqlite-bundled-jvm`) **e em aparelho Android 13** (criar tipo/item, imagens, filtros e leitura no catálogo) |
| Web intacto (`backend/`, `frontend/`, `docker-compose.yml`) | **Verificado por `git diff main`** (sem alterações) |

## 4.1 Correção pós-instalação em aparelho (2026-12-28)

O primeiro teste manual no aparelho (`ZF523Z6292`) ao criar o tipo “moeda” falhou com a mensagem genérica “Não foi possível criar o tipo.”. Causa raiz encontrada reproduzindo com `BundledSQLiteDriver` no host: no Room 2.8, com `setDriver` (modo driver, sem compatibilidade `SupportSQLite`), `RoomDatabase.withTransaction` ainda tenta o caminho legado de `SupportSQLiteOpenHelper` e lança `IllegalStateException: Cannot return a SupportSQLiteOpenHelper since no SupportSQLiteOpenHelper.Factory was configured with Room`. Corrigido em `RoomTransactionRunner` usando as APIs de driver `db.useWriterConnection { it.immediateTransaction { block() } }`. Adicionados: `BundledDriverTest` cobrindo o fluxo completo no SQLite empacotado (arquivo + WAL + triggers JSON1 + `json_remove` + reabertura + FK + exclusão forçada) e log da exceção em `TypesViewModel.createType`/`ItemFormViewModel.save` para falhas inesperadas. Confirmado no host: `testDebugUnitTest` (32 testes), `lintDebug` e `assembleDebug` verdes. O APK corrigido precisa ser reinstalado no aparelho (`adb install -r mobile/app/build/outputs/apk/debug/app-debug.apk`).

## 4.2 Correções de responsividade e acessibilidade pós-teste em aparelho (2026-12-28)

Testes feitos no Redmi Note 5 (`whyred`, Android 13 / API 33, 1080×2160 @ 440 dpi ≈ 393 dp de largura) via `adb` + Photo Picker real, com auditoria paralela dos subagentes de acessibilidade e de acabamento visual (impeccable). Problemas encontrados e corrigidos:

- **Cartões do editor do tipo**: os 3–4 botões de 48 dp ficavam na mesma `Row` do texto e espremiam o conteúdo (“🔒 sistema” e metadados viravam coluna vertical). Agora o cartão tem título + `Badge("Sistema")` em linha própria, metadados em `bodySmall` (sans; `labelMedium` deixou de ser monospace), ações em `FlowRow` abaixo (↑/↓, Editar/Fechar, Excluir campo com nome acessível), `key(field.id)` e foco no botão Editar após reordenação; `ViewEditorRow` também empilhou campo e ações; abas usam `PrimaryScrollableTabRow` (não quebra “Imagens” em 200%); emojis “🔒/⚠” removidos.
- **Catálogo**: virou um único `LazyVerticalGrid` com cabeçalho, chips, totais, grade e paginação como itens roláveis (funciona em paisagem curta); busca/totais empilham em <360 dp ou fonte ≥150%; grade usa `GridCells.Adaptive(280dp)` (2 colunas em paisagem/tablet, 1 em retrato/200%); `ItemCard` empilha miniatura/overflow e conteúdo em <360 dp ou 200%, título sem `maxLines`, bordas interativas com `outline` (≥3:1); paginação com botões em `Row` full-width e anúncio `liveRegion`.
- **Formulário de item**: linha de quantidade com campo `weight(1f)` entre −/+ e botões com nomes acessíveis (“Diminuir/Aumentar quantidade”, − desabilitado em 1); rótulos “(obrigatório)” longos passaram para `supportingText` (“Obrigatório”), evitando corte de “Estado de Conservação (obrigatório)”; slots de imagem com um único placeholder (sem texto sobreposto), ações em `FlowRow`, foco no botão de escolher/trocar com descrição “Escolher imagem — {view}”, prévia “Prévia — {view} de {nome}”, `liveRegion` em “Processando imagem…”, plural correto “Falta 1 imagem”/“Faltam N imagens”, barra inferior única com `imePadding` e conteúdo centralizado (`max 720dp`).
- **Diálogos/overlays**: `ConfirmDialog`, `DiscardChangesDialog` e `FilterDialog` com rolagem, `safeDrawingPadding`/`imePadding`, `paneTitle`, bordas/`outline`; descarte sempre empilha quando há 3 ações; filtros abrem em tela cheia no compacto e em `fontScale ≥ 1.5`, ações empilhadas full-width, chips de seleção com ícone de check (não só cor).
- **Acessibilidade**: `LocalRippleThemeConfiguration = RippleDefaults.InsetFocusRingThemeConfiguration` (anel de foco visível validado com TAB no aparelho); `ErrorBanner`/`ErrorSummary` com borda `error` e `liveRegion`; textos de carregamento com `liveRegion = Polite`; `BooleanField`/`TagsField` recebem foco no primeiro controle (sem parada de foco sem ação) e rádios anunciam “Campo: opção”; títulos com ellipsis; `ScreenHeading` sem limite de linhas; `FieldEditorForm` corrigido para não nascer “sujo” quando não houve edição.
- **Evidência em aparelho (API 33)**: criar tipo “moeda” (após corrigir a transação Room com `useWriterConnection`/`immediateTransaction`), criar campo “Ano” (inteiro), adicionar view “Verso”, cadastrar item “Moeda 1” com 2 imagens reais selecionadas via Photo Picker (miniaturas e prévia renderizadas), totais “1 item · 1 peça”, abrir edição, abrir filtros, validar editor em 320 dp (`wm size 880x1920`), fonte 200% (`font_scale 2.0`), paisagem 785×339 dp (`cmd window user-rotation lock 1`) e tablet simulado 800 dp (`wm size 1800x2800`, density 360). Configurações do aparelho restauradas ao final.
- **Testes host após mudanças**: `testDebugUnitTest` (32 testes), `lintDebug` e `assembleDebug` verdes.

## 5. Pendências e riscos conhecidos (waiver necessário para “aprovado”)

1. **Gate de device parcialmente cumprido** no Redmi Note 5 Android 13 (API 33): fluxo principal, Photo Picker real, 320dp, 393dp, fonte 200%, paisagem, tablet simulado e foco visível com TAB foram verificados via `adb` (§4.2). Ainda ficam **não verificados**: TalkBack real (voz/foco inicial e retorno em diálogos), back preditivo, IME/insets em todos os campos, API 26–29 (fallback do Photo Picker), morte de processo com rascunho/staging, rotação preservando estado e tablet físico. Não foi instalado emulador.
2. **Testes Compose/Robolectric não cobrem diálogos com `TextField`**: foi observado que `TextField` dentro de `Dialog` + idling do Compose/Robolectric trava o teste (AppNotIdle) neste ambiente; por isso os fluxos de diálogo com campos (criar tipo, exclusão forçada, filtros) foram validados por testes de serviço/ViewModel-like e ficam para o device. Diálogos sem campo e formulários inline são cobertos por testes Compose.
3. **Room em Robolectric** usa o SQLite de framework nos testes gerais (sem JSON1); triggers/JSON1 completos são validados no `JdbcSqlTest` (schema exportado + `sqlite-jdbc`) e o caminho de produção com `BundledSQLiteDriver` é validado no host em `BundledDriverTest` via `sqlite-bundled-jvm`. O smoke no aparelho ainda é recomendado.
4. **Foco inicial em diálogo** (`FocusRequester`) está implementado, mas a asserção de foco não passou no teste Robolectric (janela de diálogo); validar com TalkBack/device.
5. **Sem câmera, sem backup/exportação, `allowBackup=false`**: perda total ao desinstalar/limpar dados/perder aparelho é risco aceito explicitamente no MVP.
6. **Performance de filtros `contains`/`q`** faz varredura restrita; meta p95 <300 ms com 5k itens não foi medida em device (não há benchmark/emulador); medir no primeiro device e considerar otimização se necessário.
7. **APK release unsigned / sem keystore**: MVP entrega debug; release configurado sem segredo no repositório.
8. **Itens de polimento** (não bloqueiam o MVP): grade/tabela expandida usa 2 colunas fixas em vez de painel lateral completo do editor; `in`/filtros usam modal; `material-icons-core` + símbolos; textos majoritariamente inline em pt-BR (plurais de itens/peças em `strings.xml`); `AppLogger` em logcat; sem trilha de auditoria persistente (decisão explícita).

## 6. Como rodar

```bash
export JAVA_HOME=~/.local/share/jdk21        # JDK 21 (ou outro ≥17 compatível com AGP 9.5)
export ANDROID_HOME=~/Android/Sdk
cd mobile
./gradlew assembleDebug                      # APK debug em app/build/outputs/apk/debug/
./gradlew testDebugUnitTest                  # 32 testes JVM/Robolectric
adb install -r app/build/outputs/apk/debug/app-debug.apk   # com aparelho/emulador conectado
```

`mobile/local.properties` (gitignored) pode apontar `sdk.dir=...` alternativamente a `ANDROID_HOME`. O app não requer permissões, rede ou servidor; todo o acervo (SQLite + imagens + rascunhos) fica no armazenamento privado do app.
