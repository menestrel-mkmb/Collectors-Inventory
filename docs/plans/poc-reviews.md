# Revisões dos planos — times Orca (Review Backend / Review Frontend Implementation)

> Data: 2026-12-28. Times consultados via Orca IDE após a consolidação de `docs/plans/poc-sketch.md` e `docs/plans/poc-implementation.md`.
> Participantes: Review Backend Implementation (Security Auditor, QA Engineer, Performance, Observability Reviewer, DevSecOps, Data Analyst, Developer - Backend) e Review Frontend Implementation (Developer - Frontend, Tester - Devices/Responsive, Tester - A11y). Nenhum arquivo foi editado pelos times.

## Achados Must e como foram resolvidos nos planos

### Backend / segurança / dados
| Achado | Resolução no plano |
|---|---|
| Serviços publicados em `0.0.0.0`, credenciais padrão, CSRF em API sem auth | Só `front` publicado em `127.0.0.1:8080`; db/storage/back sem porta no host; credenciais em `.env` (gitignored) + `.env.example`; middleware rejeita mutações com `Origin` não-local (`403 FORBIDDEN_ORIGIN`); bucket privado. |
| Exclusão forçada de tipo podia usar prefixo global `items/` | Coletar apenas chaves exatas dos itens do tipo; nunca prefixo global; testar com dois tipos populados; ordem transacional itens → tipo (views/campos cascade). |
| `DELETE /items/:id/images/:imageId` quebrava "item completo" | Rota mantida por contrato, mas bloqueia remoção que deixaria view vazia (`409 VIEW_REQUIRES_IMAGE`); substituição via `POST /items/:id/images` ou PUT do item. UI só substitui. |
| `POST /items` em JSON não consegue enviar imagens | `POST /items` é sempre `multipart/form-data` (`payload` + `image_<viewId>`); PUT aceita JSON (se todas as imagens existem) ou multipart. |
| `collectionTypeId` mutável no PUT e falta de pertencimento | Tipo imutável no PUT (divergência → 400); validar fieldId/viewId pertencentes ao tipo; validar imagem pertence ao item no stream. |
| Identidade dos campos de sistema posicional; contradição da escala de conservação | Novo campo `system_key` (`name`/`conservation`) para regras estáveis; semente Mint…Poor é padrão e options do Estado são editáveis conforme README (remover em uso bloqueado); Nome tem só `position`/`defaultValue` editáveis e defaultValue aplicado quando `name` omitido. |
| Limites de upload × nginx | Limite 10 MB/arquivo, máximo 10 views/arquivos, Multer com `fileSize/files/parts`, nginx `client_max_body_size 120m` e envelope JSON para 413/502. |
| Formato de decimal contraditório | Número JSON finito (`9.8`), limites `|v| ≤ 1e12`, até 6 casas; inteiro seguro; data de calendário real; URL http(s). |
| Valores `false`/`0` omitidos como vazios | Apenas `null`/`""`/`[]` contam como ausentes; `false` e `0` preservados. PUT = substituição total documentada. |
| `GET /items` sem `collectionTypeId` ambíguo | `collectionTypeId` obrigatório (400/404 claros); UI não tem lista global. |
| Erros/status inconsistentes, Prisma/Multer/nginx fora do envelope, `details` sem convenção | Tabela de códigos por status; `details` com `field` fixo (`name`, `quantity`, `customData.<id>`, `image_<viewId>`, `filters[i]...`); `message` pt-BR pronta; `requestId` no envelope; mapeamento Prisma; nginx JSON em 413/502. |
| `usageCount` não sustentava bloqueio por opção | 409 `SELECT_OPTION_IN_USE` com `{optionId, usageCount}` e mensagem exibida; UI não pré-desabilita (erro vem da API). |
| Tags ambíguas (fieldId, duplicata, default) | Regra explícita para `fieldId` (obrigatório com 0 ou 2+ campos tags), unicidade case-insensitive com `existing` em `TAG_EXISTS`, `item_tags` como índice derivado; remover última tag de campo obrigatório → 409. |
| Filtros sem tipo de valor / injeção / GIN | Matriz estrita op×tipo com tipos JSON definidos; `in` não vazio ≤100; SQL 100% parametrizado; `contains` textual via `POSITION(LOWER(...))`; tags via `@> jsonb_build_object(...)` usando GIN; validação antes do SQL. |
| Totais inflados por join / BigInt / paginação instável | Lista e totais no mesmo WHERE e transação, agregados só em `items`; BigInt → number; tie-break `id` em todo sort; página limitada a `[1,totalPages]`. |
| N+1 em collection-types/fields/views | Agregações em lote (`groupBy`, `jsonb_object_keys`), nunca loop por campo/tipo; limite de ~5 queries na listagem. |
| Stream de imagem em buffer e cache antigo | `StreamableFile` direto do MinIO com Content-Length/Type, ETag/304, `nosniff`; URL com `?v=` derivada da chave; objeto ausente 404, storage 502. |
| Sem observabilidade / limpeza best-effort silenciosa | Middleware de requestId + log estruturado sem payload/dados sensíveis; 5xx com stack; respostas de exclusão retornam `deletedObjects`/`failedObjects`; health com timeout 2s e sem segredos; rotação de log no compose. |
| Sem backup / supply chain | Backup automático declarado fora do MVP com runbook manual no README; `.env.example`, `.dockerignore`, lockfile + `npm ci`, imagens versionadas, backend não-root, aviso AGPL MinIO. |
| Imagem oficial `minio/minio` indisponível no Docker Hub | Usar `bitnamilegacy/minio:latest` (MinIO 2025.5.24) com data dir `/bitnami/minio/data`, credenciais `MINIO_ROOT_USER/PASSWORD`, bucket garantido pelo backend; console não publicado. |

### Frontend / responsividade / acessibilidade
| Achado | Resolução no plano |
|---|---|
| Controles de filtros sem tipo/controle para `in`, Nome duplicado com `q` | Contrato de valores por operador + controles definidos (texto/número/data; `in` como lista ou checkboxes de select; tags select); Nome fica só em `q`; `q` submit explícito; reset de página; URL inválida descartada com aviso. |
| Shape de `items[]` indefinido | Shape completo declarado (customData, tags união, images com url/versão, thumbnailUrl com fallback por view que tenha imagem). |
| Editor de tipo sem modelo de interação e sem editar nome/descrição | Salvar dados do tipo por formulário; campos/options/views com Salvar/Cancelar por linha; ↑/↓ swap via PUTs com reload em erro; nome/descrição incluídos; `id` de option gerado com formato/limites. |
| `details` sem convenção / nginx HTML | Convenção fixa de `field`; fallback pt-BR para resposta não-JSON; TAG_EXISTS reutiliza `existing`. |
| Upload × nginx e limite único | 10 MB/imagem, 10 views, nginx 120m com JSON 413/502; barra de envio "Enviando..." sem progresso falso. |
| Proteção de alterações sujas incompleta | `beforeunload` + blocker de navegação (data router) + confirmação no Cancelar + "Descartar nova imagem" no slot. |
| Campos de sistema primeiro vs `position` | Ordem única `(position, id)` para todos os campos (inclusive `tags`) na coluna principal; imagens em painel complementar; edição busca tipo + item. |
| Booleano opcional em switch | Radio group Sim/Não; opcional inclui "Não informado". |
| Foco/leitores de tela/AA incompletos | `lang=pt-BR`, título e h1 por rota, RouteAnnouncer/foco no main, live region persistente, destinos de foco após salvar/excluir/filtrar/paginar, diálogos/drawer/menu com semântica e foco preso, alvos ≥24px desktop/≥44px mobile, inputs 16px mobile, 400% reflow/text spacing, roteiro teclado + smoke NVDA/VoiceOver. |
| Contraste de controles | `--border-strong` obrigatório em controles (≥3:1); `--border` só decorativo; validar placeholder/hover/erro/disabled/foco. |
| Alt duplicado de thumbnail / estrutura de lista | Thumbnail decorativa quando nome adjacente; botão com nome completo; lista semântica/tabela com caption; texto completo de truncados e "+N tags" no DOM. |
| `TAG_EXISTS` e tags órfãs | Reutiliza existente; tag inline criada permanece se item cancelado (limitação documentada). |

## Ideias aceitas como Should/Nice (ou cortes)
- Sem TanStack Query/RHF/Zod no MVP (cliente fetch + estado local) para reduzir dependências; React Router data router para blocker.
- Sem visualizador de imagem fullscreen; sem seletor de sort/pageSize; sem drag como único meio; ordenação fixa `createdAt desc, id desc`.
- Cortado `ImageViewer`, `TYPE_WITHOUT_VIEWS` na UI (invariante garantido), `POST/DELETE /items/:id/images` não usados pela UI.
- Backup automático, métricas/alertas externos, tracing e auditoria append-only fora do MVP (runbook manual + logs com requestId).
