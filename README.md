# Collector Inventory

Sistema de inventário para colecionador: CRUD de itens organizados por **tipo de coleção** (HQ, Moedas etc.), com **campos customizáveis** definidos por template. Uso **offline e single-user**.

Resumo consolidado das decisões registradas em [`docs/briefing/`](docs/briefing/).

## Stack e arquitetura

- **Backend:** NestJS, conectado ao PostgreSQL.
- **Frontend:** Vite consumindo a API. Framework (React/Vue/Svelte) ainda não definido.
- **Banco:** PostgreSQL.
- **Storage:** MinIO, compatível com S3 e rodando offline.
- **Orquestração:** um único `docker-compose` com quatro serviços: `db` (PostgreSQL), `storage` (MinIO), `back` (NestJS) e `front` (build do Vite servido por nginx, com proxy `/api` para `back`).
- **Escopo:** single-user, sem autenticação/multiusuário nesta fase.
- **Escopo do MVP:** catálogo CRUD; sem conferência de contagem, status de verificação, timeline/histórico de alterações ou valor de mercado.
- **Desktop (Tauri):** fora do escopo por enquanto. Empacotar PostgreSQL + MinIO + NestJS como sidecars é pesado; um app Tauri standalone exigiria rever a stack (SQLite + imagens em pasta local).

## Infraestrutura (Docker Compose)

| Serviço | Papel | Volume |
|---|---|---|
| `db` | PostgreSQL | `pgdata` |
| `storage` | MinIO (API S3 na porta 9000, console na 9001) | `minio_data` |
| `back` | NestJS; acessa `db` e `http://storage:9000` | — |
| `front` | nginx servindo o build do Vite e fazendo proxy de `/api` para `back` | — |

- Bucket `item-images` criado na inicialização da API ou por um container `minio/mc`.
- O NestJS acessa o MinIO com o SDK S3, usando `forcePathStyle: true`.
- O browser acessa as imagens via proxy/streaming da API (ou URLs pré-assinadas com endpoint público configurável, separado do endpoint interno `http://storage:9000`).
- `item_images.file_path` guarda a chave do objeto no bucket.
- Licença do MinIO Community: AGPLv3 (relevante apenas se o app for distribuído).

## Modelo de dados

| Tabela | Papel |
|---|---|
| `collection_types` | Tipos de coleção (`id`, `name` único, `description`, timestamps). |
| `field_definitions` | Campos do template (`collection_type_id`, `name`, `field_type`, `required`, `options` JSONB — para `select`, `[{ id, label }]` —, `default_value` JSONB, `position`, `is_system`, timestamps). Único por `(collection_type_id, name)`. |
| `items` | Itens (`collection_type_id`, `name` denormalizado, `quantity` inteiro `NOT NULL DEFAULT 1` com `CHECK (quantity >= 1)`, `custom_data` JSONB, timestamps). |
| `collection_image_views` | Views de imagem obrigatórias do tipo (`collection_type_id`, `name`/label, `position`; único por `(collection_type_id, name)`). Cada view corresponde a 1 imagem do item. |
| `item_images` | Imagens do item (`item_id`, `image_view_id`, `file_path` com a chave do objeto no bucket, `created_at`; único por `(item_id, image_view_id)`). |
| `tags` | Tags globais (`id`, `name` único, `created_at`). |
| `item_tags` | Associação N:N item↔tag (PK composta `(item_id, tag_id)`). |

Índices previstos: `items(collection_type_id)`, `items(created_at)`, GIN em `items.custom_data`, `collection_image_views(collection_type_id)`, `item_images(item_id)`, `item_tags(tag_id)` e `tags(name)`.

## Decisões principais

| Decisão | Escolha | Motivo |
|---|---|---|
| Armazenamento dos campos customizados | `items.custom_data` JSONB, com chave = `id` do `FieldDefinition` | Mais simples que EAV com colunas tipadas; filtros via operadores JSONB e índice GIN. EAV fica como migração futura se surgirem agregações pesadas. Usar o `id` mantém a chave estável mesmo se o campo for renomeado. |
| Nome do item | Campo de sistema no template, mas valor gravado em `items.name` (denormalizado) | Evita extrair o nome do JSONB em toda listagem/ordenação. Sincronizado ao salvar; não fica em `custom_data`. |
| Quantidade | Coluna rígida `items.quantity` (inteiro ≥ 1, default 1) | Todo item do catálogo tem multiplicidade: lote homogêneo = 1 item com `quantity > 1`; peça diferente = outro item. A listagem pagina por linha e o total de peças é `SUM(quantity)`. |
| Escala de conservação | Escala global fixa de 6 níveis — `Mint`, `Near Mint`, `Excellent`, `Good`, `Fair`, `Poor` — obrigatória e semeada em todo tipo novo | Padroniza todos os tipos. Escalas específicas de nicho (ex.: `Nota CGC`, `Grau Sheldon`) são campos comuns criados pelo usuário, sem lógica especial. |
| Campos de sistema | Semeados em transação ao criar o `CollectionType`: **Nome** (`text`, posição 0) e **Estado de Conservação** (`select`, posição 1, `defaultValue` = id da opção `Good`) | Garante campos mínimos em todo template sem estrutura especial em `items`. |
| Tipos de campo | `text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select`, `tags`, `url` | `select` com `options` em JSONB é o único mecanismo de lista fixa. Não existe `multiselect`; `tags` cobre valores múltiplos. Faixas numéricas (`gte`/`lte`, agregações) usam `integer`/`decimal`; `select` é categórico. |
| Opções de `select` | `options` é `[{ id, label }]`; `custom_data` guarda o `id` e a interface exibe o `label` | Renomear o label não quebra valores existentes. Validação e filtros `in` usam ids. Adicionar opções e renomear labels é permitido; remover opção em uso é bloqueado. |
| Valor monetário | Sem valor de mercado nem histórico: valor facial em centavos (ex.: 1 real = 100), modelado como campo de template (`integer`/`decimal`) nos tipos que usam; moeda/unidade em campo separado do template | Coleções sem valor facial (ex.: HQ) não precisam do campo; sem conversão nem reavaliação. |
| Conferência e histórico | Fora do MVP: sem status de verificação, quantidade conferida, timeline ou trilha de eventos | O fluxo digital do MVP é o catálogo CRUD; a conferência do papel não será reproduzida agora. |
| Tags | Modelo N:N com `tags`; `custom_data` guarda array de **ids** de tag | Permite filtrar por tag e manter leitura rápida do item completo no JSONB. |
| Filtros dinâmicos | `GET /items` recebe `collectionTypeId`, `filters: [{ fieldId, op, value }]`, `page` e `pageSize`; `ItemsFilterService` traduz para SQL JSONB sempre parametrizado | Evita interpolar valores no SQL e atende ao volume esperado (centenas a milhares de itens) sem busca dedicada. |
| Imagens | Cada tipo define suas views de imagem (ex.: HQ `capa`; Moedas `frente`, `verso`), com 1 imagem por view; `item_images.image_view_id` referencia a view. Upload no bucket `item-images` (MinIO); banco guarda a chave do objeto. Validação de tipo (jpg/png/webp) e tamanho | O nome da view identifica a imagem sem depender de prefixo no arquivo; thumbnail = imagem da primeira view por `position`. Exclusão remove o objeto do bucket. |
| Validação | Centralizada na aplicação em um validador de `field_type` | Evita duplicar regras entre telas e serviços. |
| Exclusões | Item: cascata em imagens e valores (e objetos no bucket). Campo removido: cascata nos valores correspondentes, com aviso. Tipo de coleção: bloquear se houver itens; oferecer exclusão forçada com cascata | Segurança por padrão. |

## Regras dos campos de sistema

| Operação | Permitido? |
|---|---|
| Excluir | Não |
| Alterar `field_type` | Não |
| Renomear `name` | Não (evita quebrar a UI) |
| Alterar `required` | Não (sempre obrigatório) |
| Alterar `options` | Sim (adicionar ou renomear `label`; remover opção em uso é bloqueado) |
| Alterar `position` | Sim |
| Alterar `default_value` | Sim |

## Validação de campos e valores

- `options` de um campo `select`: array não vazio de objetos `{ id, label }`, com ids únicos. Valores de item e `default_value` guardam o `id`; a API/UI expõe `label`.
- Ao salvar um item: validar obrigatoriedade, tipo do valor e, para `select`, pertencimento aos ids de `options`; `quantity` inteiro ≥ 1.
- Ao salvar um item: exigir 1 imagem para cada view de imagem definida no tipo (o tipo deve ter ao menos uma view).
- Operadores de filtro previstos: `eq`, `contains` (texto ou tag), `in`, `gte`, `lte`.

## Endpoints principais

| Método | Rota | Função |
|---|---|---|
| `GET/POST/PUT/DELETE` | `/collection-types` | CRUD de tipos (ao criar, semear os campos de sistema) |
| `GET/POST/PUT/DELETE` | `/collection-types/:id/fields` | CRUD de `field_definitions` |
| `GET/POST/PUT/DELETE` | `/collection-types/:id/image-views` | CRUD das views de imagem obrigatórias do tipo |
| `GET/POST/PUT/DELETE` | `/items` | CRUD de itens (query params para filtros dinâmicos) |
| `POST/DELETE` | `/items/:id/images` | Upload/remoção de imagens por view |
| `GET/POST` | `/tags` | Listar/criar tags (com criação inline no frontend) |
| `POST/DELETE` | `/items/:id/tags` | Associar/desassociar tags |

## Em aberto

- **`item_tags`:** manter a tabela como índice de busca para tags, ou dispensá-la e filtrar apenas por `custom_data` com índice GIN. O briefing recomenda mantê-la somente se houver listagens frequentes por tag.
- **Consistência e backup:** definir limpeza de objetos órfãos no MinIO em falhas parciais e rotina de backup dos volumes `pgdata` e `minio_data`.
- **Frontend:** escolha do framework (React/Vue/Svelte).
- **Próximos detalhamentos:** serviço de filtros dinâmicos no NestJS (incluindo totais com `SUM(quantity)`), módulo de `field_definitions`, upload de imagens por view, formulário dinâmico no frontend e schema Prisma completo.
