# Collector Inventory

Sistema de inventário para colecionador: CRUD de itens organizados por **tipo de coleção** (HQ, Moedas, Cédulas etc.), com **campos customizáveis** definidos por template. Uso **offline e single-user**.

Este repositório contém o **MVP funcional** em Docker Compose: API NestJS + PostgreSQL + MinIO + interface React/Vite servida por nginx.

## Como rodar (Docker Compose)

Pré-requisitos: Docker e Docker Compose v2.

```bash
cp .env.example .env   # ajuste as credenciais locais se quiser
docker compose up -d --build
```

Depois abra **http://127.0.0.1:8080**.

- Apenas o `front` é publicado no host, em `127.0.0.1:8080` (loopback). `db`, `storage` e `back` ficam isolados na rede interna do projeto `collector_inventory` — nada é exposto na rede local/LAN.
- Volumes próprios do projeto: `collector_inventory_pgdata` e `collector_inventory_minio_data`. O compose não toca em containers/volumes de outros projetos.
- O `back` aguarda `db` e `storage` saudáveis, aplica as migrations Prisma e garante o bucket `item-images`.
- Healthcheck público: `curl http://127.0.0.1:8080/api/health` → `{"status":"ok","db":"ok","storage":"ok"}`.

Comandos úteis:

```bash
docker compose ps
docker compose logs -f back
docker compose exec db psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"   # credenciais do .env
docker compose exec storage ls /bitnami/minio/data
docker compose down        # para os serviços; preserva os volumes
```

> `docker compose down -v` apaga os volumes `pgdata` e `minio_data` deste projeto (perda total dos dados). Só use se quiser zerar o ambiente.

## O que está implementado no MVP

- **Tipos de coleção**: CRUD com nome único, descrição e editor de template. Ao criar, semeia em transação os campos de sistema **Nome** (`text`, posição 0) e **Estado de Conservação** (`select`, posição 1, default `good`, escala Mint…Poor) e a view de imagem **Principal**. Exclusão é bloqueada se houver itens, com exclusão forçada explícita (cascata em itens, valores, imagens e objetos no bucket).
- **Campos customizáveis**: `text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select` (opções `{id,label}`), `tags`, `url`. Tipo é imutável após criação; campos de sistema têm regras de bloqueio; remover opção de `select` em uso é bloqueado; excluir campo remove os valores em cascata (avisando a contagem).
- **Views de imagem**: cada tipo tem de 1 a 10 views; cada item exige exatamente uma imagem por view (JPG/PNG/WebP por magic bytes, até 10 MB). Upload/substituição via API/MinIO; imagens são servidas por streaming da API com ETag/304. Bucket privado, sem expor MinIO ao browser. Views com imagens não podem ser excluídas; adicionar view nova deixa itens existentes com imagem pendente até a edição.
- **Itens**: CRUD com `name` denormalizado, `quantity` inteiro ≥ 1 e `custom_data` JSONB com chave = id do campo. `POST`/`PUT` aceitam JSON ou `multipart/form-data` (`payload` + arquivos `image_<viewId>`) validando o template inteiro. Modal de criação/edição dinâmico, upload por view, tags com autocomplete e criação inline, guarda de alterações não salvas.
- **Busca e filtros dinâmicos**: `GET /api/items` com `collectionTypeId` obrigatório, busca `q`, filtros JSON `[{fieldId, op, value}]` (`eq`, `contains`, `in`, `gte`, `lte` conforme o tipo), paginação determinística, `totalItems` e `totalQuantity` (`SUM(quantity)`) no mesmo `WHERE`. SQL sempre parametrizado; GIN em `custom_data`.
- **Tags**: globais, únicas case-insensitive, com índice `item_tags` sincronizado na transação do item/campo. Endpoints de associação avulsa em `/api/items/:id/tags`.
- **Exclusões**: item remove imagens do bucket e associações; campo remove valores; tipo força remove apenas as chaves dos itens daquele tipo (nunca prefixo global).
- **Interface**: rotas `/itens`, `/itens/novo`, `/itens/:id/editar`, `/tipos`, `/tipos/:id`; tema MINSTREL/Nord claro e escuro (seletor Sistema/Claro/Escuro no sidebar, persistido em `localStorage`), fontes `briefing` empacotadas localmente, responsiva (320px→desktop), WCAG 2.2 AA (foco visível, diálogos nativos acessíveis, erros com resumo e vínculo, live regions, alvos de toque, zoom/reflow).
- **Operação**: logs estruturados com `requestId` e rotação (`json-file` 10MB×3), healthcheck com timeout, proteção de origem (`Origin` não local → `403`), headers de segurança/CSP no nginx, erros 413/502 do proxy em JSON, imagens base fixadas por digest e lockfiles commitados.

### Limites e decisões conhecidas

- Sem autenticação/multiusuário (single-user local; só loopback publicado).
- Sem conferência de contagem, status de verificação, timeline/histórico ou valor de mercado (fora do escopo do MVP).
- Tags criadas inline permanecem globais se o item for cancelado; não há tela de administração de tags.
- Backup automático não faz parte do MVP; use o runbook abaixo.
- A imagem oficial `minio/minio` não está disponível no Docker Hub; o compose usa `bitnamilegacy/minio` (MinIO 2025.5.24) fixado por digest. MinIO Community é AGPLv3 — relevante apenas se o app for redistribuído.
- O frontend usa React + TypeScript + Vite (decisão tomada no planejamento com os times; o README original deixava o framework em aberto).

## Uso rápido da interface

1. Abra `http://127.0.0.1:8080` → clique em **Criar tipo de coleção** e informe nome/descrição (ex.: `HQ`).
2. No editor do tipo, ajuste campos (ex.: `Distribuidora` como `select` com opções Marvel/DC, `Ano` como `integer`, `Super-heróis` como `tags`), renomeie a view `Principal` para `Capa` e adicione `Verso`.
3. Em **Ver itens**, clique em **Cadastrar primeiro item**, preencha o formulário dinâmico, envie uma imagem para cada view e salve.
4. Na lista, use busca, **Filtros**, chips removíveis e paginação; **Editar** altera campos/imagens; **Excluir** remove o item e seus arquivos.
5. Em **Tipos de coleção → Zona de risco** é possível excluir o tipo (com confirmação digitada quando há itens).

## API

Prefixo `/api`, proxy pelo nginx (`http://127.0.0.1:8080/api/...`). Contrato completo, envelopes de erro e matriz de filtros em [`docs/plans/poc-implementation.md`](docs/plans/poc-implementation.md).

| Método | Rota | Papel |
|---|---|---|
| `GET/POST` | `/collection-types` | Listar/criar tipos (cria campos de sistema + view Principal) |
| `GET/PUT/DELETE` | `/collection-types/:id` (`?force=true`) | Detalhe (campos/views com uso), editar, excluir |
| `GET/POST` / `PUT/DELETE` | `/collection-types/:typeId/fields[/:fieldId]` | CRUD de campos do template |
| `GET/POST` / `PUT/DELETE` | `/collection-types/:typeId/image-views[/:viewId]` | CRUD de views de imagem |
| `GET` | `/items?collectionTypeId=&q=&filters=&page=&pageSize=&sort=&order=` | Lista paginada com totais e filtros dinâmicos |
| `GET/POST/PUT/DELETE` | `/items[/:id]` | CRUD de itens (POST/PUT aceitam JSON ou multipart) |
| `POST/DELETE/GET` | `/items/:id/images` · `/items/:id/images/:imageId/file` | Substituir imagem por view, stream com ETag (delete bloqueado para view obrigatória) |
| `GET/POST` / `DELETE` | `/tags` · `/items/:id/tags[/:tagId]` | Tags globais e associação avulsa |
| `GET` | `/health` | Saúde de DB e storage com timeout |

Erros seguem `{ statusCode, code, message, details?, requestId }`; exemplos de detalhe usam `field` como `name`, `quantity`, `customData.<fieldId>`, `image_<viewId>`, `filters[i]...`.

## Tema e design system (MINSTREL)

- **Web**: `frontend/src/styles/tokens.css` é o adaptador local (primitivas Nord e escalas → tokens semânticos claro/escuro → tokens de componente); `fonts.css` + `public/fonts/` trazem o kit `briefing` (Oxanium/Open Sans/Noto Sans Mono, OFL, subset latin). `[data-theme='light'|'dark']` e `[data-font-kit='briefing']` ficam no `<html>`; `npm run check:contrast` valida os pares WCAG AA dos dois temas. O kit alternativo `nord-default` não é empacotado.
- **Android**: `mobile/app/src/main/java/com/collector/inventory/ui/theme/` mapeia os papéis semânticos para `ColorScheme` claro/escuro completos + `CollectorColors` (sem dynamic color, `surfaceTint = surface`), `Typography` com fontes do kit `briefing` em `res/font` e `Shapes` na escala Minstrel; `res/values*` define splash/janela/barras e o launcher em Nord. `TokenParityTest` compara tokens e contraste com o CSS web; `chart-*`/`syntax-*` e Noto Sans Mono não são usados no app (sem gráficos/editor de código).
- **Tema**: o padrão é seguir o sistema; na web o override é o seletor do sidebar e no app é **Aparência…** (menu do título do catálogo e menu overflow de Tipos), persistido localmente.

## App Android (standalone/offline)

Além do web, o repositório tem um app **Android nativo** em `mobile/` (projeto Gradle próprio, sem NestJS/nginx/Docker/HTTP/sincronização). Ele porta as regras de domínio do backend para Kotlin, usa Room/SQLite empacotado (JSON1, `PRAGMA foreign_keys=ON`, WAL) e guarda as imagens no armazenamento privado (`filesDir`). É single-user, sem permissão de INTERNET, `allowBackup=false` (desinstalar/limpar dados apaga o acervo) e tema MINSTREL/Nord claro e escuro que segue o sistema por padrão, com override persistido (Sistema/Claro/Escuro) em **Aparência…**.

- Stack: Kotlin, Jetpack Compose + Material 3, Navigation Compose, Room 2.8.5 + KSP + `sqlite-bundled`, `kotlinx.serialization`, Coroutines/Flow, ViewModel, Coil 3, DI manual.
- Build/test (JDK 21 e Android SDK com `platforms;android-37.2` + `build-tools;37.0.0`):
  ```bash
  export JAVA_HOME=~/.local/share/jdk21
  export ANDROID_HOME=~/Android/Sdk
  cd mobile
  ./gradlew assembleDebug          # APK em app/build/outputs/apk/debug/app-debug.apk
  ./gradlew testDebugUnitTest      # testes JVM/Robolectric (validador, filtros, Room, imagens, UI)
  ./gradlew lintDebug
  adb install -r app/build/outputs/apk/debug/app-debug.apk   # com device/emulador
  ```
- Planejamento, revisões e status de verificação (incluindo o gate pendente em emulador/dispositivo para TalkBack, IME/back preditivo, Photo Picker, morte de processo e fonte 200%): [`docs/plans/android-delivery.md`](docs/plans/android-delivery.md), [`android-sketch.md`](docs/plans/android-sketch.md), [`android-implementation.md`](docs/plans/android-implementation.md) e [`android-reviews.md`](docs/plans/android-reviews.md).

## Estrutura do repositório

```
backend/                 NestJS 11 + Prisma 6 + SDK S3 (MinIO)
  prisma/                schema, migration inicial (CHECKs, GIN, índices)
  src/                   módulos collection-types, items, tags, health, storage, common
  test/                  testes unitários Vitest (validador, filtros, magic bytes)
frontend/                React 19 + TypeScript + Vite
  src/                   api, components, hooks, lib, pages, styles (tokens/global)
  nginx.conf             SPA + proxy /api + headers/CSP + erros JSON
mobile/                  App Android Kotlin/Compose, Room/SQLite e storage privado
  app/src/main/java/     camadas data/, domain/, ui/ e AppContainer/App
  app/src/test/          testes JVM/Robolectric (domínio, SQL, imagens, Compose)
  app/schemas/           schema Room exportado (versionado)
docs/plans/              planos de planejamento, revisão e entrega (web e Android)
docs/briefing/           briefing original e transcrições
scripts/smoke.mjs        smoke test da API (Node 22+, sem dependências)
scripts/backup.sh        backup manual (pg_dump + volume MinIO)
docker-compose.yml       db, storage, back, front
.env.example             modelo de variáveis de ambiente
```

## Desenvolvimento e testes

```bash
# Backend (unitários + build)
cd backend && npm ci && npx prisma generate && npm test && npm run build

# Frontend (typecheck + build)
cd frontend && npm ci && npm run build

# Smoke test da API contra a stack no ar (cria e remove um tipo de teste; as tags do teste permanecem)
node scripts/smoke.mjs
```

Ver evidências de verificação (API, UI, acessibilidade e responsividade) em [`docs/plans/poc-delivery.md`](docs/plans/poc-delivery.md).

## Backup e operação

Backup automático está fora do MVP. Para uma cópia manual consistente (banco + imagens), pare apenas este projeto e rode o script:

```bash
docker compose stop front back   # sem escritores; db e storage continuam de pé para o dump/cópia
./scripts/backup.sh ./backups
docker compose up -d
```

O script gera `backups/pg-<timestamp>.sql.gz` e `backups/minio-<timestamp>.tar.gz`; restaure os dois em conjunto para manter banco e imagens coerentes. Nunca rode `docker compose down -v` de outros projetos; os nomes de projetos/volumes aqui são exclusivos (`collector_inventory_*`).

## Stack e arquitetura

- **Backend:** NestJS 11, conectado ao PostgreSQL via Prisma 6.
- **Frontend:** React 19 + TypeScript + Vite, servido por nginx com proxy `/api`.
- **Banco:** PostgreSQL 16.
- **Storage:** MinIO compatível com S3, rodando offline (`forcePathStyle: true`), bucket `item-images`.
- **Orquestração:** `docker-compose.yml` com `db`, `storage`, `back` e `front`.
- **Escopo:** single-user, sem autenticação/multiusuário nesta fase.
- **Desktop (Tauri):** fora do escopo por enquanto. Empacotar PostgreSQL + MinIO + NestJS como sidecars é pesado; um app Tauri standalone exigiria rever a stack (SQLite + imagens em pasta local).

## Infraestrutura (Docker Compose)

| Serviço | Papel | Volume / portas |
|---|---|---|
| `db` | PostgreSQL 16 | `pgdata`; apenas rede interna |
| `storage` | MinIO (API S3 9000, console 9001 interno) | `minio_data`; apenas rede interna |
| `back` | NestJS; acessa `db` e `http://storage:9000` | apenas rede interna; healthcheck `/api/health` |
| `front` | nginx servindo o build Vite e proxy `/api` → `back:3000` | `127.0.0.1:8080:80` |

- Bucket `item-images` criado na inicialização do MinIO/API; o browser acessa imagens via streaming da API.
- `item_images.file_path` guarda a chave do objeto no bucket.
- Licença do MinIO Community: AGPLv3 (relevante apenas se o app for distribuído).

## Modelo de dados

| Tabela | Papel |
|---|---|
| `collection_types` | Tipos de coleção (`id`, `name` único, `description`, timestamps). |
| `field_definitions` | Campos do template (`collection_type_id`, `name`, `field_type`, `required`, `options` JSONB `[{id,label}]`, `default_value` JSONB, `position`, `is_system`, `system_key`, timestamps). Único por `(collection_type_id, name)`. |
| `items` | Itens (`collection_type_id`, `name` denormalizado, `quantity` inteiro `DEFAULT 1 CHECK (quantity >= 1)`, `custom_data` JSONB, timestamps). |
| `collection_image_views` | Views de imagem obrigatórias do tipo (`collection_type_id`, `name`, `position`; único por `(collection_type_id, name)`). Cada view corresponde a 1 imagem do item. |
| `item_images` | Imagens do item (`item_id`, `image_view_id`, `file_path` chave do objeto, `mime_type`, `size_bytes`, `created_at`; único por `(item_id, image_view_id)`). |
| `tags` | Tags globais (`id`, `name` único case-insensitive via índice `lower(name)`, `created_at`). |
| `item_tags` | Associação N:N item↔tag (PK composta `(item_id, tag_id)`), índice derivado dos campos `tags` do `custom_data`. |

Índices: `items(collection_type_id, created_at desc, id desc)`, `items(collection_type_id, name)`, GIN em `items.custom_data` (`jsonb_path_ops`), `item_images(item_id)`, `item_tags(tag_id, item_id)`, `tags(name)`.

## Decisões principais

| Decisão | Escolha | Motivo |
|---|---|---|
| Armazenamento dos campos customizados | `items.custom_data` JSONB, chave = `id` do `FieldDefinition` | Simples, filtros JSONB com GIN; chave estável mesmo se o campo for renomeado. |
| Nome do item | `items.name` denormalizado | Evita extrair nome do JSONB; campo de sistema `Nome` continua no template. |
| Quantidade | Coluna rígida `items.quantity` (inteiro ≥ 1) | Lote homogêneo = 1 item com `quantity > 1`; total de peças = `SUM(quantity)`. |
| Escala de conservação | Semente global de 6 níveis (`Mint`…`Poor`) com `options` editáveis por tipo conforme regra de sistema | Padroniza todos os tipos; escala específica (Nota CGC/Sheldon) é campo comum criado pelo usuário. |
| Tipos de campo | `text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select`, `tags`, `url` | `select` cobre listas fixas com `{id,label}`; `tags` cobre múltiplos valores. |
| Opções de `select` | `[{id,label}]`; valor guarda `id`; UI exibe `label` | Renomear label não quebra valores; remover opção em uso é bloqueado. |
| Valor monetário | Sem valor de mercado/histórico; valor facial em centavos ou campo comum quando o tipo precisar | Coleções sem valor facial não carregam campo extra. |
| Tags | Tabela `tags` N:N + `item_tags` sincronizado; `custom_data` guarda ids | Permite filtro por `contains` e leitura rápida do item. |
| Filtros dinâmicos | `GET /items` com `collectionTypeId`, `filters: [{fieldId, op, value}]`, `page`, `pageSize`; `ItemsFilterService` com SQL parametrizado | Sem injeção; volume de centenas a milhares sem busca dedicada. |
| Imagens | Views de imagem por tipo, 1 imagem por view no bucket `item-images`; stream pela API | Browser não acessa MinIO; validação por magic bytes; troca substitui objeto. |
| Validação | Centralizada em `FieldValueValidator` | Evita duplicar regras entre telas e serviços. |
| Exclusões | Item: cascata + objetos; campo: cascata nos valores com aviso; tipo: bloqueia com itens, força explícita | Segurança por padrão. |

## Planejamento e revisões (times Orca)

- [`docs/plans/poc-sketch.md`](docs/plans/poc-sketch.md) — Feature Sketch (Product Owner, Designer UX, Designer UI).
- [`docs/plans/poc-implementation.md`](docs/plans/poc-implementation.md) — contrato, schema, regras e fatias (Basic Feature Implementation).
- [`docs/plans/poc-reviews.md`](docs/plans/poc-reviews.md) — revisões dos planos pelos times Review Backend/Frontend Implementation e resoluções.
- [`docs/plans/poc-delivery.md`](docs/plans/poc-delivery.md) — evidências de execução, testes e verificação final.
- [`docs/briefing/`](docs/briefing/) — briefing original, transcrições e imagens de referência.

## Em aberto / próximos passos (fora do MVP)

- Autenticação/multiusuário (hoje single-user em loopback).
- Conferência de contagem (`verified_quantity`/`last_verified_at`), timeline/histórico de alterações e valor de mercado.
- Reavaliação/limpeza automática de objetos órfãos no MinIO em falhas parciais (hoje best-effort com log e `failedObjects`).
- Backup automático/restauração assistida (hoje runbook manual).
- Migração de filtros de range/ILIKE para colunas tipadas/índices de expressão se o volume passar de dezenas de milhares de itens.
