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
| Criação/edição de item com imagens reais via Photo Picker, filtros pela UI, exclusão forçada pela UI | **Pendente de verificação em emulador/dispositivo** |
| Rotação/morte de processo com rascunho + imagem em staging | **Implementado; teste manual de processo pendente** (testes de DraftStore/LocalImageStore/sweep cobrem as peças) |
| TalkBack, foco inicial/retorno em diálogos, IME/insets, back preditivo, fonte 200% real, 320dp/tablet/paisagem | **Pendente de verificação em emulador/dispositivo** (gate obrigatório do plano) |
| SQLite empacotado com JSON1 e WAL | **Verificado no host** com `BundledSQLiteDriver` (`sqlite-bundled-jvm`) em `BundledDriverTest`; smoke no aparelho ainda recomendado |
| Web intacto (`backend/`, `frontend/`, `docker-compose.yml`) | **Verificado por `git diff main`** (sem alterações) |

## 4.1 Correção pós-instalação em aparelho (2026-12-28)

O primeiro teste manual no aparelho (`ZF523Z6292`) ao criar o tipo “moeda” falhou com a mensagem genérica “Não foi possível criar o tipo.”. Causa raiz encontrada reproduzindo com `BundledSQLiteDriver` no host: no Room 2.8, com `setDriver` (modo driver, sem compatibilidade `SupportSQLite`), `RoomDatabase.withTransaction` ainda tenta o caminho legado de `SupportSQLiteOpenHelper` e lança `IllegalStateException: Cannot return a SupportSQLiteOpenHelper since no SupportSQLiteOpenHelper.Factory was configured with Room`. Corrigido em `RoomTransactionRunner` usando as APIs de driver `db.useWriterConnection { it.immediateTransaction { block() } }`. Adicionados: `BundledDriverTest` cobrindo o fluxo completo no SQLite empacotado (arquivo + WAL + triggers JSON1 + `json_remove` + reabertura + FK + exclusão forçada) e log da exceção em `TypesViewModel.createType`/`ItemFormViewModel.save` para falhas inesperadas. Confirmado no host: `testDebugUnitTest` (32 testes), `lintDebug` e `assembleDebug` verdes. O APK corrigido precisa ser reinstalado no aparelho (`adb install -r mobile/app/build/outputs/apk/debug/app-debug.apk`).

## 5. Pendências e riscos conhecidos (waiver necessário para “aprovado”)

1. **Sem emulador/dispositivo/emulador Android conectado** (`adb devices` vazio) neste ambiente: o gate de device do plano (`android-sketch.md` §9 e `android-reviews.md` §1.2) não foi executado. Critérios 4, 7 e 8 do sketch ficam **não verificados** até rodar em API 26 e API alvo, TalkBack, IME/back preditivo, Photo Picker/fallback, morte de processo, 320dp/tablet/fonte 200%. Não foi instalado emulador (exigiria nova autorização).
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
