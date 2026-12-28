import { FormEvent, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { api, ApiClientError, errorMessage, notifyTypesChanged } from '../api/client';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { FilterDialog } from '../components/FilterDialog';
import { useToast } from '../components/Toast';
import { usePageTitle, useQuery } from '../hooks/useQuery';
import {
  conservationLabel,
  describeFilter,
} from '../lib/format';
import type { FilterCondition, Item } from '../types';

function focusItemsHeading(): void {
  window.setTimeout(() => {
    const heading = document.getElementById('items-heading');
    if (heading) {
      if (!heading.hasAttribute('tabindex')) heading.setAttribute('tabindex', '-1');
      heading.focus();
    }
  }, 80);
}

interface ItemCardProps {
  item: Item;
  conservation: string | null;
  from: string;
  onDelete: (item: Item) => void;
}

function ItemCard({ item, conservation, from, onDelete }: ItemCardProps) {
  const visibleTags = item.tags.slice(0, 3);
  const extraTags = item.tags.slice(3);
  const editLink = `/itens/${item.id}/editar`;
  return (
    <li className="item-card card">
      <div className="item-thumb">
        {item.thumbnailUrl ? (
          <img src={item.thumbnailUrl} alt="" loading="lazy" />
        ) : (
          <span className="thumb-placeholder" aria-hidden="true">
            Sem imagem
          </span>
        )}
      </div>
      <div className="item-card-body">
        <div className="item-card-heading">
          <h2 className="item-card-title">
            <Link to={editLink} state={{ from }}>
              {item.name}
            </Link>
          </h2>
          <span className="quantity-pill" aria-label={`Quantidade: ${item.quantity}`}>
            ×{item.quantity}
          </span>
        </div>
        <div className="item-card-meta">
          {conservation && <span className="badge badge-accent">{conservation}</span>}
          <span className="badge">Qtd. {item.quantity}</span>
        </div>
        {item.tags.length > 0 && (
          <div className="item-tags" aria-label="Tags">
            {visibleTags.map((tag) => (
              <span className="tag-pill" key={tag.id}>
                {tag.name}
              </span>
            ))}
            {extraTags.length > 0 && (
              <>
                <span className="tag-more" title={extraTags.map((tag) => tag.name).join(', ')}>
                  +{extraTags.length} tags
                </span>
                <span className="sr-only">
                  Outras tags: {extraTags.map((tag) => tag.name).join(', ')}
                </span>
              </>
            )}
          </div>
        )}
        <div className="item-card-actions">
          <Link
            to={editLink}
            state={{ from }}
            className="btn btn-secondary btn-sm"
            aria-label={`Editar ${item.name}`}
          >
            Editar
          </Link>
          <button
            type="button"
            className="btn btn-ghost btn-sm btn-danger-text"
            aria-label={`Excluir ${item.name}`}
            onClick={() => onDelete(item)}
          >
            Excluir
          </button>
        </div>
      </div>
    </li>
  );
}

export function ItemsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const { pushToast } = useToast();
  const filtersButtonRef = useRef<HTMLButtonElement>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const listFrom = `${location.pathname}${location.search}`;

  const typeParam = searchParams.get('tipo');
  const qParam = searchParams.get('q') ?? '';
  const filtersParam = searchParams.get('filters') ?? '';
  const rawPageParam = searchParams.get('page') ?? '1';
  const pageParam = /^\d+$/.test(rawPageParam) && Number(rawPageParam) >= 1 ? Number(rawPageParam) : 1;

  const [searchInput, setSearchInput] = useState(qParam);
  const [notice, setNotice] = useState<string | null>(null);
  const [filterOpen, setFilterOpen] = useState(false);
  const [itemToDelete, setItemToDelete] = useState<Item | null>(null);
  const [deletingItem, setDeletingItem] = useState(false);

  useEffect(() => {
    if (document.activeElement?.id === 'items-search') return;
    setSearchInput(qParam);
  }, [qParam]);

  const parsedFilters = useMemo<FilterCondition[] | null>(() => {
    if (!filtersParam) return [];
    try {
      const parsed: unknown = JSON.parse(filtersParam);
      if (!Array.isArray(parsed)) return null;
      return parsed.filter(
        (entry): entry is FilterCondition =>
          Boolean(entry) &&
          typeof entry === 'object' &&
          typeof (entry as FilterCondition).fieldId === 'number' &&
          typeof (entry as FilterCondition).op === 'string',
      );
    } catch {
      return null;
    }
  }, [filtersParam]);

  const updateParams = useCallback(
    (mutate: (next: URLSearchParams) => void, replace = false) => {
      const next = new URLSearchParams(searchParams);
      mutate(next);
      setSearchParams(next, { replace });
    },
    [searchParams, setSearchParams],
  );

  useEffect(() => {
    if (filtersParam && parsedFilters === null) {
      updateParams((next) => {
        next.delete('filters');
        next.delete('page');
      }, true);
      setNotice('Filtros inválidos foram descartados.');
    }
  }, [filtersParam, parsedFilters, updateParams]);

  const typesQuery = useQuery(() => api.listTypes(), []);
  const types = typesQuery.data ?? [];

  const selectedSummary = useMemo(
    () => types.find((type) => String(type.id) === typeParam) ?? null,
    [types, typeParam],
  );

  useEffect(() => {
    if (typesQuery.loading || !typesQuery.data) return;
    if (types.length === 0) return;
    if (!typeParam) {
      const next = new URLSearchParams(searchParams);
      next.set('tipo', String(types[0].id));
      setSearchParams(next, { replace: true });
    }
  }, [typesQuery.loading, typesQuery.data, types, typeParam, searchParams, setSearchParams]);

  const typeQuery = useQuery(
    () => (selectedSummary ? api.getType(selectedSummary.id) : Promise.resolve(null)),
    [selectedSummary?.id],
  );
  const type = typeQuery.data;

  const tagsQuery = useQuery(() => api.listTags(), []);
  const tags = tagsQuery.data ?? [];
  const tagsById = useMemo(() => new Map(tags.map((tag) => [tag.id, tag.name])), [tags]);

  const filtersValid = parsedFilters !== null;

  const itemsQuery = useQuery(
    () => {
      if (!selectedSummary || !filtersValid) return Promise.resolve(null);
      return api.listItems({
        collectionTypeId: selectedSummary.id,
        q: qParam || undefined,
        filters: parsedFilters ?? [],
        page: pageParam,
      });
    },
    [selectedSummary?.id, qParam, filtersParam, pageParam, filtersValid],
  );

  useEffect(() => {
    if (
      itemsQuery.error instanceof ApiClientError &&
      itemsQuery.error.code === 'INVALID_FILTERS' &&
      filtersParam
    ) {
      updateParams((next) => {
        next.delete('filters');
        next.delete('page');
      }, true);
      setNotice('Alguns filtros foram descartados porque não existem mais neste tipo.');
    }
  }, [itemsQuery.error, filtersParam, updateParams]);

  const title = selectedSummary ? `Itens · ${selectedSummary.name}` : 'Itens';
  usePageTitle(title);

  const applySearch = (event: FormEvent) => {
    event.preventDefault();
    updateParams((next) => {
      const term = searchInput.trim();
      if (term) next.set('q', term);
      else next.delete('q');
      next.delete('page');
    });
  };

  const clearAllFilters = () => {
    updateParams((next) => {
      next.delete('q');
      next.delete('filters');
      next.delete('page');
    });
    setSearchInput('');
    setNotice(null);
    focusItemsHeading();
  };

  const applyFilters = (nextFilters: FilterCondition[]) => {
    updateParams((next) => {
      if (nextFilters.length > 0) next.set('filters', JSON.stringify(nextFilters));
      else next.delete('filters');
      next.delete('page');
    });
    setNotice(null);
  };

  const removeFilter = (index: number) => {
    const current = parsedFilters ?? [];
    applyFilters(current.filter((_, idx) => idx !== index));
    window.setTimeout(() => filtersButtonRef.current?.focus(), 0);
  };

  const changeType = (newTypeId: string) => {
    const next = new URLSearchParams();
    next.set('tipo', newTypeId);
    setSearchParams(next);
    setSearchInput('');
    setNotice(null);
  };

  const goToPage = (page: number) => {
    updateParams((next) => {
      if (page <= 1) next.delete('page');
      else next.set('page', String(page));
    });
    focusItemsHeading();
  };

  const handleDeleteItem = async () => {
    if (!itemToDelete) return;
    setDeletingItem(true);
    try {
      await api.deleteItem(itemToDelete.id);
      notifyTypesChanged();
      pushToast('success', `Item "${itemToDelete.name}" excluído.`);
      setItemToDelete(null);
      const meta = itemsQuery.data?.meta;
      if (meta && meta.totalItems <= 1 && meta.page > 1) {
        updateParams((next) => {
          const target = meta.page - 1;
          if (target <= 1) next.delete('page');
          else next.set('page', String(target));
        }, true);
      } else {
        itemsQuery.reload();
      }
      focusItemsHeading();
    } catch (error) {
      pushToast('error', errorMessage(error));
      setItemToDelete(null);
    } finally {
      setDeletingItem(false);
    }
  };

  const activeFilters = parsedFilters ?? [];
  const hasActiveFilters = activeFilters.length > 0;
  const hasSearch = qParam.trim() !== '';
  const items = itemsQuery.data?.items ?? [];
  const meta = itemsQuery.data?.meta;

  const header = (
    <header className="page-header">
      <div>
        <p className="eyebrow">Catálogo</p>
        <h1 id="items-heading" tabIndex={-1}>
          {selectedSummary ? selectedSummary.name : 'Itens'}
        </h1>
        <p className="page-subtitle">
          {selectedSummary
            ? 'Itens cadastrados neste tipo de coleção.'
            : 'Escolha um tipo de coleção para ver o catálogo.'}
        </p>
      </div>
      {selectedSummary && (
        <div className="header-actions">
          <label htmlFor="type-switcher" className="sr-only">
            Trocar tipo de coleção
          </label>
          <select
            id="type-switcher"
            className="input type-switcher"
            value={selectedSummary.id}
            onChange={(event) => changeType(event.target.value)}
          >
            {types.map((candidate) => (
              <option key={candidate.id} value={candidate.id}>
                {candidate.name}
              </option>
            ))}
          </select>
          {type && type.imageViews.length === 0 ? (
            <Link
              to={`/tipos/${type.id}`}
              className="btn btn-primary is-disabled"
              aria-disabled="true"
              tabIndex={-1}
              onClick={(event) => event.preventDefault()}
            >
              Novo item
            </Link>
          ) : (
            <Link
              to={`/itens/novo?tipo=${selectedSummary.id}`}
              state={{ from: `/itens${searchParams.toString() ? `?${searchParams.toString()}` : ''}` }}
              className="btn btn-primary"
            >
              Novo item
            </Link>
          )}
        </div>
      )}
    </header>
  );

  if (typesQuery.loading) {
    return (
      <div className="page">
        {header}
        <div className="item-grid" aria-label="Carregando itens">
          {[0, 1, 2].map((index) => (
            <div className="card skeleton-card" key={index} aria-hidden="true">
              <div className="skeleton skeleton-thumb" />
              <div className="skeleton skeleton-line skeleton-title" />
              <div className="skeleton skeleton-line" />
              <div className="skeleton skeleton-line skeleton-short" />
            </div>
          ))}
        </div>
      </div>
    );
  }

  if (typesQuery.error) {
    return (
      <div className="page">
        {header}
        <div className="error-banner" role="alert">
          <p>Não foi possível carregar os tipos: {errorMessage(typesQuery.error)}</p>
          <button type="button" className="btn btn-secondary" onClick={typesQuery.reload}>
            Tentar novamente
          </button>
        </div>
      </div>
    );
  }

  if (types.length === 0) {
    return (
      <div className="page">
        {header}
        <div className="empty-state">
          <p className="eyebrow">Comece por aqui</p>
          <h2>Crie seu primeiro tipo de coleção</h2>
          <p>
            Defina os campos do template e as views de imagem obrigatórias para começar a cadastrar
            itens.
          </p>
          <Link to="/tipos" className="btn btn-primary">
            Criar tipo de coleção
          </Link>
        </div>
      </div>
    );
  }

  if (typeParam && !selectedSummary) {
    return (
      <div className="page">
        {header}
        <div className="empty-state">
          <p className="eyebrow">Não encontrado</p>
          <h2>Tipo de coleção não encontrado</h2>
          <p>Ele pode ter sido excluído. Escolha outro tipo na navegação.</p>
          <Link to="/tipos" className="btn btn-primary">
            Ver tipos de coleção
          </Link>
        </div>
      </div>
    );
  }

  if (!selectedSummary) {
    return (
      <div className="page">
        {header}
        <div className="card skeleton-card" aria-hidden="true">
          <div className="skeleton skeleton-line skeleton-title" />
          <div className="skeleton skeleton-line" />
        </div>
      </div>
    );
  }

  return (
    <div className="page">
      {header}

      {typeQuery.error && (
        <div className="error-banner" role="alert">
          <p>Não foi possível carregar o template do tipo: {errorMessage(typeQuery.error)}</p>
          <button type="button" className="btn btn-secondary" onClick={typeQuery.reload}>
            Tentar novamente
          </button>
        </div>
      )}

      {type && type.imageViews.length === 0 && (
        <div className="notice" role="status">
          Este tipo ainda não tem view de imagem.{' '}
          <Link to={`/tipos/${type.id}`}>Adicione uma view no editor do tipo</Link> para cadastrar
          itens.
        </div>
      )}

      {notice && (
        <div className="notice" role="status">
          {notice}
        </div>
      )}

      <section className="toolbar card" aria-label="Busca e filtros">
        <form className="search-form" onSubmit={applySearch} role="search">
          <label htmlFor="items-search" className="field-label">
            Buscar por nome
          </label>
          <div className="search-row">
            <input
              ref={searchInputRef}
              id="items-search"
              className="input"
              type="search"
              placeholder="Digite parte do nome do item…"
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
            />
            <button type="submit" className="btn btn-secondary">
              Buscar
            </button>
            {hasSearch && (
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => {
                  setSearchInput('');
                  updateParams((next) => {
                    next.delete('q');
                    next.delete('page');
                  });
                  window.setTimeout(() => searchInputRef.current?.focus(), 0);
                }}
              >
                Limpar busca
              </button>
            )}
          </div>
        </form>
        <div className="toolbar-actions">
          <button
            ref={filtersButtonRef}
            type="button"
            className="btn btn-secondary"
            onClick={() => setFilterOpen(true)}
          >
            Filtros ({activeFilters.length})
          </button>
          {(hasActiveFilters || hasSearch) && (
            <button type="button" className="btn btn-ghost" onClick={clearAllFilters}>
              Limpar tudo
            </button>
          )}
        </div>
      </section>

      {hasActiveFilters && (
        <div className="filter-chips" aria-label="Filtros ativos">
          {activeFilters.map((filter, index) => {
            const label = describeFilter(filter, type?.fields ?? [], tagsById);
            return (
              <span className="chip" key={`${filter.fieldId}-${filter.op}-${index}`}>
                <span>{label}</span>
                <button
                  type="button"
                  className="chip-remove"
                  aria-label={`Remover filtro ${label}`}
                  onClick={() => removeFilter(index)}
                >
                  ×
                </button>
              </span>
            );
          })}
        </div>
      )}

      <div className="list-summary" aria-live="polite">
        {itemsQuery.loading && !itemsQuery.data ? (
          <p className="muted">Carregando itens…</p>
        ) : meta ? (
          <p>
            <strong>
              {meta.totalItems} {meta.totalItems === 1 ? 'item' : 'itens'} · {meta.totalQuantity}{' '}
              {meta.totalQuantity === 1 ? 'peça' : 'peças'}
            </strong>
            <span className="muted">
              {' '}
              · Página {meta.page} de {meta.totalPages}
            </span>
          </p>
        ) : null}
      </div>

      {itemsQuery.error && (
        <div className="error-banner" role="alert">
          <p>Não foi possível carregar os itens: {errorMessage(itemsQuery.error)}</p>
          <button type="button" className="btn btn-secondary" onClick={itemsQuery.reload}>
            Tentar novamente
          </button>
        </div>
      )}

      {itemsQuery.loading && !itemsQuery.data && (
        <div className="item-grid" aria-label="Carregando itens">
          {[0, 1, 2, 3].map((index) => (
            <div className="card skeleton-card" key={index} aria-hidden="true">
              <div className="skeleton skeleton-thumb" />
              <div className="skeleton skeleton-line skeleton-title" />
              <div className="skeleton skeleton-line" />
              <div className="skeleton skeleton-line skeleton-short" />
            </div>
          ))}
        </div>
      )}

      {!itemsQuery.loading && !itemsQuery.error && meta && meta.totalItems === 0 && (
        <div className="empty-state">
          {hasActiveFilters || hasSearch ? (
            <>
              <p className="eyebrow">Sem resultados</p>
              <h2>Nenhum item encontrado</h2>
              <p>Nenhum item corresponde aos filtros ou à busca atuais.</p>
              <button type="button" className="btn btn-primary" onClick={clearAllFilters}>
                Limpar filtros e busca
              </button>
            </>
          ) : (
            <>
              <p className="eyebrow">Catálogo vazio</p>
              <h2>Nenhum item ainda</h2>
              <p>Cadastre o primeiro item deste tipo preenchendo o template e enviando as imagens.</p>
              <Link to={`/itens/novo?tipo=${selectedSummary.id}`} className="btn btn-primary">
                Cadastrar primeiro item
              </Link>
            </>
          )}
        </div>
      )}

      {!itemsQuery.error && items.length > 0 && (
        <>
          <ul className="item-grid">
            {items.map((item) => (
              <ItemCard
                key={item.id}
                item={item}
                conservation={type ? conservationLabel(type, item) : null}
                from={listFrom}
                onDelete={setItemToDelete}
              />
            ))}
          </ul>
          {meta && meta.totalPages > 1 && (
            <nav className="pagination" aria-label="Paginação">
              <button
                type="button"
                className="btn btn-secondary"
                disabled={meta.page <= 1}
                onClick={() => goToPage(meta.page - 1)}
              >
                Anterior
              </button>
              <span aria-live="polite">
                Página {meta.page} de {meta.totalPages}
              </span>
              <button
                type="button"
                className="btn btn-secondary"
                disabled={meta.page >= meta.totalPages}
                onClick={() => goToPage(meta.page + 1)}
              >
                Próxima
              </button>
            </nav>
          )}
        </>
      )}

      <FilterDialog
        open={filterOpen}
        onClose={() => setFilterOpen(false)}
        fields={type?.fields ?? []}
        filters={activeFilters}
        tags={tags}
        onApply={applyFilters}
      />

      <ConfirmDialog
        open={itemToDelete !== null}
        title={`Excluir item "${itemToDelete?.name ?? ''}"?`}
        confirmLabel="Excluir item"
        danger
        busy={deletingItem}
        onCancel={() => setItemToDelete(null)}
        onConfirm={handleDeleteItem}
      >
        <p>
          O item {itemToDelete ? `(${itemToDelete.quantity} peça(s))` : ''} será removido junto com
          suas imagens, arquivos no storage e associações de tags. Esta ação não pode ser desfeita.
        </p>
      </ConfirmDialog>
    </div>
  );
}
