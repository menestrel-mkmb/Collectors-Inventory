# Plano — Basic Feature Implementation (contratos, dados e funcionalidades)

> Origem: time Orca **Basic Feature Implementation** (Developer - Backend, Developer - Frontend, Designer - UX, Designer - UI) consultado em 2026-12-28, consolidado com README, briefings e `docs/plans/poc-sketch.md`.
> Stack: NestJS + Prisma/PostgreSQL, MinIO (S3, `forcePathStyle`), React + TypeScript + Vite, nginx no `docker-compose`.

## 1. Decisões fechadas

- **IDs inteiros** (`SERIAL`/`Int @id @default(autoincrement())`); chaves de `custom_data` são o `id` do `FieldDefinition` em string.
- **Nome** é campo de sistema (`text`, obrigatório, posição 0) mas o valor mora em `items.name` (denormalizado, nunca em `custom_data`). Filtros pelo campo Nome usam a coluna `items.name`.
- **Estado de Conservação** é campo de sistema (`select`, obrigatório, posição 1, default `good`). Escala global:
  `[{id:"mint",label:"Mint"},{id:"near_mint",label:"Near Mint"},{id:"excellent",label:"Excellent"},{id:"good",label:"Good"},{id:"fair",label:"Fair"},{id:"poor",label:"Poor"}]`.
- **Options de select** são `[{id,label}]` não vazio, ids únicos; `custom_data` e `default_value` guardam o `id`; a UI exibe o `label`. Adicionar/renomear label permitido; remover id usado em item ou no `default_value` → `409 SELECT_OPTION_IN_USE`.
- **Tipo de campo é imutável** após criação (inclusive customizado) → `409 FIELD_TYPE_IMMUTABLE`.
- **View inicial**: ao criar um `CollectionType` o backend semeia em transação os 2 campos de sistema **e** a view `Principal` (posição 0), se o payload não trouxer `imageViews`. O tipo sempre tem ≥1 view. Adicionar view nova depois é permitido e deixa itens antigos com imagem pendente até serem editados.
- **Exclusão de view**: bloquear a última (`409 LAST_IMAGE_VIEW`) e view com imagens (`409 VIEW_HAS_IMAGES`, com `imageCount`). Sem exclusão forçada de view no MVP.
- **Exclusão de campo**: cascata remove a chave de `custom_data` de todos os itens do tipo (e sincroniza `item_tags` se for campo `tags`); resposta informa `affectedItems`. A UI avisa antes usando `usageCount` presente no campo.
- **Exclusão de tipo**: bloqueada se houver itens (`409 COLLECTION_TYPE_HAS_ITEMS`, com `itemCount`); `?force=true` apaga itens, imagens (DB + objetos MinIO por prefixo `items/{itemId}/`), campos, views e tipo em transação + limpeza best-effort do bucket.
- **Item completo sempre**: `POST`/`PUT /api/items` aceitam `application/json` ou `multipart/form-data` (`payload` JSON + arquivos `image_<viewId>`). No POST todas as views exigem arquivo; no PUT cada view precisa de imagem existente ou arquivo novo. Tipo sem views não cria item (`409 TYPE_WITHOUT_VIEWS`).
- **Decimal** é armazenado como número JSON finito (comparações via `::numeric`); `integer` inteiro seguro; `date` string `YYYY-MM-DD`; `boolean` booleano; `select` id; `tags` array de ids inteiros de tag; `url` string `http(s)://` básica. Valores vazios/nulos em campos opcionais são omitidos.
- **Tags**: nome com `trim` e espaços colapsados; unicidade case-insensitive (`LOWER(name)`); `item_tags` é índice derivado (união dos ids de tag de todos os campos `tags` do item), sincronizado na mesma transação do item.
- **Imagens**: bucket `item-images`; jpg/png/webp validados por **magic bytes** (não só header), limite 10 MB; chave `items/{itemId}/{viewId}/{uuid}.{ext}`; `item_images.file_path` guarda a chave. Browser acessa via stream do backend (`GET .../file`), nunca direto no MinIO. Upload para a mesma view substitui a imagem (apaga objeto antigo após sucesso).
- **Sem autenticação** (single-user). Portas do compose publicadas apenas no host local; usar project name/volumes/portas próprios (`collector_inventory`, DB em `55432`) para não tocar instâncias existentes.

## 2. Contrato de API (`/api`)

Envelope de erro: `{ "statusCode": 400, "code": "VALIDATION_ERROR", "message": "...", "details": [{ "field": "...", "code": "...", "message": "..." }] }`.
Códigos: `VALIDATION_ERROR` (400), `NOT_FOUND` (404), regras de negócio (409: `COLLECTION_TYPE_HAS_ITEMS`, `FIELD_TYPE_IMMUTABLE`, `SYSTEM_FIELD_LOCKED`, `SELECT_OPTION_IN_USE`, `VIEW_HAS_IMAGES`, `LAST_IMAGE_VIEW`, `TYPE_WITHOUT_VIEWS`, `TAG_EXISTS`, `INVALID_FILTER_FIELD`, `INVALID_FILTER_OPERATOR`), `FILE_TOO_LARGE` (413), `UNSUPPORTED_MEDIA_TYPE` (415), `INVALID_FILTERS` (400).

### Collection types / fields / views
| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/api/collection-types` | Lista `{ id, name, description, itemCount, totalQuantity, fieldCount, imageViewCount, createdAt, updatedAt }`. |
| `POST` | `/api/collection-types` | `{ name, description? }`; nome obrigatório/único (trim); cria campos de sistema + view `Principal` em transação. Retorna o tipo completo (`201`). |
| `GET` | `/api/collection-types/:id` | Retorna tipo com `fields` (ordenados por `position, id`, com `usageCount`), `imageViews` (com `usageCount` de imagens) e `itemCount/totalQuantity`. |
| `PUT` | `/api/collection-types/:id` | `{ name?, description? }`; valida unicidade. |
| `DELETE` | `/api/collection-types/:id?force=true` | Sem itens: deleta. Com itens sem `force`: `409` com `itemCount`. Com `force`: cascata + objetos MinIO. Retorna `{ deleted: true, deletedItems, deletedObjects }`. |
| `GET` | `/api/collection-types/:typeId/fields` | Lista campos com `usageCount`. |
| `POST` | `/api/collection-types/:typeId/fields` | `{ name, fieldType, required?, options?, defaultValue?, position? }`. Valida tipo, nome único no tipo, options/default. |
| `PUT` | `/api/collection-types/:typeId/fields/:fieldId` | Campos editáveis: `name` (custom), `required` (custom), `options`, `defaultValue`, `position`. Sistema: só `options`, `defaultValue`, `position` (demais → `409 SYSTEM_FIELD_LOCKED`). `fieldType` diferente → `409 FIELD_TYPE_IMMUTABLE`. Remover opção em uso → `409`. |
| `DELETE` | `/api/collection-types/:typeId/fields/:fieldId` | Sistema → `409 SYSTEM_FIELD_LOCKED`; custom → cascata de valores + sync tags; retorna `{ deleted: true, affectedItems }`. |
| `GET` | `/api/collection-types/:typeId/image-views` | Lista views com `usageCount`. |
| `POST` | `/api/collection-types/:typeId/image-views` | `{ name, position? }`; único no tipo. |
| `PUT` | `/api/collection-types/:typeId/image-views/:viewId` | `{ name?, position? }`. |
| `DELETE` | `/api/collection-types/:typeId/image-views/:viewId` | Última → `409 LAST_IMAGE_VIEW`; com imagens → `409 VIEW_HAS_IMAGES` (`imageCount`). |

### Items / images / tags / health
| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/api/items?collectionTypeId=&q=&filters=&page=1&pageSize=24&sort=createdAt&order=desc` | Lista paginada. `filters` é JSON URL-encoded `[{fieldId, op, value}]`; `sort` ∈ `createdAt, updatedAt, name, quantity`; `pageSize` 1..100. Retorna `{ items, meta: { page, pageSize, totalItems, totalPages, totalQuantity } }`. |
| `GET` | `/api/items/:id` | Item completo: `{ id, collectionTypeId, name, quantity, customData, tags:[{id,name}], images:[{id, imageViewId, imageViewName, viewPosition, url, mimeType, sizeBytes}], thumbnailUrl, createdAt, updatedAt }`. |
| `POST` | `/api/items` | JSON ou multipart (`payload` + `image_<viewId>`). Cria item + imagens; exige todas as views. `201`. |
| `PUT` | `/api/items/:id` | JSON ou multipart; substitui campos/quantidade e opcionalmente imagens; exige imagem existente ou nova para cada view. |
| `DELETE` | `/api/items/:id` | Apaga item (cascata imagens/tags) e objetos MinIO; retorna `{ deleted: true, deletedObjects }`. |
| `POST` | `/api/items/:id/images` | multipart `file` + `imageViewId`; substitui imagem da view; retorna imagem criada. |
| `DELETE` | `/api/items/:id/images/:imageId` | Remove imagem e objeto; retorna `{ deleted: true }`. |
| `GET` | `/api/items/:itemId/images/:imageId/file` | Stream da imagem do MinIO com `Content-Type`, `Content-Length`, `Cache-Control: private, max-age=300`, `ETag`. |
| `GET` | `/api/tags?q=` | Lista tags (ordenadas por nome), filtro `q` case-insensitive. |
| `POST` | `/api/tags` | `{ name }`; cria tag normalizada; duplicata case-insensitive → `409 TAG_EXISTS` (retorna `existing` em details). |
| `POST` | `/api/items/:id/tags` | `{ tagId, fieldId? }`; adiciona tag ao campo `tags` indicado (ou único campo tags do tipo) e sincroniza `item_tags`; retorna item atualizado. |
| `DELETE` | `/api/items/:id/tags/:tagId?fieldId=` | Remove tag do campo indicado (ou de todos os campos tags) e sincroniza `item_tags`; retorna item atualizado. |
| `GET` | `/api/health` | Verifica DB (`SELECT 1`) e storage (`HeadBucket`); `200 { status:"ok", db:"ok", storage:"ok" }` ou `503`. |

#### Payload de item
```json
{
  "collectionTypeId": 1,
  "name": "Amazing Spider-Man #300",
  "quantity": 2,
  "customData": {
    "3": "Marvel",
    "4": [12, 15],
    "5": "9.8",
    "6": "near_mint"
  }
}
```
- `name`: string não vazia; `quantity`: inteiro ≥1 (default 1); `customData`: chaves = ids de campos do tipo (exceto o campo de sistema Nome); desconhecidas → `400 VALIDATION_ERROR`.
- Campos obrigatórios ausentes usam `defaultValue` quando existir; senão erro. `Estado de Conservação` vem `good` por padrão.
- Multipart: parte `payload` com o JSON acima e uma parte de arquivo por view, nome `image_<viewId>`.

#### Filtros dinâmicos (`filters`)
Matriz `fieldType → operadores`:
- `text`/`textarea`/`url`: `eq`, `contains`, `in`
- `integer`/`decimal`: `eq`, `gte`, `lte`, `in`
- `date`: `eq`, `gte`, `lte`, `in`
- `boolean`: `eq`
- `select`: `eq`, `in`
- `tags`: `contains` (valor = id inteiro da tag)
- Campo de sistema **Nome**: `eq`, `contains`, `in` → operam em `items.name`.

Todas as condições combinadas em `AND`. SQL sempre parametrizado com `Prisma.sql`/`Prisma.join` (nunca interpolar valor). `contains` textual escapa `%`, `_` e usa `ILIKE`; `contains` de tags usa `custom_data -> fieldId @> to_jsonb(value::int)` (array JSONB). `collectionTypeId` é opcional na listagem; se houver `filters`, é obrigatório. `q` busca `items.name ILIKE`. Ordenação default `createdAt desc, id desc`.

## 3. Schema Prisma / PostgreSQL

Modelos (tabelas `snake_case`):
- `collection_types`: `id`, `name UNIQUE`, `description?`, `created_at`, `updated_at`.
- `field_definitions`: `id`, `collection_type_id` FK cascade, `name`, `field_type`, `required default false`, `options Json?`, `default_value Json?`, `position default 0`, `is_system default false`, timestamps; `UNIQUE(collection_type_id, name)`, índice `(collection_type_id, position)`; SQL check de `field_type`.
- `collection_image_views`: `id`, `collection_type_id` FK cascade, `name`, `position default 0`, `created_at`; `UNIQUE(collection_type_id, name)`.
- `items`: `id`, `collection_type_id` FK restrict, `name`, `quantity default 1 CHECK (quantity >= 1)`, `custom_data Json default {}`, timestamps; índices `(collection_type_id, created_at desc)`, `(collection_type_id, name)`, GIN `custom_data jsonb_path_ops`.
- `item_images`: `id`, `item_id` FK cascade, `image_view_id` FK restrict, `file_path UNIQUE`, `mime_type`, `size_bytes`, `created_at`; `UNIQUE(item_id, image_view_id)`, índice `(item_id)`.
- `tags`: `id`, `name`, `created_at`; índice único SQL em `lower(name)`; índice `(name)`.
- `item_tags`: PK `(item_id, tag_id)`, FKs cascade; índice `(tag_id)`.

Migration inicial inclui CHECKs, GIN e unique funcional (Prisma não expressa). Seed dos campos de sistema e view inicial fica no `CollectionTypesService.create` (transação), não em migration.

## 4. Backend — arquitetura e regras

Módulos NestJS: `PrismaModule`, `StorageModule` (S3 client MinIO + bucket ensure + put/get/delete/deletePrefix), `CollectionTypesModule` (types, fields, views), `ItemsModule` (controller, service, `FieldValueValidator`, `ItemsFilterService`), `TagsModule`, `HealthModule`. Filtro global de exceções + `ValidationPipe` básico; `main.ts` com `app.setGlobalPrefix('api')`, CORS desligado (same-origin via nginx), JSON limit, `trust proxy` não necessário. Escuta `0.0.0.0:3000` no container.

- **FieldValueValidator** (central, reutilizado em default_value e filtros): valida/normaliza `customData` a partir das `FieldDefinition[]`; produz `{ value, errors }`; aplica `defaultValue`; remove o campo Nome do `customData`; valida existência de tags via Prisma.
- **Tags sync**: dentro da transação do item, recalcula `item_tags` = união de ids em todos os campos `tags` do `customData` (deleteMany/createMany). `POST/DELETE /items/:id/tags` atualiza `customData` do campo e chama o mesmo sync.
- **ItemsFilterService**: valida `fieldId` pertence ao tipo, operador permitido, formato do valor; monta `WHERE` parametrizado; query de lista + query de totais (`COUNT(*)`, `COALESCE(SUM(quantity),0)`) com o mesmo WHERE; busca itens com relações (imagens/tags) e monta URLs `/api/items/:itemId/images/:imageId/file` + `thumbnailUrl` (primeira view por `position`).
- **Uploads**: `AnyFilesInterceptor`/`FileInterceptor` com `memoryStorage`, limite 10 MB; valida magic bytes (JPEG `FF D8 FF`, PNG `89 50 4E 47`, WebP `RIFF....WEBP`); upload MinIO antes de confirmar DB; em falha de DB remove objeto novo; ao substituir remove objeto antigo após sucesso.
- **Exclusões**: coletar chaves → transação DB → deletar objetos MinIO best-effort (log de erro, não falha a resposta); força de tipo usa prefixo `items/` ou lista de chaves dos itens antes do delete.
- **Sem auth**: API não valida usuário; compose publica portas só no host.

## 5. Frontend — arquitetura

- **Stack**: React + TypeScript + Vite + React Router (`react-router-dom`); sem biblioteca de UI/fontes externas; CSS próprio com tokens (`src/styles/tokens.css` + `global.css`), SVG inline.
- **Estrutura**: `src/api/` (cliente fetch tipado + erros `{code, message, details}`), `src/types.ts`, `src/hooks/` (dados, debounce), `src/components/` (AppShell, Modal, ConfirmDialog, Button, Field, DynamicField, CreatableTagInput, ImageViewSlot, FilterBuilder, ItemCard, Toast, EmptyState, Skeleton, ErrorBanner, ImageViewer...), `src/pages/` (ItemsPage, ItemFormPage, TypesPage, TypeEditorPage, NotFoundPage), `src/styles/`.
- **Rotas**: `/` → `/itens`; `/itens` (lista), `/itens/novo`, `/itens/:id/editar`, `/tipos`, `/tipos/:id`; tipo/filtros/página em `URLSearchParams`.
- **Estado**: sem store global; hooks de fetch com loading/error/refetch; formulário controlado; filtros aplicados via URL; salvar item com `FormData` quando há arquivos; mapear `details` da API para campos (`fieldId`/`viewId`).
- **UX/UI**: seguir `docs/plans/poc-sketch.md` (tokens, componentes, estados, responsividade, acessibilidade AA).

## 6. Infraestrutura (Docker Compose)

Arquivo `docker-compose.yml` na raiz, `name: collector_inventory`, serviços:
- `db`: `postgres:16-alpine`, env `POSTGRES_DB/USER/PASSWORD=collector_inventory`, volume `pgdata`, healthcheck `pg_isready`, porta host `55432:5432` (evita conflito com Postgres existente).
- `storage`: `minio/minio`, command `server /data --console-address ":9001"`, credenciais `minioadmin/minioadmin`, volume `minio_data`, portas host `9000:9000` e `9001:9001`.
- `minio-init`: `minio/mc`, cria bucket `item-images` (idempotente) após storage subir.
- `back`: build `./backend` (multi-stage `node:22-alpine`), env `DATABASE_URL` apontando `db`, `S3_ENDPOINT=http://storage:9000`, bucket/credenciais, porta `3000`; entrypoint aguarda DB (retry), roda `prisma migrate deploy`, inicia Nest; healthcheck `/api/health`; porta host `3000:3000`.
- `front`: build `./frontend` (multi-stage node build → `nginx:alpine`), nginx serve SPA e faz proxy `/api/` → `back:3000`, `client_max_body_size 30m`; porta host `8080:80`; depende de `back`.
- Volumes nomeados `pgdata` e `minio_data` (escopo do projeto `collector_inventory`, não tocar volumes/containers existentes).

## 7. Fatias de implementação e branches

Cada fatia em branch própria a partir de `feat/poc`, com commits convencionais e merge em `feat/poc`:

1. **`feat/poc-backend-mvp`** — backend completo (Prisma schema/migration, módulos Nest, validação, filtros, MinIO, tags, health, testes unitários/integração possíveis sem Docker/ou com DB). Aceite: build/typecheck ok; endpoints principais testados.
2. **`feat/poc-frontend-mvp`** — frontend completo (rotas, páginas, componentes, tokens, acessibilidade, build Vite). Aceite: `npm run build` ok; fluxos cobertos com API real no compose.
3. **`feat/poc-infra-mvp`** — Dockerfiles, nginx.conf, docker-compose, entrypoint, `.env.example`, README de execução. Aceite: `docker compose up --build -d` sobe `db`, `storage`, `back`, `front` saudáveis; `/api/health` ok; SPA responde em `http://localhost:8080`.
4. **`test/poc-e2e`** (ou `docs/poc-review`) — smoke/E2E com API + Playwright (criar tipo/campos/views, criar item com upload, filtrar/paginar/totais, editar, excluir, forçar tipo, inline tags), auditoria de acessibilidade, documentação final e revisão dos planos. Aceite: evidências registradas; bugs corrigidos.

Branches de planejamento: `docs/poc-planning` (estes planos + revisões). Ao final tudo integrado em `feat/poc` e stack de pé.

## 8. Testes e critérios de aceite

- **Backend unit/integração**: validador de tipos (todos os field types, required, defaults, options inválidas, tags inexistentes, quantity <1), regras de sistema, imutabilidade de tipo, opção em uso, views (última/em uso), filtros parametrizados (cada operador + tentativa de injeção), totais `SUM(quantity)`, cascatas de campo/item/tipo, upload magic bytes/limite, health.
- **API E2E (contra stack Docker)**: criar tipo HQ (seeda Nome, Estado, Principal) + campos select/tags/decimal; subir views frente/verso; criar item multipart com 2 imagens; listar com thumbnail e totais; filtros eq/contains/in/gte/lte; busca `q`; editar com troca de imagem; tags inline; excluir imagem/item; tipo com itens bloqueado e forçado; baixar imagem via stream; persistência após restart do compose.
- **Frontend/E2E (Playwright)**: criar tipo, adicionar campo select com opções, view extra; criar item com upload; ver thumbnail e totais; filtrar; editar; excluir; estados vazios/erro; teclado e foco; viewports 320/768/1280; contraste AA.
- **Docker**: quatro serviços `db`, `storage`, `back`, `front` funcionando; healthchecks; `docker compose ps` saudável; sem tocar em containers/volumes de outros projetos.
