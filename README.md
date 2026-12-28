# Collector Inventory

Sistema de inventário para colecionador: CRUD de itens organizados por **tipo de coleção** (HQ, Moedas etc.), com **campos customizáveis** definidos por template. Uso **offline e single-user**.

Resumo consolidado das decisões registradas em [`docs/briefing/`](docs/briefing/).

## Stack e arquitetura

- **Backend:** NestJS local, conectado ao PostgreSQL local.
- **Frontend:** Vite consumindo a API em `localhost`. Framework (React/Vue/Svelte) ainda não definido.
- **Banco:** PostgreSQL.
- **Empacotamento:** opcional via Electron/Tauri ou `docker-compose` (`postgres` + `api` + Vite em dev); não faz parte do núcleo.
- **Escopo:** single-user, sem autenticação/multiusuário nesta fase.

## Modelo de dados

| Tabela | Papel |
|---|---|
| `collection_types` | Tipos de coleção (`id`, `name` único, `description`, timestamps). |
| `field_definitions` | Campos do template (`collection_type_id`, `name`, `field_type`, `required`, `options` JSONB, `default_value` JSONB, `position`, `is_system`, timestamps). Único por `(collection_type_id, name)`. |
| `items` | Itens (`collection_type_id`, `name` denormalizado, `custom_data` JSONB, timestamps). |
| `item_images` | Imagens do item (`item_id`, `file_path`, `is_primary`, `position`, `created_at`). |
| `tags` | Tags globais (`id`, `name` único, `created_at`). |
| `item_tags` | Associação N:N item↔tag (PK composta `(item_id, tag_id)`). |

Índices previstos: `items(collection_type_id)`, `items(created_at)`, GIN em `items.custom_data`, `item_images(item_id)`, `item_tags(tag_id)` e `tags(name)`.

## Decisões principais

| Decisão | Escolha | Motivo |
|---|---|---|
| Armazenamento dos campos customizados | `items.custom_data` JSONB, com chave = `id` do `FieldDefinition` | Mais simples que EAV com colunas tipadas; filtros via operadores JSONB e índice GIN. EAV fica como migração futura se surgirem agregações pesadas. Usar o `id` mantém a chave estável mesmo se o campo for renomeado. |
| Nome do item | Campo de sistema no template, mas valor gravado em `items.name` (denormalizado) | Evita extrair o nome do JSONB em toda listagem/ordenação. Sincronizado ao salvar; não fica em `custom_data`. |
| Escala de conservação | Escala global fixa de 6 níveis — `Mint`, `Near Mint`, `Excellent`, `Good`, `Fair`, `Poor` — obrigatória e semeada em todo tipo novo | Padroniza todos os tipos. Escalas específicas de nicho (ex.: `Nota CGC`, `Grau Sheldon`) são campos comuns criados pelo usuário, sem lógica especial. |
| Campos de sistema | Semeados em transação ao criar o `CollectionType`: **Nome** (`text`, posição 0) e **Estado de Conservação** (`select`, posição 1, `defaultValue = 'Good'`) | Garante campos mínimos em todo template sem estrutura especial em `items`. |
| Tipos de campo | `text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select`, `tags`, `url` | `select` com `options` em JSONB é o único mecanismo de lista fixa. Não existe `multiselect`; `tags` cobre valores múltiplos. |
| Tags | Modelo N:N com `tags`; `custom_data` guarda array de **ids** de tag | Permite filtrar por tag e manter leitura rápida do item completo no JSONB. |
| Filtros dinâmicos | `GET /items` recebe `collectionTypeId`, `filters: [{ fieldId, op, value }]`, `page` e `pageSize`; `ItemsFilterService` traduz para SQL JSONB sempre parametrizado | Evita interpolar valores no SQL e atende ao volume esperado (centenas a milhares de itens) sem busca dedicada. |
| Imagens | Arquivos em disco local; banco guarda o caminho. Validação de tipo (jpg/png/webp), tamanho e limite por item; uma imagem `is_primary` para thumbnail | Simples para uso local; exclusão remove o arquivo do storage. |
| Validação | Centralizada na aplicação em um validador de `field_type` | Evita duplicar regras entre telas e serviços. |
| Exclusões | Item: cascata em imagens e valores (e arquivos). Campo removido: cascata nos valores correspondentes, com aviso. Tipo de coleção: bloquear se houver itens; oferecer exclusão forçada com cascata | Segurança por padrão. |

## Regras dos campos de sistema

| Operação | Permitido? |
|---|---|
| Excluir | Não |
| Alterar `field_type` | Não |
| Renomear `name` | Não (evita quebrar a UI) |
| Alterar `required` | Não (sempre obrigatório) |
| Alterar `options` | Sim |
| Alterar `position` | Sim |
| Alterar `default_value` | Sim |

## Validação de campos e valores

- `options` de um campo `select`: array não vazio de strings ou números, sem duplicatas.
- Ao salvar um item: validar obrigatoriedade, tipo do valor e pertencimento a `options` quando for `select`.
- Operadores de filtro previstos: `eq`, `contains` (texto ou tag), `in`, `gte`, `lte`.

## Endpoints principais

| Método | Rota | Função |
|---|---|---|
| `GET/POST/PUT/DELETE` | `/collection-types` | CRUD de tipos (ao criar, semear os campos de sistema) |
| `GET/POST/PUT/DELETE` | `/collection-types/:id/fields` | CRUD de `field_definitions` |
| `GET/POST/PUT/DELETE` | `/items` | CRUD de itens (query params para filtros dinâmicos) |
| `POST/DELETE` | `/items/:id/images` | Upload/remoção de imagens |
| `GET/POST` | `/tags` | Listar/criar tags (com criação inline no frontend) |
| `POST/DELETE` | `/items/:id/tags` | Associar/desassociar tags |

## Em aberto

- **`item_tags`:** manter a tabela como índice de busca para tags, ou dispensá-la e filtrar apenas por `custom_data` com índice GIN. O briefing recomenda mantê-la somente se houver listagens frequentes por tag.
- **Frontend:** escolha do framework (React/Vue/Svelte) e forma de empacotamento desktop.
- **Próximos detalhamentos:** serviço de filtros dinâmicos no NestJS, módulo de `field_definitions`, upload de imagens, formulário dinâmico no frontend e schema Prisma completo.
