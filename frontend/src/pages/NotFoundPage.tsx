import { Link } from 'react-router-dom';
import { usePageTitle } from '../hooks/useQuery';

export function NotFoundPage() {
  usePageTitle('Página não encontrada');
  return (
    <div className="page">
      <div className="empty-state">
        <p className="eyebrow">Erro 404</p>
        <h1 tabIndex={-1}>Página não encontrada</h1>
        <p>O endereço acessado não existe neste inventário.</p>
        <Link to="/itens" className="btn btn-primary">
          Ir para os itens
        </Link>
      </div>
    </div>
  );
}
