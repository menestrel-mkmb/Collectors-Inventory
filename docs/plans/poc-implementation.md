# Plano — Basic Feature Implementation (contratos, dados e funcionalidades)

> Origem: time Orca **Basic Feature Implementation** (Developer - Backend, Developer - Frontend, Designer - UX, Designer - UI) consultado em 2026-12-28; revisado pelos times **Review Backend Implementation** e **Review Frontend Implementation** (ver `docs/plans/poc-reviews.md`).
> Stack: NestJS + Prisma/PostgreSQL, MinIO (S3, `forcePathStyle`), React + TypeScript + Vite, nginx no `docker-compose`.

## 1. Decisões fechadas

- **IDs inteiros** (`SERIAL`/`Int @id @default(autoincrement())`); chaves de `custom_data` são o `id` do `FieldDefinition` em string.
- **Campos de sistema** identificados por `system_key` estável (`name`, `conservation`), não por nome/posição:
  - `name`: **Nome** (`text`, obrigatório, posição 0, default editável opcional usado quando `name` do item é omitido). Só `position` e `defaultValue` editáveis; nome/tipo/obrigatório/options bloqueados.
  - `conservation`: **Estado de Conservação** (`select`, obrigatório, posição 1, default `good`). `options`, `defaultValue` e `position` editáveis; nome/tipo/obrigatório bloqueados.
  - Semente de options: `[{id:"mint",label:"Mint"},{id:"near_mint",label:"Near Mint"},{id:"excellent",label:"Excellent"},{id:"good",label:"Good"},{id:"fair",label:"Fair"},{id:"poor",label:"Poor"}]`. A "escala global" do README é a semente padrão; as options seguem a regra de sistema (adicionar/renomear label; remover opção em uso ou igual ao default → `409 SELECT_OPTION_IN_USE`).
- **Options de select**: array não vazio de `{id,label}`; `id` único casa `^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$`, label 1–120 chars; `custom_data`/`default_value` guardam `id`; UI exibe `label`.
- **Tipo de campo imutável** após criação (inclusive customizado) → `409 FIELD_TYPE_IMMUTABLE`.
- **Nome do item** mora em `items.name` (denormalizado, nunca em `custom_data`); filtros pelo campo Nome usam `items.name`.
- **Criação de tipo** recebe somente `{name, description?}` e semeia em transação os 2 campos de sistema + view `Principal` (posição 0). Sempre ≥1 view; máximo 10 views e 10 arquivos por item.
- **Ordem** de campos/views é sempre `(position, id)`; posições podem empatar (sem unique). O frontend faz swap com dois PUTs e recarrega em caso de erro.
- **Exclusão de view**: bloqueia última (`409 LAST_IMAGE_VIEW`) e view com imagens (`409 VIEW_HAS_IMAGES`, `imageCount`). Sem exclusão forçada de view. Nova view em tipo com itens deixa itens antigos com imagem pendente (thumbnail = primeira view com imagem ou `null`; PUT do item exige imagem para todas as views).
- **Exclusão de campo**: cascata remove a chave de `custom_data` de todos os itens do tipo (e sincroniza `item_tags` se for `tags`); retorna `affectedItems`. `usageCount` no campo = itens com a chave presente.
- **Exclusão de tipo**: bloqueada se houver itens (`409 COLLECTION_TYPE_HAS_ITEMS`, `itemCount`); `?force=true` coleta as chaves exatas dos itens do tipo, apaga itens (cascata imagens/tags), depois tipo (campos/views) e por fim os objetos no bucket (best-effort; nunca usa prefixo global `items/`).
- **Item completo**: `POST /api/items` é sempre `multipart/form-data` (`payload` JSON + `image_<viewId>` para todas as views). `PUT /api/items/:id` aceita JSON (se todas as views já têm imagem) ou multipart (arquivos novos substituem; views sem imagem existente exigem arquivo). `collectionTypeId` é imutável no PUT. PUT é substituição total: `name` obrigatório; `quantity` omitida = 1; `customData` é o novo mapa completo (campo obrigatório omitido usa default ou erro; opcional omitido é removido; `false` e `0` são valores válidos e preservados; `""`/`[]`/`null` contam como ausentes).
- **DELETE de imagem** (`DELETE /api/items/:id/images/:imageId`): existe por contrato, mas remove a imagem só se a view continuar com imagem; como há 1 imagem por view, responde `409 VIEW_REQUIRES_IMAGE` (substituição é via POST images ou PUT item). A UI só substitui imagens.
- **Representação canônica de valores**: `text`/`textarea`/`url` string (url `http(s)://`, até 2048); `integer` número JSON inteiro seguro (|v| ≤ 2^31-1); `decimal` número JSON finito (|v| ≤ 1e12, até 6 casas decimais; entrada `9.8` em ponto); `date` string `YYYY-MM-DD` de calendário válido; `boolean` booleano; `select` id string; `tags` array de ids inteiros de tag (sem duplicatas; máx. 100).
- **Limites de entrada**: tipo/campo/view name 1–100 chars (trim; único case-insensitive no escopo), descrição 0–2000, tag 1–60 normalizada (trim + espaços colapsados; única case-insensitive), texto 1–5000, textarea 1–20000; máx. 50 campos, 10 views, 20 filtros, 100 valores em `in`, `q` 200; `pageSize` 1–100 (default 24). `usageCount`/`affectedItems` = itens com chave presente; `imageCount` = linhas em `item_images`.
- **Tags**: `item_tags` é índice derivado (união dos ids de todos os campos `tags`), sincronizado na mesma transação do item/associações. Fonte de verdade dos campos é `custom_data`; filtro `tags contains` usa `custom_data @> jsonb_build_object(fieldId, jsonb_build_array(tagId))` (GIN). `POST/DELETE /items/:id/tags` exige `fieldId` quando o tipo tem 0 ou 2+ campos `tags`; com exatamente 1 campo, pode omitir. Remover a última tag de campo obrigatório → `409 FIELD_REQUIRED`. Tag criada inline permanece global se o item for cancelado (limitação aceita).
- **Imagens**: bucket `item-images`; jpg/png/webp por **magic bytes**; 10 MB por arquivo (limite único backend/UI); `limits.files = 10` e nginx `client_max_body_size 120m`; chave `items/{itemId}/{viewId}/{uuid}.{ext}`; `file_path` guarda a chave; URL inclui `?v=<token>` derivado da chave para invalidar cache após substituição. Stream do MinIO via `StreamableFile` (sem buffer/base64), `Content-Type`, `Content-Length`, `ETag` (If-None-Match → 304), `Cache-Control: private, max-age=300`, `X-Content-Type-Options: nosniff`; objeto ausente → `404 IMAGE_NOT_FOUND`; falha MinIO → `502 STORAGE_ERROR`.
- **Filtros**: `collectionTypeId` obrigatório em `GET /items` (400 se ausente; 404 se tipo não existe). Matriz estrita de operador×tipo (abaixo); todas parametrizadas (`Prisma.sql`/`Prisma.join`), nunca interpolar valores. `contains` textual usa `POSITION(LOWER($v) IN LOWER(col)) > 0` (case-insensitive, sem wildcards). Totais e lista no mesmo `WHERE` e mesma transação; `COUNT`/`SUM(quantity)` convertidos para number; `totalPages = Math.max(1, ceil(totalItems/pageSize))`; página pedida é limitada a `[1,totalPages]`; ordenação com tie-break `id` na mesma direção.
- **Atualização**: `updatedAt` do item muda em edição de campos/tags e também ao substituir/remover imagens.
- **Erros**: envelope `{ statusCode, code, message, details?, requestId }`; `message` em pt-BR pronta para exibir; `details` = array `{ field, code, message, ... }` com `field` em `name`, `description`, `quantity`, `collectionTypeId`, `customData`, `customData.<fieldId>`, `image_<viewId>`, `options`, `defaultValue`, `filters[i]...`. Códigos por status abaixo.
- **Segurança/infra**: somente `front` publicado em `127.0.0.1:8080`; `db`, `storage` e `back` sem portas no host (acesso via `docker compose exec`). Credenciais em `.env` (gitignored) com `.env.example`; bucket privado. Middleware rejeita métodos mutantes com `Origin` não-local (`403 FORBIDDEN_ORIGIN`). Sem auth (single-user local). Backend não-root na imagem; lockfile + `npm ci`; logs com `requestId` sem payload/dados sensíveis; health com timeout de 2s; backup automático fora do MVP (runbook manual no README); MinIO AGPL documentado.
- **Storage image**: `bitnamilegacy/minio:latest` (MinIO 2025.5.24; imagens oficiais `minio/minio` indisponíveis no Docker Hub), data dir `/bitnami/minio/data`, `MINIO_ROOT_USER/PASSWORD`; bucket criado pelo backend no startup (retry) e por `MINIO_DEFAULT_BUCKETS` se suportado. Console não publicado.

## 2. Contrato de API (`/api`)

Envelope de erro: `{ "statusCode": 400, "code": "VALIDATION_ERROR", "message": "Dados inválidos.", "details": [{ "field": "customData.5", "code": "INVALID_VALUE", "message": "..." }], "requestId": "..." }`.

### Códigos
| Status | Códigos |
|---|---|
| 400 | `VALIDATION_ERROR`, `INVALID_FILTERS` |
| 403 | `FORBIDDEN_ORIGIN` |
| 404 | `NOT_FOUND`, `IMAGE_NOT_FOUND` |
| 409 | `COLLECTION_TYPE_EXISTS`, `COLLECTION_TYPE_HAS_ITEMS`, `FIELD_EXISTS`, `FIELD_TYPE_IMMUTABLE`, `SYSTEM_FIELD_LOCKED`, `SELECT_OPTION_IN_USE`, `IMAGE_VIEW_EXISTS`, `VIEW_HAS_IMAGES`, `LAST_IMAGE_VIEW`, `VIEW_REQUIRES_IMAGE`, `TAG_EXISTS`, `FIELD_REQUIRED` |
| 413 | `FILE_TOO_LARGE` |
| 415 | `UNSUPPORTED_MEDIA_TYPE` |
| 502 | `STORAGE_ERROR` |
| 500 | `INTERNAL_ERROR` |
| 503 | `SERVICE_UNAVAILABLE` (health) |

Erros Prisma `P2002` → 409 `CONFLICT`/código específico quando aplicável, `P2025` → 404 `NOT_FOUND`, `P2003` → 409 `CONFLICT`; desconhecidos → 500 genérico com `requestId` (stack só no log). Nginx devolve JSON no envelope para 413/502.

### Collection types / fields / views
| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/api/collection-types` | Lista `{ id, name, description, itemCount, totalQuantity, fieldCount, imageViewCount, createdAt, updatedAt }` (agregações em lote, sem N+1). |
| `POST` | `/api/collection-types` | `{ name, description? }`; nome obrigatório/único case-insensitive; cria campos de sistema + view `Principal` em transação. Retorna tipo completo (`201`). |
| `GET` | `/api/collection-types/:id` | Tipo com `fields` (ordenados `position,id`, com `usageCount`), `imageViews` (com `usageCount` = imagens) e `itemCount/totalQuantity`. |
| `PUT` | `/api/collection-types/:id` | `{ name?, description? }`; valida unicidade. |
| `DELETE` | `/api/collection-types/:id?force=true` | Sem itens: deleta. Com itens sem `force`: `409` com `itemCount`. Com `force`: cascata + objetos exatos; retorna `{ deleted: true, deletedItems, deletedObjects, failedObjects }`. |
| `GET` | `/api/collection-types/:typeId/fields` | Lista campos com `usageCount`. |
| `POST` | `/api/collection-types/:typeId/fields` | `{ name, fieldType, required?, options?, defaultValue?, position? }`; `position` omitida = append (`max+1`). Valida limites, nome único, options/default. |
| `PUT` | `/api/collection-types/:typeId/fields/:fieldId` | Edita `name`/`required` (custom), `options`/`defaultValue`/`position` (conforme regras de sistema). Valores inalterados enviados no payload são aceitos. `fieldType` diferente → `409 FIELD_TYPE_IMMUTABLE`; violação de sistema → `409 SYSTEM_FIELD_LOCKED`; remover opção em uso/default → `409 SELECT_OPTION_IN_USE` com details `{optionId, usageCount}`. |
| `DELETE` | `/api/collection-types/:typeId/fields/:fieldId` | Sistema → `409 SYSTEM_FIELD_LOCKED`; custom → cascata de valores + sync tags; retorna `{ deleted: true, affectedItems }`. |
| `GET` | `/api/collection-types/:typeId/image-views` | Lista views com `usageCount`. |
| `POST` | `/api/collection-types/:typeId/image-views` | `{ name, position? }`; único no tipo; máximo 10 views. |
| `PUT` | `/api/collection-types/:typeId/image-views/:viewId` | `{ name?, position? }`. |
| `DELETE` | `/api/collection-types/:typeId/image-views/:viewId` | Última → `409 LAST_IMAGE_VIEW`; com imagens → `409 VIEW_HAS_IMAGES` (`imageCount`). |

### Items / images / tags / health
| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/api/items?collectionTypeId=&q=&filters=&page=1&pageSize=24&sort=createdAt&order=desc` | `collectionTypeId` obrigatório. `filters` JSON URL-encoded `[{fieldId, op, value}]`; `sort` ∈ `createdAt, updatedAt, name, quantity`; `order` ∈ `asc, desc`; `pageSize` 1..100. Retorna `{ items, meta: { page, pageSize, totalItems, totalPages, totalQuantity } }`. |
| `GET` | `/api/items/:id` | Item completo (shape abaixo). |
| `POST` | `/api/items` | multipart `payload` JSON + `image_<viewId>` para todas as views; `201` com item completo. |
| `PUT` | `/api/items/:id` | JSON ou multipart; substituição total; exige imagem existente ou nova para cada view; `collectionTypeId` diferente → `400`. |
| `DELETE` | `/api/items/:id` | Apaga item (cascata) e objetos MinIO; retorna `{ deleted: true, deletedObjects, failedObjects }`. |
| `POST` | `/api/items/:id/images` | multipart `file` + `imageViewId`; upsert/substituição da view; retorna imagem atualizada; atualiza `updatedAt` do item. |
| `DELETE` | `/api/items/:id/images/:imageId` | Remove só se a view continuar com imagem; caso contrário `409 VIEW_REQUIRES_IMAGE` (com 1 imagem/view, sempre 409). |
| `GET` | `/api/items/:itemId/images/:imageId/file` | Stream da imagem com headers/ETag/304; valida que a imagem pertence ao item (`404` caso contrário). |
| `GET` | `/api/tags?q=` | Lista tags `{id,name}` ordernadas por nome, filtro `q` case-insensitive (limite 500). |
| `POST` | `/api/tags` | `{ name }` normalizado; duplicata case-insensitive → `409 TAG_EXISTS` com `details:[{field:"name", code:"TAG_EXISTS", message, existing:{id,name}}]`. |
| `POST` | `/api/items/:id/tags` | `{ tagId, fieldId? }`; adiciona ao campo `tags` (regra de campo único acima); retorna item atualizado; idempotente se já presente. |
| `DELETE` | `/api/items/:id/tags/:tagId?fieldId=` | Remove do campo (regra acima); campo obrigatório que ficaria vazio → `409 FIELD_REQUIRED`; idempotente se ausente. |
| `GET` | `/api/health` | DB/SELECT 1 e storage/HeadBucket com timeout 2s; `200 {status:"ok", db:"ok", storage:"ok"}` ou `503 {status:"error", db, storage}` (sem segredos). |

#### Shape do item (lista e detalhe)
```json
{
  "id": 7,
  "collectionTypeId": 1,
  "name": "Amazing Spider-Man #300",
  "quantity": 2,
  "customData": { "3": "Marvel", "4": [12, 15], "5": 9.8, "6": "near_mint" },
  "tags": [{ "id": 12, "name": "Homem-Aranha" }, { "id": 15, "name": "Venom" }],
  "images": [{
    "id": 31, "imageViewId": 2, "imageViewName": "Capa", "viewPosition": 0,
    "url": "/api/items/7/images/31/file?v=abc123", "mimeType": "image/jpeg", "sizeBytes": 12345
  }],
  "thumbnailUrl": "/api/items/7/images/31/file?v=abc123",
  "createdAt": "2026-12-28T12:00:00.000Z",
  "updatedAt": "2026-12-28T12:00:00.000Z"
}
```
- `tags` é a união ordenada por nome (exibição); a edição por campo usa `customData[fieldId]` (arrays de ids) + a definição do tipo. `thumbnailUrl` = primeira view por `(position,id)` que tenha imagem, ou `null`. `images` ordenadas por `(viewPosition, imageViewId)`.

#### Payload de item
```json
{
  "collectionTypeId": 1,
  "name": "Amazing Spider-Man #300",
  "quantity": 2,
  "customData": { "3": "Marvel", "4": [12, 15], "5": 9.8, "6": "near_mint" }
}
```
- `name`: string 1–200 (create) ou obrigatória no PUT (fallback: default do campo Nome se existir); `quantity`: inteiro ≥1 (default 1; inválido → erro); `customData`: chaves = ids de campos do tipo exceto o campo Nome; chaves desconhecidas ou do campo Nome → erro. Obrigatórios ausentes usam `defaultValue` quando existir; senão `REQUIRED`. `Estado de Conservação` default `good`. Tag ids precisam existir (`TAG_NOT_FOUND` em details).

#### Filtros (`filters` em `GET /api/items`)
| fieldType | op | value |
|---|---|---|
| `text`/`textarea`/`url` | `eq`, `contains` | string |
| `text`/`textarea`/`url` | `in` | array não vazio de strings (≤100) |
| `integer`/`decimal` | `eq`, `gte`, `lte` | number |
| `integer`/`decimal` | `in` | array não vazio de numbers (≤100) |
| `date` | `eq`, `gte`, `lte` | string `YYYY-MM-DD` válida |
| `date` | `in` | array não vazio de datas válidas |
| `boolean` | `eq` | boolean |
| `select` | `eq` | id string existente nas options |
| `select` | `in` | array não vazio de ids (≤100) |
| `tags` | `contains` | inteiro (tag id) |

Campo de sistema Nome (se enviado via API) opera em `items.name` com `eq`/`contains`/`in`. Campo de outro tipo, op inválido, valor de tipo errado ou array vazio → `400 INVALID_FILTERS` com `details[].field = filters[i]...`. Todas as condições em AND; `collectionTypeId` obrigatório. `q` busca `items.name` case-insensitive (`POSITION(LOWER($q) IN LOWER(name)) > 0`).

## 3. Schema Prisma / PostgreSQL

Modelos (tabelas `snake_case`; migration inicial inclui SQL extra):
- `collection_types`: `id`, `name UNIQUE`, `description?`, timestamps.
- `field_definitions`: `id`, `collection_type_id` FK cascade, `name`, `field_type` (check enum), `required default false`, `options Json?`, `default_value Json?`, `position default 0`, `is_system default false`, `system_key?` (`name`/`conservation`), timestamps; `UNIQUE(collection_type_id, name)`, índice `(collection_type_id, position, id)`.
- `collection_image_views`: `id`, `collection_type_id` FK cascade, `name`, `position default 0`, `created_at`; `UNIQUE(collection_type_id, name)`, índice `(collection_type_id, position, id)`.
- `items`: `id`, `collection_type_id` FK restrict, `name`, `quantity default 1 CHECK (quantity >= 1)`, `custom_data Json default {}`, timestamps; índices `(collection_type_id, created_at desc, id desc)`, `(collection_type_id, name)`, GIN `custom_data jsonb_path_ops`.
- `item_images`: `id`, `item_id` FK cascade, `image_view_id` FK restrict, `file_path UNIQUE`, `mime_type`, `size_bytes`, `created_at`; `UNIQUE(item_id, image_view_id)`, índice `(item_id)`.
- `tags`: `id`, `name`, `created_at`; índice único SQL em `lower(name)`, índice `(name)`.
- `item_tags`: PK `(item_id, tag_id)`, FKs cascade; índice `(tag_id, item_id)`.

Migration inclui CHECKs (`field_type`, `quantity>=1`, `field_type='select'` quando há options? validação na app), GIN e unique funcional. Seed de sistema fica no `CollectionTypesService.create` (transação). `prisma migrate deploy` idempotente no entrypoint (retry até DB aceitar).

## 4. Backend — arquitetura e regras

Módulos NestJS: `PrismaModule`, `StorageModule`, `CollectionTypesModule` (types/fields/views), `ItemsModule` (controller, service, `FieldValueValidator`, `ItemsFilterService`), `TagsModule`, `HealthModule`, `common` (ApiError, HttpExceptionFilter, requestId/origin/logging middleware, parsers de limites/constantes). `main.ts`: `setGlobalPrefix('api')`, body JSON 2mb, sem CORS, escuta `0.0.0.0:3000`.

- **FieldValueValidator** central: valida/normaliza `customData` conforme `FieldDefinition[]` (todos os tipos, defaults, required, limites, datas reais, URL http(s), tags existentes em uma única consulta `findMany`); `validateDefaultValue` reutiliza as mesmas regras. Valores `false`, `0` preservados; `""`/`[]`/`null` = ausente. Erros agregados em `details` com `field=customData.<id>`.
- **Field/option rules**: tipo imutável; sistema conforme `systemKey`; remover opção verifica em uma consulta itens com valor igual (não loop) + default efetivo; `409` com `{optionId, usageCount}`. Excluir campo/cascata em transação; se `tags`, recalcula `item_tags`.
- **ItemsService**: create/update em transação (item + tags + imagens); uploads MinIO dentro do fluxo com compensação de objetos novos em falha e remoção dos antigos só após sucesso; DELETE coleta chaves, apaga DB e remove objetos best-effort (loga + `failedObjects`). Valida partes `image_<viewId>` (desconhecida/duplicada/ausente → erro por view), tamanho e magic bytes antes de subir ao MinIO; extensão/MIME derivados do magic bytes.
- **ItemsFilterService**: carrega `FieldDefinition[]` uma vez; valida TODOS os filtros (tipo/op/value) com matriz estrita; monta `Prisma.Sql` parametrizado; listagem executa count/sum + ids + itens com relações em transação (≤ ~5 queries, sem N+1); total/SUM convertidos de BigInt para number; paginação determinística com tie-break id; `q`/filtros limitados.
- **Tags**: criação normalizada, pre-check case-insensitive + catch de unique (P2002) → `409`; sync de `item_tags` na transação do item; endpoints de associação exigem/derivam `fieldId` conforme regra e preservam obrigatoriedade.
- **StorageService**: `S3Client` com `endpoint`, `forcePathStyle: true`, credenciais do `.env`; `EnsureBucket` no startup com retry curto; `put`, `getStream` (usado em `StreamableFile`), `deleteObjects` em lote (≤1000), `headBucket` com AbortSignal/timeout 2s; erros `NoSuchKey` → 404, demais → 502.
- **Observabilidade**: middleware gera/usa `X-Request-Id`, devolve no header e no envelope de erro; loga método/rota/status/duração/requestId/IDs e contagens (nunca payload, nomes de itens, bytes ou credenciais); 5xx loga stack, 4xx só código; `GET /api/health` com timeout 2s e sem poluir log a cada probe; rotação de log do container via compose (`json-file`, 10m×3).
- **Origin check**: métodos mutantes com header `Origin` cujo host não seja `localhost`/`127.0.0.1` (ou o próprio Host) → `403 FORBIDDEN_ORIGIN`; sem CORS.

## 5. Frontend — arquitetura

- **Stack**: React + TypeScript + Vite + React Router (data router para `useBlocker`); sem biblioteca de UI/fontes externas; CSS próprio com tokens (`src/styles/tokens.css` + `global.css`), SVG inline. Fetch tipado próprio (sem TanStack Query/RHF/Zod para manter o bundle enxuto) com AbortController e estados de carregamento/erro.
- **Estrutura**: `src/api/` (cliente fetch, parsing de erro JSON/não-JSON, fallback pt-BR), `src/types.ts`, `src/hooks/`, `src/components/`, `src/pages/` (ItemsPage, ItemFormPage, TypesPage, TypeEditorPage, NotFoundPage), `src/styles/`. Proxy `/api` no `vite.config.ts` para dev local.
- **Rotas**: `/` → `/itens`; `/itens` (seleciona/redireciona primeiro tipo), `/itens/novo`, `/itens/:id/editar`, `/tipos`, `/tipos/:id`; tipo/q/filtros/página em URLSearchParams; reset de página ao filtrar/trocar tipo; filtro inválido na URL é descartado com aviso.
- **Formulário de item**: carrega tipo + item; defaults para chaves ausentes; FormData no create e no edit com imagens novas; JSON no edit sem imagens; erros da API mapeados por `details[].field` para campo/slot + resumo; guarda de sujas (beforeunload + `useBlocker` + Cancelar); foco no primeiro erro; preserva dados em falha; botão "Enviando...".
- **UX/UI**: seguir `docs/plans/poc-sketch.md` (tokens, componentes, estados, responsividade 320/768/1280, zoom 200%, WCAG 2.2 AA, foco no h1 por rota, diálogos com foco preso/retorno, alvos ≥24px desktop/≥44px mobile).

## 6. Infraestrutura (Docker Compose)

Arquivo `docker-compose.yml` na raiz, `name: collector_inventory`, volumes/portas próprios (não tocar containers/volumes de outros projetos):
- `db`: `postgres:16-alpine`; env `POSTGRES_DB/USER/PASSWORD` do `.env`; volume `pgdata`; healthcheck `pg_isready`; **sem porta publicada no host** (acesso via `docker compose exec db psql`).
- `storage`: `bitnamilegacy/minio:latest` (MinIO 2025.5.24; ver decisão); env `MINIO_ROOT_USER/PASSWORD` do `.env`; volume `minio_data` em `/bitnami/minio/data`; healthcheck HTTP `/minio/health/live`; **sem porta publicada** (console/API só na rede interna).
- `back`: build `./backend` (multi-stage `node:22-alpine`, runtime usuário `node`), env `DATABASE_URL`, `S3_ENDPOINT=http://storage:9000`, `S3_ACCESS_KEY/SECRET_KEY` (`MINIO_ROOT_USER/PASSWORD`), `S3_BUCKET`, `S3_REGION=us-east-1`; entrypoint aguarda DB e roda `npx prisma migrate deploy` (retry; falha derruba o container); healthcheck `/api/health` (wget); **sem porta publicada**; `depends_on` db healthy + storage healthy.
- `front`: build `./frontend` (multi-stage node build → `nginx:alpine`); nginx serve SPA, proxy `/api/` → `back:3000` com `client_max_body_size 120m`, timeout de leitura p/ upload, `X-Request-Id`, JSON no envelope para 413/502; publica apenas `127.0.0.1:8080:80`; `depends_on` back healthy.
- `.env.example` versionado; `.env` local gitignored; `.dockerignore` exclui `.env`, `.git`, `node_modules`, `dist`, backups; `package-lock.json` commitado e `npm ci`; imagens base com tags fixas/versões; log rotation `json-file` 10m×3 nos serviços.
- **Backup (fora do MVP, runbook no README)**: parar apenas o projeto `collector_inventory`, copiar `pg_dump` + volume `minio_data`; aviso sobre `down -v`; MinIO AGPL relevante só para distribuição.

## 7. Fatias de implementação e branches

Cada fatia em branch própria a partir de `feat/poc`, commits convencionais, merge em `feat/poc`:

1. **`feat/poc-backend-mvp`** — backend completo (Prisma schema/migration, módulos Nest, validação, filtros, MinIO, tags, health, middlewares, testes unitários Vitest + build). Aceite: build/typecheck/testes ok.
2. **`feat/poc-frontend-mvp`** — frontend completo (rotas, páginas, componentes, tokens, acessibilidade, build Vite). Aceite: `npm run build` ok; fluxos cobertos com API real no compose.
3. **`feat/poc-infra-mvp`** — Dockerfiles, nginx.conf, docker-compose, entrypoint, `.env.example`, `.gitignore`, README de execução/backup. Aceite: `docker compose up --build -d` sobe `db`, `storage`, `back`, `front` saudáveis; `/api/health` ok via front; SPA em `http://127.0.0.1:8080`.
4. **`test/poc-e2e`** (ou `docs/poc-review`) — smoke/E2E API + Playwright/browser (criar tipo/campos/views, criar item com upload, filtrar/paginar/totais, editar, excluir, forçar tipo, tags inline), a11y e responsividade, documentação final, correções e revisão dos times.

Branches de planejamento: `docs/poc-planning` (planos + revisões). Ao final tudo integrado em `feat/poc`, stack de pé e limpa.

## 8. Testes e critérios de aceite

- **Backend unit (Vitest)**: validador de todos os tipos/fronteiras (false/0/""/datas inválidas/URL javascript/options/limites/tags), regras de sistema/options em uso, filtros parametrizados (matriz op×tipo, injeção, `in` vazio, cast), magic bytes, parsing de payload, envelope de erro/requestId/origin.
- **API E2E (contra compose)**: criar tipo HQ (seeda Nome, Estado, Principal), campos select/tags/decimal; views frente/verso; tentar criar sem imagem (erro por view), criar item multipart com imagens; listar com thumbnail/totais; filtros eq/contains/in/gte/lte/q; paginação determinística e página além do fim; editar com troca de imagem e JSON/multipart; tags inline/duplicada/associação; excluir imagem (409); excluir item (objetos removidos); tipo com itens bloqueado e forçado (não apaga objetos de outro tipo); view com imagens bloqueada; health; persistência após restart; erros JSON inclusive 413/415 e Origin inválida.
- **Frontend/E2E (navegador)**: criar tipo/editar dados/campos/options/views; criar item com upload obrigatório; thumbnail/placeholder; totais; filtros (todos os controles, incl. `in`); editar com troca/descartar imagem; dirty guard; excluir com confirmação; estados vazios/erro; teclado/foco; viewports 320/768/1280 e zoom 200%; contraste AA.
- **Docker**: `docker compose ps` com `db`, `storage`, `back`, `front` saudáveis; somente `127.0.0.1:8080` publicada; `docker compose up --build -d` idempotente; sem tocar em outros containers/volumes.
