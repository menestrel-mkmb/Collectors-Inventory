import { FormEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiClientError, errorFieldMap, errorMessage, notifyTypesChanged } from '../api/client';
import { Modal } from '../components/Modal';
import { useToast } from '../components/Toast';
import { usePageTitle, useQuery } from '../hooks/useQuery';

export function TypesPage() {
  usePageTitle('Tipos de coleção');
  const navigate = useNavigate();
  const { pushToast } = useToast();
  const typesQuery = useQuery(() => api.listTypes(), []);
  const [createOpen, setCreateOpen] = useState(false);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const openCreate = () => {
    setName('');
    setDescription('');
    setErrors({});
    setFormError(null);
    setCreateOpen(true);
  };

  const handleCreate = async (event: FormEvent) => {
    event.preventDefault();
    const nextErrors: Record<string, string> = {};
    if (name.trim() === '') nextErrors.name = 'Informe o nome do tipo de coleção.';
    if (name.trim().length > 100) nextErrors.name = 'Use até 100 caracteres.';
    if (description.trim().length > 2000) nextErrors.description = 'Use até 2000 caracteres.';
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;
    setSaving(true);
    setFormError(null);
    try {
      const created = await api.createType({
        name: name.trim(),
        description: description.trim() === '' ? null : description.trim(),
      });
      notifyTypesChanged();
      pushToast('success', 'Tipo de coleção criado.');
      setCreateOpen(false);
      navigate(`/tipos/${created.id}`);
    } catch (error) {
      const mapped = errorFieldMap(error);
      setErrors(mapped);
      setFormError(
        error instanceof ApiClientError && errorFieldMap(error).name
          ? null
          : errorMessage(error),
      );
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="page">
      <header className="page-header">
        <div>
          <p className="eyebrow">Catálogo</p>
          <h1 tabIndex={-1}>Tipos de coleção</h1>
          <p className="page-subtitle">
            Cada tipo define os campos e as imagens obrigatórias dos seus itens.
          </p>
        </div>
        <button type="button" className="btn btn-primary" onClick={openCreate}>
          Novo tipo
        </button>
      </header>

      {typesQuery.loading && (
        <div className="type-grid" aria-label="Carregando tipos">
          {[0, 1, 2].map((index) => (
            <div className="card skeleton-card" key={index} aria-hidden="true">
              <div className="skeleton skeleton-line skeleton-title" />
              <div className="skeleton skeleton-line" />
              <div className="skeleton skeleton-line skeleton-short" />
            </div>
          ))}
        </div>
      )}

      {!typesQuery.loading && typesQuery.error && (
        <div className="error-banner" role="alert">
          <p>Não foi possível carregar os tipos: {errorMessage(typesQuery.error)}</p>
          <button type="button" className="btn btn-secondary" onClick={typesQuery.reload}>
            Tentar novamente
          </button>
        </div>
      )}

      {!typesQuery.loading && !typesQuery.error && typesQuery.data && typesQuery.data.length === 0 && (
        <div className="empty-state">
          <p className="eyebrow">Comece por aqui</p>
          <h2>Nenhum tipo de coleção ainda</h2>
          <p>
            Crie um tipo como “HQ” ou “Moedas” para definir os campos e as views de imagem do
            seu catálogo.
          </p>
          <button type="button" className="btn btn-primary" onClick={openCreate}>
            Criar primeiro tipo
          </button>
        </div>
      )}

      {!typesQuery.loading && !typesQuery.error && typesQuery.data && typesQuery.data.length > 0 && (
        <ul className="type-grid">
          {typesQuery.data.map((type) => (
            <li className="card type-card" key={type.id}>
              <div>
                <h2 className="card-title">
                  <Link to={`/tipos/${type.id}`}>{type.name}</Link>
                </h2>
                <p className="muted">{type.description || 'Sem descrição.'}</p>
              </div>
              <dl className="stat-row">
                <div>
                  <dt>Itens</dt>
                  <dd>{type.itemCount}</dd>
                </div>
                <div>
                  <dt>Peças</dt>
                  <dd>{type.totalQuantity}</dd>
                </div>
                <div>
                  <dt>Campos</dt>
                  <dd>{type.fieldCount}</dd>
                </div>
                <div>
                  <dt>Views</dt>
                  <dd>{type.imageViewCount}</dd>
                </div>
              </dl>
              {type.imageViewCount === 0 && (
                <p className="notice-inline">Adicione uma view de imagem para poder cadastrar itens.</p>
              )}
              <div className="card-actions">
                <Link to={`/tipos/${type.id}`} className="btn btn-secondary">
                  Editar estrutura
                </Link>
                <Link to={`/itens?tipo=${type.id}`} className="btn btn-ghost">
                  Ver itens
                </Link>
              </div>
            </li>
          ))}
        </ul>
      )}

      <Modal
        open={createOpen}
        onClose={() => {
          if (!saving) setCreateOpen(false);
        }}
        title="Novo tipo de coleção"
        description="Os campos Nome e Estado de Conservação e a view Principal são criados automaticamente."
        preventDismiss={name.trim() !== '' || description.trim() !== ''}
        footer={
          <>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => setCreateOpen(false)}
              disabled={saving}
            >
              Cancelar
            </button>
            <button type="submit" form="create-type-form" className="btn btn-primary" disabled={saving}>
              {saving ? 'Criando…' : 'Criar tipo'}
            </button>
          </>
        }
      >
        <form id="create-type-form" onSubmit={handleCreate} noValidate>
          {formError && (
            <div className="error-banner" role="alert">
              {formError}
            </div>
          )}
          <div className={`field ${errors.name ? 'has-error' : ''}`}>
            <label htmlFor="type-name" className="field-label">
              Nome <span aria-hidden="true">*</span>
              <span className="sr-only"> (obrigatório)</span>
            </label>
            <input
              id="type-name"
              className="input"
              value={name}
              data-autofocus
              aria-invalid={errors.name ? true : undefined}
              aria-describedby={errors.name ? 'type-name-error' : undefined}
              onChange={(event) => setName(event.target.value)}
            />
            {errors.name && (
              <p id="type-name-error" className="field-error" role="alert">
                {errors.name}
              </p>
            )}
          </div>
          <div className={`field ${errors.description ? 'has-error' : ''}`}>
            <label htmlFor="type-description" className="field-label">
              Descrição <span className="field-optional">(opcional)</span>
            </label>
            <textarea
              id="type-description"
              className="input"
              rows={3}
              value={description}
              aria-invalid={errors.description ? true : undefined}
              aria-describedby={errors.description ? 'type-description-error' : undefined}
              onChange={(event) => setDescription(event.target.value)}
            />
            {errors.description && (
              <p id="type-description-error" className="field-error" role="alert">
                {errors.description}
              </p>
            )}
          </div>
        </form>
      </Modal>
    </div>
  );
}
