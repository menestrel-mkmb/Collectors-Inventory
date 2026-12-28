# Planejamento do sistema de inventário para colecionador

Boa ideia — o núcleo aqui é um **CRUD com "templates" de campos** (o que você chamou de tipos de coleção). Abaixo vai uma proposta enxuta, pensada para um sistema pequeno, com decisões explicadas.

## 1. Visão geral das entidades

```
CollectionType (tipo de coleção: HQ, Moedas...)
   └── FieldDefinition (campos do template)
Item (um item cadastrado)
   ├── ItemFieldValue (valores dos campos daquele item)
   └── ItemImage (imagens do item)
```

São 5 tabelas no total. O `Nome` e o `Estado de Conservação` entram como **campos normais do template**, só que semeados automaticamente em todo tipo novo e marcados como "sistema" (não podem ser excluídos). Assim eles não têm estrutura diferente — são `FieldDefinition` como qualquer outro.

## 2. Modelo de dados

### `collection_types`
| campo | tipo | obs |
|---|---|---|
| id | PK | |
| name | text único | "HQ", "Moedas" |
| description | text | opcional |
| created_at / updated_at | timestamp | |

### `field_definitions`
| campo | tipo | obs |
|---|---|---|
| id | PK | |
| collection_type_id | FK | |
| name | text | "Distribuidora", "País", "Super-heróis" |
| field_type | enum | `text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select`, `multiselect`, `url` |
| required | bool | |
| options | JSON | só para `select`/`multiselect` (ex.: `["Mint","Near Mint","Bom","Ruim"]`) |
| default_value | text/json | opcional |
| position | int | ordem no formulário |
| is_system | bool | true para Nome e Estado de Conservação |
| created_at / updated_at | | |

### `items`
| campo | tipo | obs |
|---|---|---|
| id | PK | |
| collection_type_id | FK | |
| created_at / updated_at | | |
| name_cache | text | **opcional** — cópia do campo "Nome" para listar/buscar sem JOIN. Ver seção 7. |

### `item_field_values`
| campo | tipo | obs |
|---|---|---|
| id | PK | |
| item_id | FK | |
| field_definition_id | FK | |
| value_text | text | campos text/textarea/url/select |
| value_number | decimal | integer/decimal |
| value_date | date | date |
| value_bool | boolean | boolean |
| value_json | JSON | multiselect (array de opções) |
| unique (item_id, field_definition_id) | | |

> **Alternativa mais simples para MVP:** trocar as 5 colunas `value_*` por uma única `value` JSON/TEXT e validar/parsear na aplicação. Fica mais fácil de escrever, mas filtrar/ordenar por campo exige casting. Para inventário pequeno, é perfeitamente viável. As colunas tipadas são recomendadas se você já prevê filtros por campo (ex.: "moedas do país X com valor > 100").

### `item_images`
| campo | tipo | obs |
|---|---|---|
| id | PK | |
| item_id | FK | |
| file_path | text | caminho/URL no storage |
| is_primary | bool | capa/thumbnail |
| position | int | ordem |
| created_at | | |

## 3. Campos customizáveis: como funcionam

- Cada `CollectionType` tem uma lista de `FieldDefinition`.
- Ao criar um item, o formulário é **gerado dinamicamente** a partir dessas definições, na ordem de `position`.
- Validação na aplicação (ou no banco, com constraints parciais): `required`, tipo correto, valor dentro de `options` quando for `select`/`multiselect`.
- Tipos que cobrem seus exemplos:
  - **HQ:** Distribuidora (`select` ou `text`), Super-heróis (`multiselect` ou tags em `value_json`), Série (`text`), ID (`text`)...
  - **Moedas:** País (`select`/`text`), Símbolo (`text`), Valor (`decimal`), Ano (`integer`), Material (`select`)...
- "Super-heróis envolvidos" pode ser um `multiselect` com opções cadastradas no próprio campo, ou um campo de tags livre (array JSON). Para um sistema pequeno, tags livres em `value_json` evitam uma tabela extra de heróis.

## 4. Nome e Estado de Conservação

Conforme você pediu, eles **não têm estrutura diferente** — são `FieldDefinition` normais, semeados quando um `CollectionType` é criado:

1. **Nome** — `field_type = text`, `required = true`, `is_system = true`, `position = 0`
2. **Estado de Conservação** — `field_type = select`, `required = true`, `is_system = true`, `position = 1`, `options` padrão (ex.: `Mint, Near Mint, Excelente, Bom, Regular, Ruim`)

Regras sugeridas para `is_system = true`:
- Não pode ser **excluído**.
- Não pode ter o `field_type` alterado.
- Pode ter `options` editadas (no caso do estado de conservação) e `position` reordenada.
- Pode ser renomeado? Eu deixaria **não** (ou com aviso), para não quebrar a lógica de exibição.

Isso atende "estar no template inicial" sem criar colunas especiais em `items`.

## 5. Imagens

- Upload salvo em disco local (ou S3/Supabase Storage), banco guarda só o caminho.
- Validações: tipo (jpg/png/webp), tamanho máximo, limite de N imagens por item.
- Uma imagem marcada como `is_primary` para thumbnail na listagem.
- Ao excluir item ou imagem, remover o arquivo do storage (via app ou job).
- Na exclusão do `CollectionType`, decidir: bloquear se houver itens, ou avisar e cascatear (apaga itens → valores → imagens → arquivos). Para segurança, **bloquear por padrão** e oferecer exclusão forçada.

## 6. Fluxos CRUD

**Tipo de coleção**
- Criar → formulário simples (nome, descrição) → ao salvar, semear os 2 campos de sistema → redirecionar para o editor de campos.
- Editar → adicionar/remover/reordenar `FieldDefinition` (sistema não deletável).
- Excluir → bloquear se houver itens (ou confirmação explícita com cascata).

**Item**
- Criar → escolher tipo → formulário dinâmico (campos do template) + upload de imagens → salvar `item`, `item_field_values` e `item_images` numa transação.
- Listar → filtrar por tipo; busca por nome; mostrar `is_primary` como thumbnail.
- Editar → mesmo formulário dinâmico pré-preenchido.
- Excluir → cascata em valores e imagens (e arquivos).

**Validação** fica na aplicação, centralizada num "validador de field_type" — evita duplicar regra em cada tela.

## 7. Decisões e tradeoffs

- **EAV × JSON:** EAV (tabela `item_field_values`) é o que dá "campos customizáveis" de verdade e permite consultas por campo. JSON é mais simples, mas consultas ficam mais feias. Para o seu caso, EAV com colunas tipadas é um bom meio-termo.
- **`name_cache` em `items`:** como Nome é um `FieldDefinition`, listar itens exige JOIN + filtro por "field cujo nome é Nome". Para um sistema pequeno, dá para fazer o JOIN direto; se a listagem ficar lenta ou o código feio, denormalize o nome em `items.name_cache` (atualizado ao salvar). Isso é otimização, não muda a estrutura do template.
- **Estado de conservação:** sendo `select` com `options` editáveis por tipo, você pode ter escalas diferentes para HQ e Moedas sem criar estrutura nova. Se quiser uma escala **global e fixa**, dá para validar contra um enum único na aplicação.
- **"ID" da HQ:** se for um código único de catálogo, vale considerar um índice único parcial sobre `item_field_values` (campo "ID" + tipo). Se for só o número da edição, `text` livre basta.
- **Integridade:** FK com `ON DELETE CASCADE` em `item_field_values` e `item_images`; em `field_definitions`, ao remover um campo, apagar os valores correspondentes (cascade) — avisar o usuário antes.

## 8. Perguntas para refinar

1. É **web** (single-user ou multiusuário)? Tem preferência de stack (ex.: Django, Laravel, Node/Next + Prisma, Supabase)?
2. O "Estado de Conservação" deve ter **escala fixa global** ou **opções editáveis por tipo**?
3. "Super-heróis envolvidos" é **lista livre (tags)** ou um **cadastro à parte** de heróis?
4. Precisa de **busca/filtros por campo customizado** já no MVP, ou só listagem por nome?
5. Quantos itens por tipo você espera (dezenas, milhares)? Isso define se a denormalização de nome já vale a pena.

Se você me disser a stack e responder essas 5, eu já monto o **schema SQL** e a estrutura de telas/endpoints do MVP.
