# Plano — Feature Sketch do app Android (Collector Inventory)

> Origem: time Orca **Feature Sketch** (Manager - Product Owner, Designer - UX, Designer - UI) consultado em 2026-12-28 a partir de `main` (branch `feat/android` → `docs/android-planning`); consolidado com o resumo técnico Android e os planos do MVP web (`poc-sketch.md`, `poc-implementation.md`, `poc-reviews.md`). Nenhum arquivo foi editado pelos times.
> Alvo: **app Android nativo standalone/offline**, módulo Gradle `mobile/`, sem HTTP/NestJS/nginx/Docker/sync. O web (`backend/`, `frontend/`, `docker-compose.yml`) fica intocado.

## 1. Premissas e decisões fechadas

- Kotlin + Jetpack Compose + Material 3, activity única, Navigation Compose, `WindowSizeClass` (compact/medium/expanded).
- `applicationId` `com.collector.inventory`, nome **Collector Inventory**, `minSdk 26`, `targetSdk` atual.
- Room + KSP + SQLite empacotado (`androidx.sqlite:sqlite-bundled`) para garantir JSON1; `kotlinx.serialization`; Coroutines/Flow; ViewModel + `StateFlow`; DI manual; Coil para imagens locais.
- Imagens no armazenamento privado (`filesDir/images/...`), caminho relativo no banco; original validado por magic bytes (JPEG/PNG/WebP) e limite 10 MB; downsampling só na exibição. Photo Picker/GetContent, sem câmera no MVP.
- `allowBackup=false` — dados e imagens vivem só no aparelho; desinstalar/limpar dados apaga o acervo (risco aceito explicitamente no MVP; exportação/importação fica para depois).
- App começa vazio (sem seed demo). Sem permissão de INTERNET. Tema único claro (“ficha de catálogo”), sem dark mode/dynamic color.
- Paridade de domínio com o backend web (tipos de campo, campos de sistema, limites, validação, tags, filtros, exclusões, imagens por view, códigos/`details.field`). Erros de UI seguem o mapeamento do envelope atual (`name`, `quantity`, `customData.<fieldId>`, `image_<viewId>`, `filters[i]...`, `options`, `defaultValue`).

## 2. Arquitetura de informação e navegação

| Destino | Papel | Voltar |
|---|---|---|
| `catalogo` (início) | Catálogo do tipo ativo: busca, filtros, chips, cards, totais, paginação | sai do app (back do sistema) |
| `tipos` | Lista de tipos de coleção + criar tipo | vai para `catalogo` |
| `tipo_editor/{typeId}` | Editor do tipo em abas **Campos**, **Imagens** e **Ajustes** (nome/descrição + zona de risco) | `tipos` (ou `catalogo` se veio de lá) |
| `item_novo?typeId=` / `item_editar/{itemId}` | Formulário dinâmico de item (mesmo composable) | catálogo / editor; guarda de alterações sujas intercepta |

- **Dois destinos de topo**: Catálogo e Tipos de coleção (não há bottom bar). Em medium/expanded, `NavigationRail`/drawer permanente com os tipos; em compacto, o título do tipo na `TopAppBar` abre menu com outros tipos + “Gerenciar tipos...”.
- **Início**: Catálogo do último tipo usado (persistido em DataStore/SharedPreferences); se não existir, primeiro tipo; sem tipos → `tipos` com vazio e CTA “Criar tipo de coleção”.
- **Sem seletor de tipo no “novo item”**: o item nasce sempre no tipo ativo do catálogo. Trocar o tipo ativo **substitui** o destino (não empilha) e limpa `q`, filtros e página.
- **Sem tela de detalhe**: tocar no card abre a edição. O tipo do item é imutável. Campo URL é só validado (não abre navegador).
- Filtros e edição de campo/view usam diálogo/tela modal (não destinos). Exclusões usam diálogo de confirmação.
- **Pós-ação**: criar/salvar item → volta ao catálogo preservando busca/filtros/página/rolagem (item novo visível e anunciado); excluir item → catálogo (se era o último da página, recua uma página); excluir tipo ativo → `tipos` (Catálogo resolve próximo tipo ou vazio); criar tipo → abre o editor substituindo a entrada de criação; excluir campo/view → permanece no editor.
- **Back**: back do sistema/seta volta um destino. Formulário sujo abre diálogo “Descartar alterações?” (Continuar editando em foco; Descartar; Salvar). Diálogos/modais consomem o back antes da tela. Back preditivo herda o sistema; com formulário sujo a guarda cancela a prévia.
- **Estado sobrevivente** (rotação/morte de processo): `typeId` no back stack; no catálogo `q` aplicada, filtros, página/rolagem e dados carregados em `SavedStateHandle`/VM; no editor, aba/campo expandido/rascunho de edição; no formulário, todos os valores digitados, tags selecionadas, flags de dirty e chaves das imagens já copiadas para staging. Não persistir: snackbar, foco, diálogos transitórios.

## 3. Fluxos e estados por tela

### 3.1 Tipos de coleção
- Lista (nome, descrição, `X itens · Y peças`, contagem de campos/views) com vazio inicial + CTA e erro com “Tentar novamente”.
- Criar tipo: tela/diálogo com nome e descrição; salva e abre o editor já com **Nome** (`text`, obrigatório, posição 0, `systemKey=name`), **Estado de Conservação** (`select`, obrigatório, posição 1, default `good`, opções Mint…Poor) e view **Principal** semeados em transação. Nome único case-insensitive.
- Excluir tipo: sem itens → confirmação simples; com itens → bloqueio explicando a contagem + exclusão forçada em **Ajustes/Zona de risco** exigindo digitar o nome do tipo (comparação trim/case-insensitive), deixando explícita a cascata (itens, valores, imagens, arquivos). Botão perigoso só habilita quando o nome casa; foco inicial em Cancelar; erro mantém o diálogo aberto e anuncia.

### 3.2 Editor do tipo
- Abas: **Campos**, **Imagens**, **Ajustes**. Dados do tipo (nome/descrição) têm botão Salvar próprio.
- Campos em cartões recolhíveis (um expandido por vez), ordenados por `(position, id)`; campos de sistema com cadeado e regras visíveis; ↑/↓ faz swap com dois PUTs/transações e recarrega em falha com aviso (nunca otimista silencioso).
- Adicionar/editar campo: nome, tipo (imutável após criar, seletor desabilitado com explicação), obrigatório, valor padrão (controle por tipo; sem default para `tags`), editor de opções `{id,label}` para `select`. Salvar/Cancelar por entidade; estado “Salvando…”. Remover opção em uso/default → erro `SELECT_OPTION_IN_USE` exibido na linha com contagem.
- Excluir campo: diálogo informa cascata (remove a chave de `custom_data`, sincroniza `item_tags`) e `usageCount`/itens afetados.
- Imagens: adicionar/renomear/reordenar/excluir views (1–10). Última view ou view com imagens bloqueada com contagem. Adicionar view a tipo com itens exige confirmação explícita de que os itens existentes ficarão com imagem pendente.
- Regras de sistema: Nome só edita `position` e `defaultValue` (usado quando `name` do item é omitido); Conservação edita `options`, `defaultValue` e `position`; nome/tipo/obrigatório bloqueados; não excluir campos de sistema.

### 3.3 Catálogo de itens
- Cabeçalho: tipo ativo (seletor), busca por nome com submit explícito (IME “Buscar”, botão limpar), ação “Filtros (N)”, ação primária “Novo item” (desabilitada com orientação se o tipo não tiver view — invariante garantido).
- Busca `q` é o único filtro de Nome; campo Nome não aparece no construtor de filtros.
- **Filtros dinâmicos** em modal (tela cheia no compacto para suportar IME/fonte 200%; diálogo no medium/expanded), em AND, até 20 filtros, operadores estritos por tipo:
  - `text`/`textarea`/`url`: `eq`, `contains`, `in` (texto; `in` = lista separada por vírgula);
  - `integer`/`decimal`: `eq`, `gte`, `lte`, `in` (números; vírgula);
  - `date`: `eq`, `gte`, `lte`, `in` (datas `YYYY-MM-DD`; vírgula);
  - `boolean`: `eq` (Sim/Não);
  - `select`: `eq`, `in` (select/checkboxes por label, envia id);
  - `tags`: `contains` (seletor de tag por nome, envia id inteiro).
- Aplicar filtro, buscar ou remover filtro reseta para página 1. Chips removíveis em `FlowRow` + “Limpar filtros”. Filtro restaurado que referencia campo removido é descartado com snackbar “Filtros removidos: campo excluído”, nunca erro seco.
- Cards (lista em compacto): thumbnail 64dp (primeira view por `(position,id)` com imagem; placeholder textual acessível quando pendente), nome, badge de conservação (texto, sem escala de cor), quantidade, até 3 tags + “+N”, menu “Mais ações” (Editar/Excluir) e toque no card = editar.
- Rodapé com totais **“X de Y itens · Z peças”** (refletem busca/filtros, `liveRegion`) e paginação **Anterior / Página X de Y / Próxima** (alvos ≥48dp; página fora do intervalo é limitada à última). Ordenação fixa `createdAt desc, id desc`, `pageSize` 24.
- Estados: skeleton, vazio inicial com CTA, vazio filtrado com “Limpar filtros”, erro com “Tentar novamente” mantendo filtros, item com imagem pendente com placeholder “Imagem pendente: {view}”.

### 3.4 Formulário de item (novo/editar)
- Campos na ordem `(position, id)` (incluindo `tags`), com **Nome** no topo (fora de `custom_data`), quantidade inteira ≥1 (stepper −/campo/+, default 1), e seção “Imagens (N de M obrigatórias)” — no compacto após os campos de sistema, com atalho “Faltam N imagens” na barra inferior quando houver pendência.
- Controles por tipo: texto, textarea, número inteiro/decimal (teclado numérico, entrada em ponto `9.8`), data (`DatePickerDialog`, exibição dd/MM/aaaa, valor `YYYY-MM-DD`), booleano (radio group Sim/Não; opcional inclui “Não informado”), select (exibe label, envia id), URL (teclado URI, validação `http(s)`), tags com autocomplete + criação inline.
- **Tags**: chips removíveis + campo com sugestões; setas navegam, Enter/IME seleciona ou cria sem submeter, Backspace só remove com campo vazio, “Criar tag 'X'” anunciada e selecionável, foco permanece no campo/chip. Criação inline grava a tag global imediatamente (paridade com o web; duplicata case-insensitive reutiliza a existente; tag criada permanece se o item for cancelado — limitação aceita e documentada).
- **Imagens por view**: um slot por view com label, preview, “Escolher imagem” (Photo Picker; fallback GetContent), “Trocar”, “Descartar nova imagem”; validação local de magic bytes e 10 MB logo após a escolha, erro no slot sem descartar o restante. Ao escolher, copiar imediatamente para diretório de staging privado e guardar a chave no estado salvo (URI do Photo Picker não sobrevive à morte de processo). View pendente aparece como “Falta imagem: {view}” e bloqueia salvar (foco/rolagem para o slot). Não há botão de remover imagem (substituição apenas).
- **Validação e envio**: validação local no blur e no submit; resumo no topo (`liveRegion` assertivo) com itens acionáveis que rolam/focam o campo/slot; erros de domínio mapeados para campo/slot. Falha preserva tudo e exibe banner persistente. “Salvar” fica habilitado até iniciar o envio (“Salvando…”, bloqueia toque duplo). Salvar é uma operação atômica local: move arquivos do staging, grava item + `item_tags` + `item_images` em transação, remove arquivos antigos/novos em falha; nunca deixa arquivo final órfão.
- **Guarda de sujo**: back/seta/Cancelar com alterações → diálogo “Descartar alterações?” com foco inicial em “Continuar editando”; descartar cancela temporários de imagem; salvar → snackbar + retorno ao catálogo com contexto e anúncio.
- Excluir item: diálogo com nome e quantidade, avisando que imagens e tags serão removidas; foco inicial em Cancelar; apaga banco e arquivos (arquivo que falhar fica órfão e é logado; banco é a verdade).

## 4. Direção visual — “ficha de catálogo” em Material 3

Mesma identidade do web, tema único claro (`lightColorScheme`, `dynamicColor = false`, barra de status light para o modo escuro do sistema não inverter ícones). Sem gradientes, vidro, sombras decorativas, emojis ou ícones supérfluos; fontes do sistema (serifada em títulos, sans na UI, mono em números/IDs) para zero bytes e 100% offline.

| M3 | Token web → valor | Uso |
|---|---|---|
| primary / onPrimary | `--accent #1F4D46` / `#FFFFFF` | ações primárias, links, foco |
| primaryContainer / onPrimaryContainer | `--accent-soft #E3EEEA` / `--accent-hover #173C36` | chips ativos, seleção |
| secondary / secondaryContainer / onSecondaryContainer | `#5A564D` / `--surface-2 #ECE7DD` / `--text #1C1B18` | botões tonais, chips, seleção |
| background / onBackground | `--bg #F5F2EC` / `--text #1C1B18` | fundo do app |
| surface / onSurface | `--surface #FFFFFF` / `--text #1C1B18` | cards, campos, diálogos |
| surfaceVariant / onSurfaceVariant | `--surface-2 #ECE7DD` / `--text-muted #5A564D` | cabeçalhos, texto de apoio |
| outline / outlineVariant | `--border-strong #8A8478` / `--border #D6D0C4` | borda de controle (≥3:1) / divisor decorativo |
| error / onError / errorContainer / onErrorContainer | `--danger #A3241C` / `#FFFFFF` / `--danger-bg #FBEAE8` / `--danger-hover #7E1B15` | erro e ações destrutivas |
| inverseSurface / inverseOnSurface | `#1C1B18` / `#F5F2EC` | snackbar |
| extras | success `#2E6B3F`, warning `#8A5A00`, disabled `#746E62`, placeholder `#6B665B` | sempre com ícone + texto |

- Superfícies com elevação 0 + borda `outlineVariant`; sombra só em diálogo/sheet/menu (`--shadow`). `surfaceTint = surface` (sem tint).
- Tipografia: `FontFamily.Serif` SemiBold em `headlineSmall` 26/32 e `titleLarge` 20/28; `FontFamily.Sans` em `titleMedium` 16/24 SemiBold, `bodyLarge` 16/24, `bodyMedium` 14/20, `labelLarge` 14/20 Medium; `FontFamily.Monospace` 14–16 em quantidade, totais e IDs. Tudo em `sp`.
- Formas: 6dp (campos, chips, botões, thumbnail), 10dp (cards, sheet), 14dp (diálogos). FAB estendido com texto (“Novo item” / “Novo tipo”), nunca só ícone.
- Espaço base 4dp (4/8/12/16/24/32/48); margem lateral 16dp compacto, 24dp médio, 32dp expandido; largura máxima de conteúdo 1280dp.
- Contraste AA validado nos tokens (placeholder/disabled ≥5:1, controles ≥3:1); estado nunca só por cor (badge de conservação e pendência sempre textuais).

## 5. Layout adaptativo, IME e insets

- Edge-to-edge + `WindowInsets.safeDrawing`/`imePadding`; barra de ações do formulário respeita `navigationBarsPadding` e `imePadding`; `BringIntoViewRequester`/`scrollPadding` para o foco nunca ficar sob o teclado nem sob a barra de salvar.
- **Compacto (<600dp)**: 1 coluna; catálogo em cards; filtros em modal de tela cheia; editor em cartões; formulário 1 coluna (campos → imagens → ações); barra fixa inferior “Cancelar / Salvar item”.
- **Medium (600–839dp)**: rail de navegação; grade 2 colunas; formulário em 1 coluna com imagens em bloco; filtros em diálogo.
- **Expandido (≥840dp)**: drawer permanente 264dp; grade `GridCells.Adaptive(280–320dp)`; editor em dois painéis (lista + edição); formulário em 2 painéis (campos ⅔ · imagens/tags ⅓) com ações no rodapé; filtros em diálogo/painel lateral. Sem tabela densa no MVP (thumbnail é o reconhecimento).
- **Paisagem compacta**: imagens em grade 2 colunas; barra de salvar acessível; diálogos com altura máxima e rolagem.

## 6. Acessibilidade (WCAG 2.2 AA / TalkBack)

- Títulos com `semantics { heading() }`; troca de rota anuncia o título e move o foco para o heading; `liveRegion = Polite` para contagem de resultados, “Salvando…”, “Salvo” e snackbar; `Assertive` para resumo de erros.
- Alvos ≥48dp (chips, ícones, paginação, ações do card, fechar diálogo); nada depende de toque longo, hover ou drag. Botões ↑/↓ com rótulo completo (“Mover campo {nome} para cima”), desabilitados visual e semanticamente nas pontas.
- Erros: `Modifier.semantics { error(msg) }` + `supportingText` no campo; `ErrorSummary` acionável; erro de slot de imagem com texto no próprio slot; vínculo label/hint/obrigatório (“obrigatório” textual, não só `*`).
- Foco visível: anel 2dp `primary` com offset 2dp via `collectIsFocusedAsState` em botões/FAB/cards clicáveis (ripple sozinho não basta).
- Diálogos/modais: foco preso nativo (janela própria), foco inicial em Cancelar (exceção: exclusão forçada foca o campo de nome), retorno ao gatilho ao fechar; comparação do nome digitado com trim/case-insensitive; erro anunciado mantém o diálogo aberto.
- Imagens: thumbnail do card decorativa (`contentDescription = null`) pois o nome está adjacente; prévia do formulário com “Prévia — {view} de {nome}”; pendente anunciado pelo texto do badge. Sem visualizador fullscreen no MVP.
- Lista/cards: semântica agrupada (`mergeDescendants`/`clearAndSetSemantics` nas linhas) para não ler 5 nós; texto completo disponível mesmo com `maxLines`; select expõe label, nunca id; radio group Sim/Não com rótulo.
- Escala de fonte até 200%: tudo em `sp`, sem alturas fixas de texto, cards crescem, permitir quebra de linha em nomes/badges/botões; testar 320dp de largura e paisagem.

## 7. Componentes Compose reutilizáveis

- **Shell/tema**: `CollectorTheme` (ColorScheme + Type + Shapes + `CollectorColors` via `CompositionLocal`), `CollectorScaffold` (Scaffold edge-to-edge + insets), `CollectorTopAppBar` (título = h1, voltar do sistema, overflow “Mais ações”), `CollectorButton` (Primary/Secondary/Ghost/Danger × loading/disabled), `CollectorIconButton`, `CollectorTextField`, `CollectorDialog` (foco inicial em Cancelar), `SnackbarHost`, `Badge`, `SectionCard`, `EmptyState`, `ErrorState`, `SkeletonList/Grid` (sem shimmer), `ErrorSummary`.
- **Formulários**: `FieldWrapper` (label, hint, erro, obrigatório), `DynamicField` por tipo, `NumberField`, `DateField`, `BooleanField`, `SelectField` (`ExposedDropdownMenuBox`), `UrlField`, `TagField` (FlowRow de chips + sugestões + criar inline), `QuantityStepper`.
- **Imagens**: `ImageViewSlot` (label, preview 4:3 `ContentScale.Fit` sobre `surface-2`, estados “Falta imagem”, “Escolher imagem”/“Trocar”/“Descartar nova imagem”, erro no slot), `AsyncImage` do Coil com `size(...)` para thumbnails (evita OOM com originais de até 10 MB), placeholder = bloco `surface-2`.
- **Catálogo**: `ItemCard`, `TypeCard`, `SearchField`, `FilterDialog` (tela cheia compacto), `FilterChips`, `PaginationBar`, `TotalsBar`.
- **Editor**: `FieldEditorCard`, `OptionsEditor`, `ViewEditorRow`, `TypeDangerZone`, `ForcedDeleteDialog`, `ReorderButtons`.
- **Navegação**: `CatalogoScreen`/VM, `TiposScreen`/VM, `TipoEditorScreen`/VM, `ItemFormScreen`/VM, rotas com `SavedStateHandle`; `AppContainer` de DI manual com repositórios/interfaces.

## 8. Cortes e riscos assumidos

- Fora do MVP: dark theme/dynamic color, fontes empacotadas, drag para reordenar, visualizador/crop de imagem, câmera, compartilhar/exportar, widget, administração de tags, dashboard, backup/importação, login/sync, sort/pageSize configuráveis, tela de detalhe, seletor de tipo no novo item, abrir URL no navegador.
- Sem câmera: Photo Picker só cobre imagens existentes; registrar como risco de uso real (pós-MVP).
- `allowBackup=false`: perda total ao desinstalar/limpar dados/perder aparelho — decisão explícita do dono.
- Serifada do sistema varia por OEM; aceito para manter APK enxuto e offline.
- `PickVisualMedia` usa fallback `ACTION_OPEN_DOCUMENT`/GetContent em aparelhos antigos (API 26–29): validar no emulador.
- Modal de filtros em tela cheia no compacto evita a fragilidade de bottom sheet + IME + fonte 200%.
- Thumbnails de até 10 MB sem amostragem no Coil estouram memória: obrigatório `size()`/downsampling.
- `material-icons-extended` pesa ~1 MB: usar `material-icons-core` + poucos vetores próprios.
- Falha ao apagar arquivo órfão: banco é a verdade; logar e aceitar consumo residual (sem tela de limpeza no MVP).
- Reordenação com dois upserts: em falha, recarregar e mostrar erro; nunca otimista silencioso.

## 9. Critérios de aceite do sketch

1. Instalação limpa mostra vazio; criar tipo semeia Nome, Estado de Conservação e view Principal e abre o editor; criar item exige nome, quantidade ≥1 e todas as views; item aparece no catálogo e os totais batem.
2. View nova em tipo com itens mostra pendência e bloqueia salvar o item até enviar a imagem; não se exclui última view nem view com imagens; excluir campo mostra contagem e remove valores; tipo do campo não muda.
3. Tipo com itens só exclui após digitar o nome e some do catálogo e das listas, inclusive seus arquivos; outros tipos ficam intactos.
4. Girar, matar o processo e voltar preserva tipo, busca, filtros, página e rascunho do formulário enquanto os temporários existirem; filtro de campo removido é descartado com aviso.
5. Voltar sujo abre descarte; cancelar não deixa imagens finais; salvar/excluir devolve ao catálogo com contexto e anúncio.
6. Filtros cobrem todos os operadores da matriz com controles definidos, chips removíveis, totais filtrados e paginação determinística.
7. Em modo avião, sem INTERNET e sem prompt de permissão, todo o fluxo funciona.
8. Em compacto e tablet: TalkBack lê títulos, erros, contagens e nomes de ↑/↓; fonte 200% sem corte; alvos ≥48dp; contraste AA verificado; nenhum fluxo depende de hover, drag ou cor.
