# Plano — Feature Sketch do MVP (interfaces, jornada e UI)

> Origem: time Orca **Feature Sketch** (Manager - Product Owner, Designer - UX, Designer - UI) consultado em 2026-12-28, consolidado com o README e os briefings.
> Escopo: catálogo CRUD offline/single-user; sem autenticação, conferência, histórico ou valor de mercado.

## 1. Premissas e cortes

- App local via `docker-compose`; sem PWA, sync, multiusuário ou acesso remoto.
- Fluxo principal: escolher/criar **tipo de coleção** → montar template (campos + views de imagem) → cadastrar/editar **itens** com formulário dinâmico, imagens obrigatórias por view e tags → listar com busca/filtros dinâmicos.
- Fora do MVP: dashboard/estatísticas, tema escuro, ordenação manual da lista, colunas configuráveis, edição em lote, import/export, lixeira/desfazer, crop de imagem, administração de tags, busca global entre tipos, login.
- Um item só é salvo completo: todos os campos obrigatórios válidos e **uma imagem para cada view** do tipo. Não existe rascunho nem item parcialmente salvo.

## 2. Arquitetura de informação e rotas

| Rota | Tela / papel |
|---|---|
| `/` | Redireciona para `/itens`; sem tipos mostra vazio com CTA "Criar tipo de coleção". |
| `/itens` | Catálogo do tipo selecionado (`?tipo=<id>`); busca por nome, filtros dinâmicos, paginação, total de linhas e de peças. Sem lista "todos os tipos". |
| `/itens/novo?tipo=<id>` | Formulário dinâmico de criação. Se o tipo não vier na URL, oferece seletor de tipo. |
| `/itens/:id/editar` | Mesmo formulário, pré-preenchido; também é a visualização do item. |
| `/tipos` | Lista de tipos de coleção (nome, descrição, nº de itens/peças, aviso se sem view) + criar tipo. |
| `/tipos/:id` | Editor do tipo: seções/abas **Campos**, **Imagens** (views) e **Zona de risco** (excluir), com atalho para os itens do tipo. |

Decisões de navegação:
- O contexto (tipo, filtros, página) vive na URL; refresh/voltar preserva a visão. Trocar de tipo limpa filtros incompatíveis.
- Rota inexistente ou recurso excluído mostra estado "não encontrado" com retorno à lista.
- Sidebar/ shell com lista de tipos e link "Tipos de coleção"; em telas pequenas vira seletor no topo.
- Rótulo visível: **"Coleções"** na navegação e **"Tipo de coleção"** nos formulários para alinhar com o domínio da API.

## 3. Fluxos e estados

### 3.1 Criar/editar tipo de coleção
- Criar pede nome e descrição; backend semeia em transação os campos de sistema **Nome** (`text`, obrigatório, posição 0) e **Estado de Conservação** (`select`, obrigatório, posição 1, default `Good`) e uma view inicial **Principal** (posição 0). Em seguida abre o editor.
- Campos aparecem ordenados por `position`, com botões acessíveis ↑/↓. Campos de sistema exibem cadeado e regras: não excluir, não alterar nome/tipo/obrigatório; `options`, `position` e `default_value` editáveis.
- Adicionar/editar campo: nome, tipo (`text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select`, `tags`, `url`), obrigatório, valor padrão e, para `select`, editor de opções `{id, label}` com adicionar/renomear e remover (bloqueado se em uso). Tipo do campo é imutável após criação.
- Excluir campo: diálogo informa que os valores do campo serão apagados de N itens (contagem vinda da API) e confirma.
- Views de imagem: adicionar, renomear, reordenar ↑/↓, excluir; última view não pode ser excluída; view com imagens em uso não pode ser excluída (mostra contagem). Aviso de que adicionar view nova deixa itens existentes com imagem pendente.
- Excluir tipo: sem itens → confirmação simples; com itens → bloqueio padrão explicando a contagem e, como alternativa, exclusão forçada em confirmação reforçada (digitar o nome do tipo) deixando explícita a cascata em itens, valores, imagens e objetos no bucket.

### 3.2 Lista de itens, busca e filtros
- Cabeçalho: tipo ativo, totais **"X itens · Y peças"** (`totalItems` e `SUM(quantity)`), botão primário "Novo item" (bloqueado com orientação se o tipo não tiver view).
- Busca por nome (`q`) separada dos filtros; filtros dinâmicos em AND no formato campo → operador → valor, com operadores reduzidos ao tipo:
  - `text`/`textarea`/`url`: `eq`, `contains`, `in`
  - `integer`/`decimal`: `eq`, `gte`, `lte`, `in`
  - `date`: `eq`, `gte`, `lte`, `in`
  - `boolean`: `eq`
  - `select`: `eq`, `in` (seleção por label, envia id)
  - `tags`: `contains` (tag)
- Filtros aplicados por ação explícita (botão/Enter), viram chips removíveis, com "Limpar filtros"; estado na URL.
- Lista: cards/linhas com thumbnail da primeira view por `position`, nome, estado de conservação (label), quantidade, até 3 tags e ações Editar/Excluir. Desktop em grade/tabela densa; mobile em cartões.
- Estados distintos: carregando (skeleton), sem itens ("Nenhum item ainda" + CTA), filtros sem resultado ("Nenhum item encontrado" + limpar filtros), erro com "Tentar retry".
- Paginação no servidor com intervalo e total; exclusão do último item da página volta uma página. Ordenação fixa em mais recentes (`createdAt desc`).

### 3.3 Criar/editar/excluir item
- Formulário dinâmico na ordem de `position`: campos de sistema primeiro (Nome editável no valor; Estado de Conservação com default `Good`), depois campos customizados; **Quantidade** inteira ≥ 1 (default 1).
- Tipos de controle: texto, textarea, número inteiro/decimal, data, switch/checkbox, select (exibe label, envia id), url, tags com autocomplete + criação inline ("Criar tag 'X'") e remoção por chip/Backspace.
- Imagens: um slot por view com label, preview local imediato, obrigatoriedade ("2 de 3 imagens"), seletor de arquivo real (drag é atalho), troca por substituição; validação local de formato `jpg/png/webp` e tamanho máximo; erro fica no slot sem descartar o restante do formulário. Salvar fica habilitado durante o preenchimento (só bloqueia durante envio), mas o submit valida tudo e mostra resumo de erros no topo (role="alert") com links para os campos + mensagens inline (`aria-invalid`, `aria-describedby`), movendo foco ao primeiro erro.
- Envio atômico: `multipart/form-data` com `payload` JSON + arquivos `image_<viewId>` (na edição, envia apenas views com arquivo novo). Falha preserva os dados digitados; sucesso → toast e volta à lista mantendo tipo/filtros/página (ou permanece com confirmação).
- Cancelar com alterações sujas pede confirmação.
- Excluir item: diálogo com nome e quantidade, avisando que imagens e associações de tags serão removidas; foco inicial no Cancelar.

## 4. Direção visual — "ficha de catálogo"

Ferramenta de colecionador com aparência de ficha de museu/catálogo impresso: papel quente, tinta quase preta, um único acento verde-petróleo, títulos em serifada e dados em sans com números tabulares. Sem gradientes, vidro, sombras decorativas, emojis ou ícones supérfluos. Sem dark mode no MVP. Fontes do sistema (serifada para títulos, sans para UI, mono para números/IDs) para funcionar 100% offline sem baixar fontes.

### Tokens (`tokens.css`)
| Token | Valor | Uso |
|---|---|---|
| `--bg` | `#F5F2EC` | fundo da aplicação |
| `--surface` | `#FFFFFF` | cards, inputs, modais |
| `--surface-2` | `#ECE7DD` | hover, cabeçalhos de tabela, superfícies secundárias |
| `--border` / `--border-strong` | `#D6D0C4` / `#8A8478` | divisores / bordas de controles (≥3:1) |
| `--text` / `--text-muted` | `#1C1B18` / `#5A564D` | texto e apoio (≥4.5:1) |
| `--accent` / `--accent-hover` | `#1F4D46` / `#173C36` | ações primárias, links, foco |
| `--accent-soft` | `#E3EEEA` | seleção, chips ativos |
| `--success` / `--warning` / `--danger` | `#2E6B3F` / `#8A5A00` / `#A3241C` | feedback sempre com ícone + texto |
| `--danger-bg` | `#FBEAE8` | banner de exclusão forçada |
| `--focus` | `2px solid var(--accent)` com offset 2px | foco visível em tudo |
| Espaço | base 4px: 4/8/12/16/24/32/48 | layout e componentes |
| Raios | 6px controles, 10px cards | containers |
| Sombra | `0 1px 2px rgba(28,27,24,.08)` | apenas cards/popover/modal |

Conservação: badge neutro com o texto do label (Mint…Poor), sem escala de cor por nível; cor nunca é o único indicador de estado.

## 5. Componentes reutilizáveis e inventário de estados

- **Shell**: AppShell (sidebar de tipos + topo), PageHeader, EmptyState, ErrorBanner, Skeleton, Toast (`aria-live="polite"`), ConfirmDialog (modal acessível, foco preso, Esc fecha e devolve foco), Badge/ConservationChip, Pagination, Stat.
- **Formulários**: Button (primary/secondary/ghost/danger; loading/disabled), Field (label persistente, hint, erro, obrigatório), Input/Select/Textarea/Switch, DynamicField (matriz por `field_type`), CreatableTagInput (combobox ARIA com criação inline), ImageViewSlot (um por view; preview, trocar, erro), QuantityStepper (≥1).
- **Template**: FieldEditorRow expansível (nome, tipo, obrigatório, default, options), OptionsEditor, ImageViewsEditor, reordenação ↑/↓ (nunca só drag).
- **Catálogo**: FilterBuilder (campo → operador válido → controle por tipo), FilterChips, ItemCard/ItemRow, TagsList, ImageViewer (dialog).
- **Estados por tela**: loading (skeleton), empty inicial, empty filtrado, erro com retry, sucesso (toast/foco previsível), validação inline + resumo, upload com progresso/erro por slot, recurso inexistente (404).
- **Acessibilidade (WCAG 2.2 AA)**: navegação completa por teclado; skip link; labels visíveis (placeholder não é label); alvos ≥44px; foco visível (2px accent) e não encoberto por barras fixas (`scroll-padding`); erros com `aria-invalid`/`aria-describedby` e resumo `role="alert"`; diálogos `role="dialog"`/`aria-modal` com foco preso/retorno; `aria-live` para toasts; zoom 200% e reflow em 320px; `prefers-reduced-motion` respeitado; alt de imagens `"{nome} — {view}"`; estado nunca só por cor.

## 6. Responsividade

- **≥1024px**: sidebar fixa, lista densa (grade/tabela), filtros na barra, formulário em 2 colunas (campos à esquerda; imagens/tags à direita), ações no rodapé do formulário.
- **768–1023px**: sidebar compacta/seletor no topo, lista em 2 colunas, tabela simplificada.
- **<768px**: 1 coluna; itens em cards; filtros em painel/drawer com "Aplicar"; formulário em coluna única com barra de ações fixa e `scroll-padding-bottom`; editor de campos em cards com ↑/↓; ações em menu rotulado; upload empilhado abrindo seletor de câmera/arquivo.

## 7. Critérios de aceite do sketch

1. Todas as rotas e estados listados acima existem e são alcançáveis sem mouse.
2. Criar tipo já o deixa utilizável (campos de sistema + view inicial) e o editor respeita as regras de sistema.
3. É possível criar um item com todas as views preenchidas em uma única ação, filtrar por qualquer operador suportado, ver totais de itens/peças e editar/excluir.
4. Exclusões destrutivas pedem confirmação com impacto; tipo com itens exige confirmação reforçada.
5. Contraste, foco visível, labels, erros e diálogos atendem WCAG 2.2 AA nos fluxos principais; layout funciona em 320px, 768px e 1280px e com zoom 200%.
