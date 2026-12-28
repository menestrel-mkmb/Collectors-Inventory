# Plano — Feature Sketch do MVP (interfaces, jornada e UI)

> Origem: time Orca **Feature Sketch** (Manager - Product Owner, Designer - UX, Designer - UI) consultado em 2026-12-28, revisado pelo time **Review Frontend Implementation** e consolidado com README/briefings.
> Escopo: catálogo CRUD offline/single-user; sem autenticação, conferência, histórico ou valor de mercado.

## 1. Premissas e cortes

- App local via `docker-compose`; sem PWA, sync, multiusuário ou acesso remoto. O único acesso publicado é o front em `127.0.0.1:8080`.
- Fluxo principal: escolher/criar **tipo de coleção** → montar template (campos + views de imagem) → cadastrar/editar **itens** com formulário dinâmico, imagens obrigatórias por view e tags → listar com busca/filtros dinâmicos.
- Um item é salvo completo: todos os campos obrigatórios válidos e uma imagem para cada view do tipo. Não existe rascunho.
- Exceção controlada: ao **adicionar uma view nova** a um tipo que já tem itens, os itens antigos ficam com "imagem pendente" nessa view; continuam listados (thumbnail = primeira view por `(position, id)` que tenha imagem, ou placeholder) e só voltam a salvar quando a imagem pendente for enviada. Remover view com imagens é bloqueado.
- Fora do MVP: dashboard/estatísticas, tema escuro, ordenação manual da lista, colunas configuráveis, edição em lote, import/export, lixeira/desfazer, crop/visualizador de imagem, administração de tags, busca global entre tipos, login, backup automático.

## 2. Arquitetura de informação e rotas

| Rota | Tela / papel |
|---|---|
| `/` | Redireciona para `/itens`. Sem tipos mostra vazio com CTA "Criar tipo de coleção". |
| `/itens` | Sem `?tipo=`, redireciona para o primeiro tipo (ou mostra o vazio de tipos). Catálogo do tipo: busca `q`, filtros dinâmicos, paginação, totais **"X itens · Y peças"** (refletem busca/filtros ativos). |
| `/itens/novo?tipo=<id>` | Formulário dinâmico de criação. Sem tipo válido, mostra seletor de tipo. |
| `/itens/:id/editar` | Mesmo formulário, pré-preenchido; também é a visualização do item. |
| `/tipos` | Lista de tipos (nome, descrição, nº de itens/peças) + criar tipo. |
| `/tipos/:id` | Editor do tipo: dados (nome/descrição), abas/seções **Campos**, **Imagens** (views) e **Zona de risco** (excluir), com atalho para os itens. |

- Contexto (tipo, `q`, filtros, página) vive na URL; refresh/voltar preserva a visão. Trocar de tipo, aplicar/remover filtro ou busca reseta `page=1`.
- Filtros inválidos na URL (campo removido → `400 INVALID_FILTERS`) são descartados com aviso e recarregamento, nunca tela de erro seca.
- Rota/recurso inexistente mostra "não encontrado" com retorno à lista.
- Sidebar/ shell com tipos e "Tipos de coleção"; em telas pequenas vira seletor no topo.
- Rótulos: **"Coleções"** na navegação, **"Tipo de coleção"** nos formulários.

## 3. Fluxos e estados

### 3.1 Tipos e template
- Criar tipo pede nome e descrição; backend semeia em transação **Nome** (`text`, obrigatório, posição 0, `systemKey=name`), **Estado de Conservação** (`select`, obrigatório, posição 1, default `good`, `systemKey=conservation`) e a view **Principal** (posição 0). Abre o editor.
- Ordem de campos e views é sempre `(position, id)`. Campos de sistema aparecem com cadeado e regras visíveis: não excluir, não alterar nome/tipo/obrigatório. Em **Nome** só `position` é editável; em **Estado de Conservação** `options`, `default_value` e `position` são editáveis (a escala Mint…Poor é a semente padrão; remover opção em uso ou o default é bloqueado pela API com `409 SELECT_OPTION_IN_USE`).
- Editor salva por entidade: dados do tipo têm botão Salvar; cada campo/option/view é editado em linha/cartão com **Salvar/Cancelar** e estado de envio; adicionar campo/view abre formulário; excluir pede confirmação; ↑/↓ faz swap de posições (dois PUTs; em falha, recarrega e mostra erro). Ordenação sempre desempata por id.
- Campo: nome, tipo (`text`, `textarea`, `integer`, `decimal`, `date`, `boolean`, `select`, `tags`, `url` — imutável após criar), obrigatório, valor padrão (controle por tipo; sem default para `tags` na UI) e, para `select`, editor de opções `{id,label}` (id gerado `^[a-z0-9][a-z0-9_-]{0,63}$`, único; label 1–120). Remover opção em uso: tentativa retorna 409 com contagem e mensagem exibida.
- Excluir campo: diálogo informa a cascata e a contagem de itens afetados (`usageCount`) antes de confirmar.
- Views: adicionar/renomear/reordenar/excluir. Máximo 10 views. Última view ou view com imagens não podem ser excluídas (mostra contagem). Aviso ao adicionar view com itens existentes (gera imagem pendente).
- Excluir tipo: sem itens → confirmação simples; com itens → bloqueio padrão explicando a contagem e, como alternativa, exclusão forçada em confirmação reforçada (digitar o nome do tipo) deixando explícita a cascata em itens, valores, imagens e objetos no bucket.

### 3.2 Lista de itens, busca e filtros
- Cabeçalho: tipo ativo, totais **"X itens · Y peças"** (filtrados por `q`/filtros), botão "Novo item" (bloqueado com orientação se o tipo não tiver view).
- Busca por nome (`q`, submit explícito) é o único filtro de Nome; o campo de sistema Nome não aparece no construtor de filtros.
- Filtros dinâmicos em AND: campo → operador → valor, com operadores e controles por tipo:
  - `text`/`textarea`/`url`: `eq`, `contains`, `in` (texto simples; `in` = lista separada por vírgula)
  - `integer`/`decimal`: `eq`, `gte`, `lte`, `in` (número; `in` = lista separada por vírgula)
  - `date`: `eq`, `gte`, `lte`, `in` (input date; `in` = datas separadas por vírgula)
  - `boolean`: `eq` (select Sim/Não)
  - `select`: `eq`, `in` (select de labels; `in` = checkboxes de opções)
  - `tags`: `contains` (select de tags por nome, envia id inteiro)
- Filtros aplicados por ação explícita (botão/Enter), viram chips removíveis, com "Limpar filtros"; `in` vazio não é enviado. Estado na URL.
- Lista: cards/linhas com thumbnail (primeira view com imagem, placeholder acessível se pendente), nome, Estado de Conservação (label), quantidade, até 3 tags e menu de ações Editar/Excluir. Desktop em grade/tabela densa; mobile em cartões. Ordenação fixa recentes (`createdAt desc, id desc`), sem seletor de sort/pageSize (fixo 24).
- Estados distintos: carregando (skeleton), sem itens ("Nenhum item ainda" + CTA), filtros sem resultado ("Nenhum item encontrado" + limpar filtros), erro com "Tentar novamente".
- Paginação no servidor com intervalo e total; página fora do intervalo é limitada à última página pela API; exclusão do último item da página volta uma página.

### 3.3 Criar/editar/excluir item
- Formulário dinâmico: todos os campos (inclusive `tags`) ordenados por `(position, id)`, em coluna principal; imagens na coluna lateral (desktop) ou abaixo (mobile). Quantidade inteira ≥ 1 (default 1) ao lado dos campos.
- Controles: texto, textarea, número (integer/decimal com passo adequado; entrada em ponto, ex. `9.8`), data, booleano (radio group Sim/Não; opcional inclui "Não informado"), select (exibe label, envia id), url e tags com autocomplete + criação inline ("Criar tag 'X'"). Criação inline cria a tag global via API; se duplicada (`409 TAG_EXISTS` com `existing`), reutiliza a existente. Tag criada e item cancelado permanece no catálogo global (limitação aceita). Contrato de teclado do CreatableTagInput: setas navegam opções, Enter seleciona/cria sem submeter o formulário, Backspace só remove chip com campo vazio, Esc fecha a lista, foco permanece no input/chip após remover; opção "Criar tag 'X'" é anunciada e selecionável; inputs com 16px no mobile para evitar zoom no iOS.
- Na edição, a página busca `GET /items/:id` e `GET /collection-types/:id`; campos novos obrigatórios com default são pré-preenchidos com o default; sem default ficam vazios e são exigidos no salvar.
- Imagens: um slot por view com label, preview local imediato, obrigatoriedade ("2 de 3 imagens"), seletor de arquivo real e focável, troca por substituição e botão "Descartar nova imagem" (volta à existente). Validação local de formato `jpg/png/webp` e tamanho máximo (10 MB por imagem, máx. 10 views). Erro fica no slot sem descartar o restante. View pendente aparece como "Falta imagem: {view}" e bloqueia o salvar com foco/rolagem para o slot. Não há botão de remover imagem.
- Envio atômico: create sempre `multipart/form-data` com `payload` JSON + arquivos `image_<viewId>` para todas as views; edit usa JSON se nenhuma imagem mudou, ou multipart com apenas os arquivos novos (views sem imagem existente exigem arquivo). Enquanto envia, botão fica em "Enviando..." (sem progresso falso).
- Validação inline no blur/submit, `aria-invalid`/`aria-describedby`, resumo de erros no topo (`role="alert"`) com links que focam o campo/slot; mapear `details[].field` (`name`, `quantity`, `customData.<fieldId>`, `image_<viewId>`). Falha preserva os dados digitados e mostra banner persistente; sucesso → toast e volta à lista mantendo contexto (ou fica no item editado).
- Guarda de alterações sujas: `beforeunload` nativo + bloqueio de navegação interna (React Router blocker) + confirmação no Cancelar. Progresso/estado indeterminado de envio.
- Excluir item: diálogo com nome e quantidade, avisando que imagens e tags serão removidas; foco inicial no Cancelar.

## 4. Direção visual — "ficha de catálogo"

Ferramenta de colecionador com aparência de ficha de museu/catálogo impresso: papel quente, tinta quase preta, um único acento verde-petróleo, títulos em serifada e dados em sans com números tabulares. Sem gradientes, vidro, sombras decorativas, emojis ou ícones supérfluos. Sem dark mode no MVP. Fontes do sistema (serifada para títulos, sans para UI, mono para números/IDs) para funcionar 100% offline.

### Tokens (`tokens.css`)
| Token | Valor | Uso |
|---|---|---|
| `--bg` | `#F5F2EC` | fundo da aplicação |
| `--surface` | `#FFFFFF` | cards, inputs, modais |
| `--surface-2` | `#ECE7DD` | hover, cabeçalhos, superfícies secundárias |
| `--border` / `--border-strong` | `#D6D0C4` / `#8A8478` | divisores / bordas de controles (≥3:1) |
| `--text` / `--text-muted` | `#1C1B18` / `#5A564D` | texto e apoio (≥4.5:1) |
| `--placeholder` / `--disabled` | `#6F6A5F` / `#A39C8F` | placeholder e texto desabilitado (verificar contraste de apoio) |
| `--accent` / `--accent-hover` | `#1F4D46` / `#173C36` | ações primárias, links, foco |
| `--accent-soft` | `#E3EEEA` | seleção, chips ativos |
| `--success` / `--warning` / `--danger` | `#2E6B3F` / `#8A5A00` / `#A3241C` | feedback sempre com ícone + texto |
| `--danger-bg` | `#FBEAE8` | banner de exclusão forçada |
| `--focus` | `outline: 2px solid var(--accent)`, offset 2px | foco visível; em botão primário usar offset sobre superfície |
| Espaço | base 4px: 4/8/12/16/24/32/48 | layout e componentes |
| Raios | 6px controles, 10px cards | containers |
| Sombra | `0 1px 2px rgba(28,27,24,.08)` | apenas cards/popover/modal |

Conservação: badge neutro com o texto do label (Mint…Poor), sem escala de cor por nível; cor nunca é o único indicador de estado. Alvos: ≥24px em desktop com espaçamento (WCAG 2.5.8) e ≥44px em toque/mobile (`<768px`).

## 5. Componentes reutilizáveis e inventário de estados

- **Shell**: AppShell (sidebar de tipos + topo), SkipLink, PageHeader (h1 com foco programático na troca de rota e scroll ao topo), EmptyState, ErrorBanner, Skeleton, Toast (`role="status"`, `aria-live="polite"`), ConfirmDialog (dialog acessível, foco preso, Esc fecha e devolve foco; botão destrutivo nunca é o foco inicial), Badge/ConservationChip, Pagination, Stat.
- **Formulários**: Button (primary/secondary/ghost/danger; loading/disabled), Field (label persistente, hint, erro, obrigatório), Input/Select/Textarea/Switch/QuantityInput, DynamicField (matriz por `field_type`), CreatableTagInput (combobox ARIA com criação inline), ImageViewSlot, ErrorSummary.
- **Template**: TypeForm, FieldEditorRow (nome, tipo imutável em edição, obrigatório, default, options), OptionsEditor, ImageViewsEditor, reordenação ↑/↓ (nunca só drag).
- **Catálogo**: FilterBuilder (campo → operador válido → controle por tipo), FilterChips, ItemCard/ItemRow, TagsList, Pagination.
- **Estados por tela**: loading (skeleton), empty inicial, empty filtrado, erro com retry, sucesso (toast/foco previsível), validação inline + resumo, upload com estado "Enviando..." e erro por slot, recurso inexistente (404).
- **Acessibilidade (WCAG 2.2 AA)**:
  - Documento `lang="pt-BR"`; `document.title` e `h1` únicos por rota; RouteAnnouncer move foco para o `<main>`/h1 ao navegar; região viva persistente no DOM anuncia contagem de resultados, toasts e status ("Enviando...", "Salvo").
  - Navegação completa por teclado; skip link; labels visíveis; foco visível e nunca encoberto (`scroll-padding-top/bottom` pela altura real de cabeçalho/barra de ações); controles usam `--border-strong` (≥3:1); `--border` só para divisores decorativos; validar contraste de placeholder, hover, selecionado, erro, disabled e do anel de foco sobre `--accent`.
  - Erros no blur/submit: `aria-invalid` + `aria-describedby`, resumo `role="alert"` no topo com links que focam o campo/slot visível; sem validação nativa em popup; erro de servidor mapeado por `details[].field` e mantido até correção; falha em diálogo mantém o diálogo aberto e anuncia; IDs únicos para campos repetidos; indicador textual obrigatório/opcional.
  - Diálogos (`ConfirmDialog`, exclusão forçada): `role="dialog"`/`aria-modal`, `aria-labelledby`/`aria-describedby`, foco preso, Esc fecha, foco inicial no Cancelar (foco no input na exclusão forçada com instrução associada e erro anunciado; comparação do nome digitado com trim/case-insensitive), retorno ao gatilho ou ao heading se o gatilho sumiu. Drawer de filtros mobile também é dialog; menu mobile é disclosure com `aria-expanded`, Esc e teclado.
  - Destinos de foco definidos: salvar → heading da lista/item + anúncio; excluir → heading/lista (ou card vizinho); aplicar filtro → botão "Filtros (N)" + anúncio de resultados; paginar → heading/lista; limpar filtros → heading/lista; remover chip → próximo chip ou botão de filtros.
  - Controles compostos: botões ↑/↓ com nomes ("Mover campo X para cima") e desabilitados nos limites; `CreatableTagInput` com contrato de teclado acima; QuantityStepper com label e botões rotulados; alvos ≥24px desktop, ≥44px em toque/mobile (inclusive chips, fechar diálogo, paginação e ações do card); inputs ≥16px no mobile.
  - Imagens: thumbnail decorativa (`alt=""`) quando o nome do item está adjacente; botão de abrir/ver com nome "Ver imagem {view} de {nome}"; prévia local com alt "Prévia — {view}"; input de arquivo real focável (não `display:none`).
  - Estrutura: lista semântica (`ul/li` ou tabela real com `th`/`caption`) com texto completo de nomes truncados e "+N tags" disponível no DOM; ordem de foco = ordem visual; todos os campos dinâmicos (inclusive `tags`) na coluna principal por `(position, id)` e imagens em painel complementar; barra fixa mobile testada em 320px/zoom sem cobrir foco; `prefers-reduced-motion` respeitado; estado nunca só por cor.

## 6. Responsividade

- **≥1024px**: sidebar fixa, lista densa (grade/tabela), filtros na barra, formulário em 2 colunas (campos à esquerda; imagens à direita), ações no rodapé.
- **768–1023px**: sidebar compacta/seletor no topo, lista em 2 colunas, tabela simplificada.
- **<768px**: 1 coluna; itens em cards; filtros em dialog/drawer com "Aplicar"; formulário em coluna única com barra de ações fixa e `scroll-padding-bottom`; editor de campos em cards com ↑/↓; ações em menu rotulado; upload empilhado; alvos ≥44px.

## 7. Critérios de aceite do sketch

1. Todas as rotas e estados existem e são alcançáveis sem mouse; foco vai ao h1 na troca de rota e é devolvido após diálogos.
2. Criar tipo já o deixa utilizável (campos de sistema + view Principal) e o editor respeita as regras de sistema e o modelo salvar/cancelar por entidade.
3. É possível criar um item com todas as views preenchidas numa única ação, filtrar por todos os operadores suportados com os controles definidos, ver totais filtrados e editar/excluir; item com view pendente fica visível com placeholder e não salva até completar.
4. Exclusões destrutivas pedem confirmação com impacto; tipo com itens exige confirmação reforçada; dados do formulário são preservados em erro e protegidos por guarda de alterações sujas.
5. Contraste, foco visível, labels, erros e diálogos atendem WCAG 2.2 AA nos fluxos principais; layout funciona em 320px, 768px e 1280px, com zoom 200% de texto, reflow sem rolagem 2D em 320 CSS px equivalentes a 400% em 1280 e espaçamento de texto (1.4.12); aceite inclui roteiro só-teclado e smoke de leitor de tela (NVDA/VoiceOver), não apenas axe/Playwright.
