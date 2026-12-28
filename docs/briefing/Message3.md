Fechado. Com essas decisões o desenho está estável. Vou consolidar o que muda e deixar o **fluxo de semeadura** e o **exemplo de campo customizado** prontos para você implementar.

## O que muda com suas confirmações

- **Escala global (6 níveis)** continua `is_system = true`, `field_type = select`, obrigatória, semeada em todo `CollectionType` novo.
- **Escalas nichadas** não são mais campos internos: viram **campos `select` comuns**, criados pelo usuário, com `options` próprias no JSONB. Ou seja, `Nota CGC` e `Grau Sheldon` são exatamente iguais a qualquer outro campo customizado — não há lógica especial no backend.
- **JSONB + GIN** confirmado como estratégia de filtro. Performance aceitável no seu volume; sem otimização prematura.
- **`field_type = select`** passa a ser o único mecanismo para “lista de opções fixa”. Não existe `multiselect` com opções fixas (tags cobrem multi-valor).

## Semeadura ao criar um `CollectionType`

Ao criar um tipo, o backend insere os campos de sistema numa transação. Pseudocódigo do `CollectionTypesService.create`:

```ts
async create(dto: CreateCollectionTypeDto) {
  return this.prisma.$transaction(async (tx) => {
    const type = await tx.collectionType.create({
      data: { name: dto.name, description: dto.description },
    });

    await tx.fieldDefinition.createMany({
      data: [
        {
          collectionTypeId: type.id,
          name: 'Nome',
          fieldType: 'text',
          required: true,
          position: 0,
          isSystem: true,
        },
        {
          collectionTypeId: type.id,
          name: 'Estado de Conservação',
          fieldType: 'select',
          required: true,
          position: 1,
          isSystem: true,
          options: ['Mint', 'Near Mint', 'Excellent', 'Good', 'Fair', 'Poor'],
          defaultValue: 'Good',
        },
      ],
    });

    return type;
  });
}
```

Regras que o serviço de `field_definitions` deve impor (para `is_system = true`):

| Operação | Permitido? |
|---|---|
| Excluir | ❌ bloquear |
| Alterar `field_type` | ❌ bloquear |
| Renomear `name` | ❌ bloquear (evita quebrar UI) |
| Alterar `options` | ✅ permitido (útil no estado de conservação) |
| Alterar `position` | ✅ permitido |
| Alterar `required` | ❌ bloquear (sistema é sempre obrigatório) |
| Alterar `default_value` | ✅ permitido |

## Exemplo concreto: usuário adiciona “Nota CGC”

No editor de campos do tipo “HQ”, o usuário cria:

```json
{
  "name": "Nota CGC",
  "fieldType": "select",
  "required": false,
  "position": 5,
  "options": ["10.0","9.8","9.6","9.4","9.2","9.0","8.5","8.0","7.5","7.0","6.5","6.0","5.5","5.0","4.5","4.0","3.5","3.0","2.5","2.0","1.5","1.0","0.5"]
}
```

O usuário pode preferir `decimal` com faixa 0.5–10.0 (validação na aplicação) se quiser digitação livre; `select` dá consistência e permite filtro por `in`. Ambos funcionam com JSONB — a diferença é só o tipo do valor armazenado (`"9.8"` como string em `select` vs `9.8` como número em `decimal`). Recomendo `select` para escalas padronizadas e `decimal` quando a precisão importa em agregações (ex.: “média das notas”).

## Validação de `options` no `select`

No `FieldDefinitionsService`, ao criar/atualizar um campo `select`:

- `options` deve ser array não vazio de strings (ou números, para escalas numéricas).
- Sem duplicatas.
- Ao salvar um `Item`, validar que o valor está em `options` do campo correspondente.

Como o schema permite `options JSONB`, os dois casos cabem sem mudança estrutural.

## Valores em `items.custom_data`

A chave do JSONB é o `id` do `FieldDefinition` (estável, não muda se o usuário renomear). Exemplo para uma HQ:

```json
{
  "12": "Marvel",
  "13": ["Homem-Aranha", "Hulk"],
  "14": "Amazing Spider-Man",
  "15": "9.8",
  "16": "Near Mint"
}
```

Onde `12` = Distribuidora (`text`), `13` = Super-heróis (`tags`, array de nomes ou de ids de tag — sugiro ids de tag), `14` = Série (`text`), `15` = Nota CGC (`select`), `16` = Estado de Conservação (`select`, sistema). O `Nome` do item fica na coluna `items.name` denormalizada, não no JSONB.

> Sugestão: para o campo `tags`, guardar no JSONB um array de **ids de tag** (não nomes), e deixar a tabela `item_tags` como índice de busca. Assim você tem os dois: JSONB para leitura rápida do item completo, e `item_tags` para filtro por tag via `JOIN`. Se quiser simplificar ainda mais, pode abandonar `item_tags` e filtrar tags com `custom_data @> '{"13": [42]}'` — o GIN resolve. Eu manteria `item_tags` só se você previr listar “todas as HQs com o Hulk” com frequência; caso contrário, só JSONB basta.

## Filtros dinâmicos: forma final

O endpoint `GET /items` aceita algo como:

```json
{
  "collectionTypeId": 1,
  "filters": [
    { "fieldId": 12, "op": "eq", "value": "Marvel" },
    { "fieldId": 15, "op": "in", "value": ["9.8","9.6"] },
    { "fieldId": 13, "op": "contains", "value": 42 }
  ],
  "page": 1,
  "pageSize": 50
}
```

O `ItemsFilterService` traduz cada condição para cláusula JSONB parametrizada:

| `op` | Tradução (exemplo) |
|---|---|
| `eq` | `custom_data ->> :id = :value` |
| `contains` (texto) | `custom_data ->> :id ILIKE '%' || :value || '%'` |
| `in` | `custom_data -> :id ?| ARRAY[...]` (para array) ou `custom_data ->> :id = ANY(...)` (para escalar) |
| `gte` / `lte` | `(custom_data ->> :id)::numeric >= :value` |
| `contains` (tag id) | `custom_data -> :id @> to_jsonb(:value::int)` |

Tudo parametrizado; nada de interpolar valor na string SQL. Como o volume é de milhares, mesmo um `seq scan` com filtro JSONB fica na casa de dezenas de ms — e o GIN cobre os casos de igualdade/contains.

## Próximos passos — o que detalhar agora

Escolha um (ou mais) e eu já entrego o código:

1. **Serviço de filtros dinâmicos no NestJS** — query builder parametrizado para JSONB, com todos os operadores.
2. **Módulo de `field_definitions`** — CRUD + regras de `is_system` + validação de `options`.
3. **Fluxo de upload de imagens** — multer local, validação de tipo/tamanho, `is_primary` e remoção de arquivo órfão.
4. **Formulário dinâmico no frontend (Vite)** — renderização por `field_type` e envio no formato `custom_data`.
5. **Schema Prisma completo** — tradução do SQL que passei para `schema.prisma`, pronto para `prisma migrate`.

Qual prefere começar?
