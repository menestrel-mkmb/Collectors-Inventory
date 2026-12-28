import { FormEvent, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api, ApiClientError, errorFieldMap, errorMessage, notifyTypesChanged } from '../api/client';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { FieldFormModal } from '../components/FieldFormModal';
import { Modal } from '../components/Modal';
import { useToast } from '../components/Toast';
import { usePageTitle, useQuery } from '../hooks/useQuery';
import {
  FIELD_TYPE_LABELS,
  isNameSystemField,
} from '../lib/format';
import type { FieldDefinition, ImageView } from '../types';

function parseId(value: string | undefined): number | null {
  if (!value || !/^\d+$/.test(value)) return null;
  const parsed = Number(value);
  return parsed > 0 ? parsed : null;
}

function focusElementById(id: string): void {
  window.setTimeout(() => {
    const element = document.getElementById(id);
    if (element) {
      if (!element.hasAttribute('tabindex')) element.setAttribute('tabindex', '-1');
      element.focus();
    }
  }, 60);
}

export function TypeEditorPage() {
  const params = useParams();
  const id = parseId(params.id);
  const navigate = useNavigate();
  const { pushToast } = useToast();
  const typeQuery = useQuery(() => {
    if (id === null) return Promise.reject(new ApiClientError(400, 'INVALID_ID', 'Tipo inválido.'));
    return api.getType(id);
  }, [id]);
  const type = typeQuery.data;

  usePageTitle(type ? `${type.name} · Tipo de coleção` : 'Tipo de coleção');

  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [typeErrors, setTypeErrors] = useState<Record<string, string>>({});
  const [typeFormError, setTypeFormError] = useState<string | null>(null);
  const [savingType, setSavingType] = useState(false);

  const [fieldModal, setFieldModal] = useState<{
    open: boolean;
    mode: 'create' | 'edit';
    field: FieldDefinition | null;
  }>({ open: false, mode: 'create', field: null });
  const [fieldToDelete, setFieldToDelete] = useState<FieldDefinition | null>(null);
  const [deletingField, setDeletingField] = useState(false);

  const [viewModal, setViewModal] = useState<{
    open: boolean;
    mode: 'create' | 'edit';
    view: ImageView | null;
  }>({ open: false, mode: 'create', view: null });
  const [viewName, setViewName] = useState('');
  const [viewError, setViewError] = useState<string | null>(null);
  const [savingView, setSavingView] = useState(false);
  const [viewToDelete, setViewToDelete] = useState<ImageView | null>(null);
  const [deletingView, setDeletingView] = useState(false);

  const [reordering, setReordering] = useState(false);
  const [liveMessage, setLiveMessage] = useState('');

  const [deleteTypeOpen, setDeleteTypeOpen] = useState(false);
  const [forceDeleteOpen, setForceDeleteOpen] = useState(false);
  const [forceInput, setForceInput] = useState('');
  const [forceError, setForceError] = useState<string | null>(null);
  const [deletingType, setDeletingType] = useState(false);

  useEffect(() => {
    if (type) {
      setName(type.name);
      setDescription(type.description ?? '');
      setTypeErrors({});
      setTypeFormError(null);
    }
  }, [type?.id, type?.name, type?.description]);

  const handleSaveType = async (event: FormEvent) => {
    event.preventDefault();
    if (!type) return;
    const errors: Record<string, string> = {};
    if (name.trim() === '') errors.name = 'Informe o nome do tipo de coleção.';
    if (name.trim().length > 100) errors.name = 'Use até 100 caracteres.';
    if (description.trim().length > 2000) errors.description = 'Use até 2000 caracteres.';
    setTypeErrors(errors);
    if (Object.keys(errors).length > 0) return;
    setSavingType(true);
    setTypeFormError(null);
    try {
      const updated = await api.updateType(type.id, {
        name: name.trim(),
        description: description.trim() === '' ? null : description.trim(),
      });
      typeQuery.setData(updated);
      notifyTypesChanged();
      pushToast('success', 'Dados do tipo atualizados.');
    } catch (error) {
      setTypeErrors(errorFieldMap(error));
      setTypeFormError(Object.keys(errorFieldMap(error)).length === 0 ? errorMessage(error) : null);
    } finally {
      setSavingType(false);
    }
  };

  const moveField = async (index: number, direction: -1 | 1) => {
    if (!type || reordering) return;
    const target = index + direction;
    if (target < 0 || target >= type.fields.length) return;
    const fields = [...type.fields];
    const moved = fields[index];
    [fields[index], fields[target]] = [fields[target], fields[index]];
    setReordering(true);
    try {
      for (let i = 0; i < fields.length; i += 1) {
        if (fields[i].position !== i) {
          await api.updateField(type.id, fields[i].id, { position: i });
        }
      }
      typeQuery.reload();
      setLiveMessage(`Campo ${moved.name} movido para a posição ${target + 1} de ${fields.length}.`);
      focusElementById('fields-heading');
    } catch (error) {
      pushToast('error', `Não foi possível reordenar: ${errorMessage(error)}`);
      typeQuery.reload();
    } finally {
      setReordering(false);
    }
  };

  const confirmDeleteField = async () => {
    if (!type || !fieldToDelete) return;
    setDeletingField(true);
    try {
      const result = await api.deleteField(type.id, fieldToDelete.id);
      pushToast(
        'success',
        result.affectedItems > 0
          ? `Campo excluído; valores removidos de ${result.affectedItems} item(ns).`
          : 'Campo excluído.',
      );
      setFieldToDelete(null);
      typeQuery.reload();
      notifyTypesChanged();
      focusElementById('fields-heading');
    } catch (error) {
      pushToast('error', errorMessage(error));
    } finally {
      setDeletingField(false);
    }
  };

  const openViewModal = (mode: 'create' | 'edit', view: ImageView | null) => {
    setViewName(view?.name ?? '');
    setViewError(null);
    setViewModal({ open: true, mode, view });
  };

  const handleViewSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!type) return;
    if (viewName.trim() === '') {
      setViewError('Informe o nome da view.');
      return;
    }
    if (viewName.trim().length > 100) {
      setViewError('Use até 100 caracteres.');
      return;
    }
    setSavingView(true);
    setViewError(null);
    try {
      if (viewModal.mode === 'edit' && viewModal.view) {
        await api.updateView(type.id, viewModal.view.id, { name: viewName.trim() });
        pushToast('success', 'View atualizada.');
      } else {
        await api.createView(type.id, { name: viewName.trim() });
        pushToast(
          'success',
          type.itemCount > 0
            ? 'View adicionada. Itens existentes ficarão com imagem pendente nesta view até serem editados.'
            : 'View adicionada.',
        );
      }
      setViewModal({ open: false, mode: 'create', view: null });
      typeQuery.reload();
      notifyTypesChanged();
    } catch (error) {
      const mapped = errorFieldMap(error);
      setViewError(mapped.name ?? errorMessage(error));
    } finally {
      setSavingView(false);
    }
  };

  const moveView = async (index: number, direction: -1 | 1) => {
    if (!type || reordering) return;
    const target = index + direction;
    if (target < 0 || target >= type.imageViews.length) return;
    const views = [...type.imageViews];
    const moved = views[index];
    [views[index], views[target]] = [views[target], views[index]];
    setReordering(true);
    try {
      for (let i = 0; i < views.length; i += 1) {
        if (views[i].position !== i) {
          await api.updateView(type.id, views[i].id, { position: i });
        }
      }
      typeQuery.reload();
      setLiveMessage(`View ${moved.name} movida para a posição ${target + 1} de ${views.length}.`);
      focusElementById('views-heading');
    } catch (error) {
      pushToast('error', `Não foi possível reordenar: ${errorMessage(error)}`);
      typeQuery.reload();
    } finally {
      setReordering(false);
    }
  };

  const confirmDeleteView = async () => {
    if (!type || !viewToDelete) return;
    setDeletingView(true);
    try {
      await api.deleteView(type.id, viewToDelete.id);
      pushToast('success', 'View excluída.');
      setViewToDelete(null);
      typeQuery.reload();
      focusElementById('views-heading');
    } catch (error) {
      pushToast('error', errorMessage(error));
    } finally {
      setDeletingView(false);
    }
  };

  const handleDeleteType = async () => {
    if (!type) return;
    setDeletingType(true);
    try {
      const result = await api.deleteType(type.id, false);
      notifyTypesChanged();
      pushToast(
        'success',
        result.deletedObjects > 0
          ? `Tipo excluído (${result.deletedObjects} objeto(s) removido(s)).`
          : 'Tipo excluído.',
      );
      navigate('/tipos');
    } catch (error) {
      pushToast('error', errorMessage(error));
      setDeleteTypeOpen(false);
    } finally {
      setDeletingType(false);
    }
  };

  const handleForceDeleteType = async (event: FormEvent) => {
    event.preventDefault();
    if (!type) return;
    const typed = forceInput.trim().toLowerCase();
    const expected = type.name.trim().toLowerCase();
    if (typed !== expected) {
      setForceError(`Digite "${type.name}" para confirmar a exclusão.`);
      return;
    }
    setDeletingType(true);
    setForceError(null);
    try {
      const result = await api.deleteType(type.id, true);
      notifyTypesChanged();
      pushToast(
        'success',
        `Tipo e ${result.deletedItems} item(ns) excluídos. ${result.deletedObjects} objeto(s) removido(s)${
          result.failedObjects > 0 ? `; ${result.failedObjects} falha(s) no storage.` : '.'
        }`,
      );
      navigate('/tipos');
    } catch (error) {
      setForceError(errorMessage(error));
    } finally {
      setDeletingType(false);
    }
  };

  if (id === null) {
    return (
      <div className="page">
        <div className="empty-state">
          <h1 tabIndex={-1}>Tipo de coleção não encontrado</h1>
          <p>O identificador informado é inválido.</p>
          <Link to="/tipos" className="btn btn-primary">
            Ver tipos de coleção
          </Link>
        </div>
      </div>
    );
  }

  if (typeQuery.loading && !type) {
    return (
      <div className="page">
        <header className="page-header">
          <div>
            <p className="eyebrow">Tipo de coleção</p>
            <h1 tabIndex={-1}>Carregando tipo…</h1>
          </div>
        </header>
        <div className="card skeleton-card" aria-hidden="true">
          <div className="skeleton skeleton-line skeleton-title" />
          <div className="skeleton skeleton-line" />
          <div className="skeleton skeleton-line skeleton-short" />
        </div>
      </div>
    );
  }

  if (typeQuery.error || !type) {
    const isNotFound = typeQuery.error instanceof ApiClientError && typeQuery.error.statusCode === 404;
    return (
      <div className="page">
        {isNotFound ? (
          <div className="empty-state">
            <p className="eyebrow">Não encontrado</p>
            <h1 tabIndex={-1}>Tipo de coleção não encontrado</h1>
            <p>Ele pode ter sido excluído.</p>
            <Link to="/tipos" className="btn btn-primary">
              Ver tipos de coleção
            </Link>
          </div>
        ) : (
          <>
            <header className="page-header">
              <div>
                <p className="eyebrow">Tipo de coleção</p>
                <h1 tabIndex={-1}>Erro ao carregar tipo</h1>
              </div>
            </header>
            <div className="error-banner" role="alert">
              <p>{errorMessage(typeQuery.error)}</p>
              <button type="button" className="btn btn-secondary" onClick={typeQuery.reload}>
                Tentar novamente
              </button>
            </div>
          </>
        )}
      </div>
    );
  }

  const canDeleteView = (view: ImageView) =>
    type.imageViews.length > 1 && view.usageCount === 0;

  return (
    <div className="page">
      <nav aria-label="Trilha" className="breadcrumb">
        <Link to="/tipos">Tipos de coleção</Link>
        <span aria-hidden="true"> / </span>
        <span>{type.name}</span>
      </nav>

      <header className="page-header">
        <div>
          <p className="eyebrow">Editor do tipo</p>
          <h1 tabIndex={-1}>{type.name}</h1>
          <p className="page-subtitle">
            {type.itemCount} item(ns) · {type.totalQuantity} peça(s) · {type.fields.length} campo(s) ·{' '}
            {type.imageViews.length} view(s) de imagem
          </p>
        </div>
        <div className="header-actions">
          <Link to={`/itens?tipo=${type.id}`} className="btn btn-secondary">
            Ver itens
          </Link>
          <Link
            to={`/itens/novo?tipo=${type.id}`}
            className={`btn btn-primary ${type.imageViews.length === 0 ? 'is-disabled' : ''}`}
            aria-disabled={type.imageViews.length === 0}
            tabIndex={type.imageViews.length === 0 ? -1 : undefined}
            onClick={(event) => {
              if (type.imageViews.length === 0) event.preventDefault();
            }}
          >
            Novo item
          </Link>
        </div>
      </header>

      <nav className="section-nav" aria-label="Seções do tipo">
        <a href="#dados">Dados</a>
        <a href="#campos">Campos</a>
        <a href="#imagens">Imagens</a>
        <a href="#zona-risco">Zona de risco</a>
      </nav>

      <section id="dados" className="card section-card" aria-labelledby="dados-heading">
        <div className="section-heading-row">
          <div>
            <h2 id="dados-heading">Dados do tipo</h2>
            <p className="muted">Nome e descrição aparecem na lista de coleções.</p>
          </div>
        </div>
        <form onSubmit={handleSaveType} noValidate className="type-data-form">
          {typeFormError && (
            <div className="error-banner" role="alert">
              {typeFormError}
            </div>
          )}
          <div className={`field ${typeErrors.name ? 'has-error' : ''}`}>
            <label htmlFor="type-edit-name" className="field-label">
              Nome <span aria-hidden="true">*</span>
              <span className="sr-only"> (obrigatório)</span>
            </label>
            <input
              id="type-edit-name"
              className="input"
              value={name}
              aria-invalid={typeErrors.name ? true : undefined}
              aria-describedby={typeErrors.name ? 'type-edit-name-error' : undefined}
              onChange={(event) => setName(event.target.value)}
            />
            {typeErrors.name && (
              <p id="type-edit-name-error" className="field-error" role="alert">
                {typeErrors.name}
              </p>
            )}
          </div>
          <div className={`field ${typeErrors.description ? 'has-error' : ''}`}>
            <label htmlFor="type-edit-description" className="field-label">
              Descrição <span className="field-optional">(opcional)</span>
            </label>
            <textarea
              id="type-edit-description"
              className="input"
              rows={2}
              value={description}
              aria-invalid={typeErrors.description ? true : undefined}
              aria-describedby={typeErrors.description ? 'type-edit-description-error' : undefined}
              onChange={(event) => setDescription(event.target.value)}
            />
            {typeErrors.description && (
              <p id="type-edit-description-error" className="field-error" role="alert">
                {typeErrors.description}
              </p>
            )}
          </div>
          <div>
            <button type="submit" className="btn btn-primary" disabled={savingType}>
              {savingType ? 'Salvando…' : 'Salvar dados'}
            </button>
          </div>
        </form>
      </section>

      <section id="campos" className="card section-card" aria-labelledby="fields-heading">
        <div className="section-heading-row">
          <div>
            <h2 id="fields-heading" tabIndex={-1}>
              Campos do template
            </h2>
            <p className="muted">
              A ordem do formulário de item segue a posição de cada campo. Campos de sistema têm
              cadeado e regras próprias.
            </p>
          </div>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => setFieldModal({ open: true, mode: 'create', field: null })}
          >
            Adicionar campo
          </button>
        </div>

        <ol className="editor-list">
          {type.fields.map((field, index) => (
            <li className="editor-row" key={field.id}>
              <div className="order-controls" role="group" aria-label={`Reordenar campo ${field.name}`}>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label={`Mover campo ${field.name} para cima`}
                  disabled={index === 0 || reordering}
                  onClick={() => void moveField(index, -1)}
                >
                  ↑
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label={`Mover campo ${field.name} para baixo`}
                  disabled={index === type.fields.length - 1 || reordering}
                  onClick={() => void moveField(index, 1)}
                >
                  ↓
                </button>
              </div>
              <div className="editor-row-main">
                <div className="editor-row-title">
                  <strong>{field.name}</strong>
                  <span className="badge">{FIELD_TYPE_LABELS[field.fieldType]}</span>
                  {field.required && <span className="badge badge-accent">Obrigatório</span>}
                  {field.isSystem && (
                    <span className="badge badge-system" title="Campo de sistema">
                      <span aria-hidden="true">🔒</span> Sistema
                    </span>
                  )}
                </div>
                <p className="muted small">
                  Posição {field.position} · Usado em {field.usageCount} item(ns)
                  {isNameSystemField(field)
                    ? ' · nome do item fica na coluna name'
                    : field.fieldType === 'select' && Array.isArray(field.options)
                      ? ` · ${field.options.length} opção(ões)`
                      : ''}
                </p>
              </div>
              <div className="row-actions">
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => setFieldModal({ open: true, mode: 'edit', field })}
                >
                  Editar
                </button>
                {!field.isSystem && (
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm btn-danger-text"
                    onClick={() => setFieldToDelete(field)}
                  >
                    Excluir
                  </button>
                )}
              </div>
            </li>
          ))}
        </ol>
      </section>

      <section id="imagens" className="card section-card" aria-labelledby="views-heading">
        <div className="section-heading-row">
          <div>
            <h2 id="views-heading" tabIndex={-1}>
              Views de imagem
            </h2>
            <p className="muted">
              Cada item precisa de uma imagem para cada view. Máximo de 10 views. Views com imagens
              não podem ser excluídas.
            </p>
            {type.itemCount > 0 && (
              <p className="notice-inline">
                Adicionar uma view nova deixa os {type.itemCount} item(ns) existentes com imagem
                pendente nessa view até serem editados.
              </p>
            )}
          </div>
          <button
            type="button"
            className="btn btn-secondary"
            disabled={type.imageViews.length >= 10}
            onClick={() => openViewModal('create', null)}
          >
            Adicionar view
          </button>
        </div>

        <ol className="editor-list">
          {type.imageViews.map((view, index) => (
            <li className="editor-row" key={view.id}>
              <div className="order-controls" role="group" aria-label={`Reordenar view ${view.name}`}>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label={`Mover view ${view.name} para cima`}
                  disabled={index === 0 || reordering}
                  onClick={() => void moveView(index, -1)}
                >
                  ↑
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label={`Mover view ${view.name} para baixo`}
                  disabled={index === type.imageViews.length - 1 || reordering}
                  onClick={() => void moveView(index, 1)}
                >
                  ↓
                </button>
              </div>
              <div className="editor-row-main">
                <div className="editor-row-title">
                  <strong>{view.name}</strong>
                  <span className="badge">Posição {view.position}</span>
                  {index === 0 && <span className="badge badge-accent">Thumbnail preferencial</span>}
                </div>
                <p className="muted small">
                  {view.usageCount} imagem(ns) de item
                  {type.imageViews.length === 1 ? ' · última view não pode ser excluída' : ''}
                  {view.usageCount > 0 ? ' · com imagens não pode ser excluída' : ''}
                </p>
              </div>
              <div className="row-actions">
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => openViewModal('edit', view)}
                >
                  Renomear
                </button>
                <button
                  type="button"
                  className="btn btn-ghost btn-sm btn-danger-text"
                  disabled={!canDeleteView(view)}
                  title={
                    !canDeleteView(view)
                      ? view.usageCount > 0
                        ? 'View com imagens não pode ser excluída'
                        : 'A última view não pode ser excluída'
                      : undefined
                  }
                  onClick={() => setViewToDelete(view)}
                >
                  Excluir
                </button>
              </div>
            </li>
          ))}
        </ol>
      </section>

      <section id="zona-risco" className="card section-card danger-zone" aria-labelledby="zona-risco-heading">
        <div className="section-heading-row">
          <div>
            <h2 id="zona-risco-heading">Zona de risco</h2>
            <p className="muted">
              A exclusão de um tipo é permanente e não há lixeira ou desfazer.
            </p>
          </div>
          {type.itemCount === 0 ? (
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => setDeleteTypeOpen(true)}
            >
              Excluir tipo
            </button>
          ) : (
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => {
                setForceInput('');
                setForceError(null);
                setForceDeleteOpen(true);
              }}
            >
              Excluir tipo e {type.itemCount} item(ns)…
            </button>
          )}
        </div>
      </section>

      <FieldFormModal
        open={fieldModal.open}
        mode={fieldModal.mode}
        typeId={type.id}
        field={fieldModal.field}
        onClose={() => setFieldModal({ open: false, mode: 'create', field: null })}
        onSaved={() => {
          setFieldModal({ open: false, mode: 'create', field: null });
          typeQuery.reload();
          notifyTypesChanged();
          pushToast('success', fieldModal.mode === 'edit' ? 'Campo atualizado.' : 'Campo adicionado.');
        }}
      />

      <ConfirmDialog
        open={fieldToDelete !== null}
        title={`Excluir campo "${fieldToDelete?.name ?? ''}"?`}
        confirmLabel="Excluir campo"
        danger
        busy={deletingField}
        onCancel={() => setFieldToDelete(null)}
        onConfirm={confirmDeleteField}
      >
        <p>
          Os valores deste campo serão apagados de{' '}
          <strong>{fieldToDelete?.usageCount ?? 0} item(ns)</strong>. Esta ação não pode ser
          desfeita.
        </p>
      </ConfirmDialog>

      <Modal
        open={viewModal.open}
        onClose={() => {
          if (!savingView) setViewModal({ open: false, mode: 'create', view: null });
        }}
        title={viewModal.mode === 'edit' ? 'Renomear view' : 'Nova view de imagem'}
        description="Exemplos: Capa, Frente, Verso, Foto principal."
        size="sm"
        preventDismiss={viewModal.open && viewName !== (viewModal.view?.name ?? '')}
        footer={
          <>
            <button
              type="button"
              className="btn btn-secondary"
              disabled={savingView}
              onClick={() => setViewModal({ open: false, mode: 'create', view: null })}
            >
              Cancelar
            </button>
            <button type="submit" form="view-form" className="btn btn-primary" disabled={savingView}>
              {savingView ? 'Salvando…' : viewModal.mode === 'edit' ? 'Salvar nome' : 'Adicionar view'}
            </button>
          </>
        }
      >
        <form id="view-form" onSubmit={handleViewSubmit} noValidate>
          <div className={`field ${viewError ? 'has-error' : ''}`}>
            <label htmlFor="view-name-input" className="field-label">
              Nome da view <span aria-hidden="true">*</span>
              <span className="sr-only"> (obrigatório)</span>
            </label>
            <input
              id="view-name-input"
              className="input"
              value={viewName}
              data-autofocus
              aria-invalid={viewError ? true : undefined}
              aria-describedby={viewError ? 'view-name-error' : undefined}
              onChange={(event) => setViewName(event.target.value)}
            />
            {viewError && (
              <p id="view-name-error" className="field-error" role="alert">
                {viewError}
              </p>
            )}
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={viewToDelete !== null}
        title={`Excluir view "${viewToDelete?.name ?? ''}"?`}
        confirmLabel="Excluir view"
        danger
        busy={deletingView}
        onCancel={() => setViewToDelete(null)}
        onConfirm={confirmDeleteView}
      >
        <p>Esta view será removida do template do tipo. Esta ação não pode ser desfeita.</p>
      </ConfirmDialog>

      <ConfirmDialog
        open={deleteTypeOpen}
        title={`Excluir tipo "${type.name}"?`}
        confirmLabel="Excluir tipo"
        danger
        busy={deletingType}
        onCancel={() => setDeleteTypeOpen(false)}
        onConfirm={handleDeleteType}
      >
        <p>O tipo não possui itens. Campos e views do template serão removidos junto.</p>
      </ConfirmDialog>

      <Modal
        open={forceDeleteOpen}
        onClose={() => {
          if (!deletingType) setForceDeleteOpen(false);
        }}
        title={`Excluir tipo "${type.name}" e seus itens?`}
        size="sm"
        preventDismiss={forceInput !== ''}
        footer={
          <>
            <button
              type="button"
              className="btn btn-secondary"
              disabled={deletingType}
              data-autofocus
              onClick={() => setForceDeleteOpen(false)}
            >
              Cancelar
            </button>
            <button
              type="submit"
              form="force-delete-form"
              className="btn btn-danger"
              disabled={
                deletingType ||
                forceInput.trim().toLowerCase() !== type.name.trim().toLowerCase()
              }
            >
              {deletingType ? 'Excluindo…' : `Excluir tipo e ${type.itemCount} item(ns)`}
            </button>
          </>
        }
      >
        <form id="force-delete-form" onSubmit={handleForceDeleteType} noValidate>
          <div className="danger-box" role="note">
            <p>
              Isso apagará permanentemente <strong>{type.itemCount} item(ns)</strong>, seus valores
              de campos, imagens e objetos no storage, além dos campos e views do template. Não há
              como desfazer.
            </p>
          </div>
          <div className={`field ${forceError ? 'has-error' : ''}`}>
            <label htmlFor="force-delete-input" className="field-label">
              Digite <strong>{type.name}</strong> para confirmar
            </label>
            <input
              id="force-delete-input"
              className="input"
              value={forceInput}
              aria-invalid={forceError ? true : undefined}
              aria-describedby={forceError ? 'force-delete-error' : 'force-delete-hint'}
              onChange={(event) => {
                setForceInput(event.target.value);
                if (forceError) setForceError(null);
              }}
            />
            <p id="force-delete-hint" className="field-hint">
              A comparação ignora espaços nas pontas e maiúsculas/minúsculas.
            </p>
            {forceError && (
              <p id="force-delete-error" className="field-error" role="alert">
                {forceError}
              </p>
            )}
          </div>
        </form>
      </Modal>

      <div className="sr-only" role="status" aria-live="polite">
        {liveMessage}
      </div>
    </div>
  );
}
