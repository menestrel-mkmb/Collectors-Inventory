# Entrega — Collector Inventory MVP

> Status: **MVP implementado e validado** em `feat/poc`, com stack Docker Compose (`db`, `storage`, `back`, `front`) saudável e interface em `http://127.0.0.1:8080`.
> Planos de origem: [`poc-sketch.md`](poc-sketch.md), [`poc-implementation.md`](poc-implementation.md), [`poc-reviews.md`](poc-reviews.md).

## 1. Times Orca usados

| Fase | Time / bots | Resultado |
|---|---|---|
| Feature Sketch | Manager - Product Owner, Designer - UX, Designer - UI | Jornada, rotas, estados, direção visual "ficha de catálogo", tokens e acessibilidade → consolidado em `docs/plans/poc-sketch.md`. |
| Basic Feature Implementation | Developer - Backend, Developer - Frontend, Designer - UX, Designer - UI | Contrato de API, schema Prisma/PostgreSQL, validações, filtros JSONB, MinIO, arquitetura frontend e fatias → consolidado em `docs/plans/poc-implementation.md`. |
| Review Backend Implementation | Security Auditor, QA Engineer, Performance, Observability, DevSecOps, Data Analyst, Developer - Backend | Achados Must/Should de segurança, dados, performance, observabilidade, supply chain e QA incorporados em `docs/plans/poc-reviews.md`. |
| Review Frontend Implementation | Developer - Frontend, Tester - Devices/Responsive, Tester - A11y | Achados Must/Should de contrato×UI, responsividade e WCAG 2.2 AA incorporados em `docs/plans/poc-reviews.md`; revisão final da implementação também aplicada (ver §5). |

## 2. Branches e commits principais

- `docs/poc-planning` — planos do Feature Sketch e Basic Feature Implementation + revisões dos times.
- `feat/poc-backend-mvp` — API NestJS 11, Prisma 6, MinIO, validação central, filtros parametrizados, tags, health, testes Vitest.
- `feat/poc-frontend-mvp` — SPA React 19 + TypeScript + Vite, rotas, editor de tipos, formulário dinâmico, uploads, filtros, guarda de alterações, acessibilidade.
- `feat/poc-infra-mvp` — Dockerfiles multi-stage, nginx com proxy/headers/CSP, `docker-compose.yml`, `.env.example`, backup manual, smoke test e README.
- `fix/poc-mvp-hardening` — whitespace em campos texto, timeout de transação para uploads e preservação do input de busca.
- `fix/poc-backend-edge-cases` — validação com `customData` omitido, defaults só em obrigatórios, sync de tags set-based, limites de ids, `failedKeys`, proteção pós-commit e `Object.hasOwn` no sort.
- `fix/poc-frontend-review` — preservação de contexto da lista na edição, menu mobile em overlay com foco, âncoras do editor, quebra de textos longos em 320px, foco visível no campo de tags, inputs 16px, proteção de modais sujos, erros de filtro com foco/`aria-invalid`, imagem atual preservada em arquivo inválido, foco em `h1` após carga assíncrona e descrição em diálogos.
- `fix/poc-security-hardening` — allowlist de Host/Origin (anti-DNS rebinding) no backend e nginx, erro 413 para corpo >2MB, `filters` repetido → 400, stream sem vazar corpo no 304, `fieldSize` do multipart e correção do runbook/script de backup.
- `docs/poc-delivery` — esta entrega.
- Integração final: `feat/poc` (tudo mergeado).

## 3. Verificação executada (2026-12-28)

### Backend
- `npm test` (Vitest): **11/11 testes passando** — validação de magic bytes, opções `{id,label}`, `false`/`0` preservados, datas reais, URL http(s), `customData` omitido, default só em obrigatório, limite de id de tag, required/default/tags em consulta única, SQL parametrizado e matriz de filtros inválidos.
- `npm run build` / `tsc --noEmit`: ok.
- `docker compose up -d --build`: imagens base fixadas por digest; `back` aplica migration Prisma automaticamente e sobe não-root.
- `node scripts/smoke.mjs`: **SMOKE OK** contra `http://127.0.0.1:8080/api` — saúde, criação de tipo com seed de sistema + view Principal, campos de todos os tipos, tags/duplicata case-insensitive, item multipart com 2 views, erro de imagem ausente, listagem com `SUM(quantity)`, filtros `gte`/`contains`/`eq`, stream de imagem com ETag/304, update JSON, bloqueio de opção em uso, bloqueio de campo de sistema, bloqueio de tipo com itens e exclusão forçada removendo objetos do bucket.
- Verificações extras: `POST /items/:id/images` substitui imagem e invalida URL antiga; exclusão de campo `tags` sincroniza `item_tags` via SQL set-based; remoção de tag obrigatória retorna `409 FIELD_REQUIRED`; erro de rota inexistente retorna envelope JSON; `Origin`/`Host` externos são bloqueados (403 no backend / 444 no nginx); JSON >2MB retorna `413 FILE_TOO_LARGE` no envelope; `filters` repetido e `sort=toString` retornam 400; `customData` omitido aplica default de campo obrigatório e rejeita obrigatório sem default; campo opcional com default pode ser limpo no PUT.

### Interface / fluxos (Playwright + Chromium)
- Criar tipo `HQ` (seed Nome, Estado de Conservação, view Principal), adicionar campos `select` com opções, `tags`, `decimal`, `integer`, `boolean`; renomear view e adicionar `Verso`.
- Criar item com formulário dinâmico, tags inline (`Homem-Aranha`, `Venom`), upload de 2 imagens, validação de imagens obrigatórias; thumbnail carregada na lista; totais `1 item · 2 peças`.
- Busca `q` (com e sem resultado), filtros `gte`, `contains` de tags e `in` de select, chips removíveis, persistência após reload, recuperação de filtro inválido na URL.
- Edição com quantidade/nota e troca de imagem; totais atualizados (`3 peças`); guarda de alterações sujas (Cancelar + navegação com blocker, "Continuar editando" e "Descartar e sair"); exclusão de item com foco inicial em Cancelar e estado vazio.
- Editor de tipo: edição de opções de campo de sistema, erro de nome duplicado, reordenação ↑, exclusão de campo em uso com contagem, exclusão forçada de tipo digitando o nome (botão desabilitado até conferir), âncoras de seção funcionando.
- Regressões da revisão final: editar a partir da lista preserva `tipo/q/filtros`; menu mobile em overlay fica visível mesmo com a página rolada e devolve foco no Esc; dados longos (nome de item 200 chars, tag 60 chars, chip longo) não geram rolagem horizontal em 320px; modal de formulário sujo não fecha com Esc/backdrop; erro de filtro foca o controle inválido com `aria-invalid`/`aria-describedby`; arquivo inválido em item existente oferece "Manter imagem atual"; foco permanece no `h1` final após carga assíncrona; combobox de tags seleciona a primeira opção no primeiro ArrowDown; `ConfirmDialog` expõe o corpo em `aria-describedby`.
- Sem erros de console inesperados nos fluxos (apenas respostas HTTP 4xx esperadas dos testes de erro).

### Acessibilidade e responsividade
- `axe-core` (tags `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`, `wcag22aa`): **0 violações** em lista de itens, diálogo de filtros, editor de tipo, lista vazia de tipos, modal de criação, formulário de item mobile.
- Contraste calculado dos tokens: texto/fundo 15.4:1, muted/fundo 6.5:1, placeholder/branco 5.7:1, accent/branco 9.5:1, danger/branco 7.4:1, borda de controle/branco 3.7:1.
- Reflow sem rolagem horizontal em 320px, 375px (itens, formulário, editor de tipo, menu mobile aberto).
- Teclado/foco: `lang="pt-BR"`, título e foco no `h1` por rota, foco preso no diálogo (15 Tabs sem escapar), Esc fecha e devolve foco ao botão de filtros, foco inicial em Cancelar nos diálogos destrutivos, skip link, labels/erros vinculados por `aria-describedby`/`aria-invalid`.

### Infraestrutura
- `docker compose ps`: `db`, `storage`, `back`, `front` **healthy**.
- Portas publicadas no host: somente `127.0.0.1:8080` (loopback); `db`, `storage` e `back` sem porta pública.
- `docker compose down` (sem `-v`) e `docker compose up -d` preservaram dados nos volumes `collector_inventory_pgdata` e `collector_inventory_minio_data`.
- `./scripts/backup.sh ./backup-test-rel` (com `front`/`back` parados e `db`/`storage` de pé) resolveu o caminho para absoluto e gerou dump PostgreSQL + tar do volume MinIO com sucesso; arquivos de teste removidos.
- Nenhum container/volume de outro projeto foi alterado; banco e storage usam projeto `collector_inventory` e volumes próprios.

## 4. Limitações e itens não verificados

- Não houve teste manual com leitor de tela real (NVDA/VoiceOver); foi feito smoke automatizado (axe + teclado/foco).
- Navegadores testados: Chromium 159 headless; Firefox/Safari não foram executados.
- Performance não foi medida com dezenas de milhares de itens; o desenho atende centenas a milhares (GIN para tags, range/ILIKE em scan limitado ao tipo, conforme plano).
- Backup foi gerado, mas o procedimento de **restauração** não foi exercitado.
- Objetos órfãos em falha parcial do MinIO ficam registrados em log/`failedObjects` (limpeza automática fora do MVP).
- Sem autenticação/multiusuário (single-user em loopback, por desenho do MVP).
- Imagens de `docs/briefing/images/*.jpg` já estavam não rastreadas no repositório e foram mantidas como estavam.
- A revisão final dos times Orca na implementação (Review Backend/Frontend) apontou os itens corrigidos nas branches `fix/poc-backend-edge-cases`, `fix/poc-frontend-review` e `fix/poc-security-hardening`; não houve nova rodada de revisão pelos bots após essas correções (verificação feita por testes automatizados/Playwright descritos acima).
