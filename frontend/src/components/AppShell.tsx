import { useEffect, useRef, useState } from 'react';
import { Link, Outlet, useLocation } from 'react-router-dom';
import { api } from '../api/client';
import { applyTheme, readThemeMode, saveThemeMode, watchSystemTheme } from '../lib/theme';
import type { ThemeMode } from '../lib/theme';
import type { CollectionTypeSummary } from '../types';

export function AppShell() {
  const location = useLocation();
  const [types, setTypes] = useState<CollectionTypeSummary[]>([]);
  const [menuOpen, setMenuOpen] = useState(false);
  const [announcement, setAnnouncement] = useState('');
  const [themeMode, setThemeMode] = useState<ThemeMode>(() => readThemeMode());
  const menuButtonRef = useRef<HTMLButtonElement>(null);
  const sidebarRef = useRef<HTMLElement>(null);

  const params = new URLSearchParams(location.search);
  const activeTypeParam = params.get('tipo');

  useEffect(() => {
    applyTheme(themeMode);
    if (themeMode !== 'system') return;
    return watchSystemTheme(() => applyTheme('system'));
  }, [themeMode]);

  useEffect(() => {
    let active = true;
    const load = () => {
      api
        .listTypes()
        .then((result) => {
          if (active) setTypes(result);
        })
        .catch(() => {
          // O erro é exibido nas páginas; a navegação lateral apenas omite a lista.
        });
    };
    load();
    const onChange = () => load();
    window.addEventListener('collection-types-changed', onChange);
    return () => {
      active = false;
      window.removeEventListener('collection-types-changed', onChange);
    };
  }, []);

  useEffect(() => {
    setMenuOpen(false);
  }, [location.pathname, location.search]);

  useEffect(() => {
    window.scrollTo(0, 0);
    const focusMainHeading = () => {
      if (document.activeElement !== document.body) return;
      const heading = document.querySelector<HTMLElement>('main h1');
      if (heading) {
        if (!heading.hasAttribute('tabindex')) heading.setAttribute('tabindex', '-1');
        heading.focus({ preventScroll: true });
      }
    };
    const timer = window.setTimeout(focusMainHeading, 30);
    const main = document.getElementById('main-content');
    const observer =
      typeof MutationObserver !== 'undefined'
        ? new MutationObserver(() => focusMainHeading())
        : null;
    if (observer && main) {
      observer.observe(main, { childList: true, subtree: true, characterData: true });
    }
    const stopObserverTimer = window.setTimeout(() => observer?.disconnect(), 2500);
    const announceTimer = window.setTimeout(() => {
      setAnnouncement(document.title);
    }, 180);
    return () => {
      window.clearTimeout(timer);
      window.clearTimeout(stopObserverTimer);
      window.clearTimeout(announceTimer);
      observer?.disconnect();
    };
  }, [location.pathname]);

  useEffect(() => {
    if (!menuOpen) return;
    const first = sidebarRef.current?.querySelector<HTMLElement>('a, button');
    first?.focus();
    const handleKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setMenuOpen(false);
        menuButtonRef.current?.focus();
      }
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [menuOpen]);

  const isTypesActive = location.pathname.startsWith('/tipos');
  const isItemsRoot = location.pathname === '/itens' && !activeTypeParam;

  return (
    <>
      <a className="skip-link" href="#main-content">
        Pular para o conteúdo
      </a>
      <div className="app-shell">
        <header className="mobile-topbar">
          <button
            ref={menuButtonRef}
            type="button"
            className="btn btn-secondary mobile-menu-button"
            aria-expanded={menuOpen}
            aria-controls="app-sidebar"
            onClick={() => setMenuOpen((value) => !value)}
          >
            {menuOpen ? 'Fechar menu' : 'Menu'}
          </button>
          <Link to="/itens" className="mobile-brand">
            Inventário
          </Link>
        </header>

        <aside
          ref={sidebarRef}
          id="app-sidebar"
          className={`sidebar ${menuOpen ? 'is-open' : ''}`}
        >
          <div className="brand-block">
            <Link to="/itens" className="brand-link">
              <span className="brand-mark" aria-hidden="true">
                CI
              </span>
              <span>
                <span className="brand-name">Inventário</span>
                <span className="brand-subtitle">Catálogo de coleção</span>
              </span>
            </Link>
          </div>

          <nav aria-label="Navegação principal" className="side-nav">
            <Link
              to="/itens"
              className={`side-link ${isItemsRoot ? 'is-active' : ''}`}
              aria-current={isItemsRoot ? 'page' : undefined}
            >
              Itens
            </Link>
            <Link
              to="/tipos"
              className={`side-link ${isTypesActive ? 'is-active' : ''}`}
              aria-current={isTypesActive ? 'page' : undefined}
            >
              Tipos de coleção
            </Link>
          </nav>

          <div className="side-section">
            <h2 className="side-heading">Coleções</h2>
            {types.length === 0 ? (
              <p className="side-empty">Nenhum tipo cadastrado ainda.</p>
            ) : (
              <ul className="side-types">
                {types.map((type) => {
                  const active = activeTypeParam === String(type.id);
                  return (
                    <li key={type.id}>
                      <Link
                        to={`/itens?tipo=${type.id}`}
                        className={`side-type-link ${active ? 'is-active' : ''}`}
                        aria-current={active ? 'page' : undefined}
                      >
                        <span className="side-type-name">{type.name}</span>
                        <span className="side-type-count" aria-hidden="true">
                          {type.itemCount}
                        </span>
                        <span className="sr-only"> — {type.itemCount} itens</span>
                      </Link>
                    </li>
                  );
                })}
              </ul>
            )}
            <Link to="/tipos" className="side-manage-link">
              + Gerenciar tipos
            </Link>
          </div>

          <p className="side-footnote">Uso local · um único usuário</p>

          <label className="theme-picker">
            <span className="side-heading">Tema</span>
            <select
              className="input theme-select"
              value={themeMode}
              onChange={(event) => {
                const mode = event.target.value as ThemeMode;
                setThemeMode(mode);
                saveThemeMode(mode);
              }}
            >
              <option value="system">Sistema</option>
              <option value="light">Claro</option>
              <option value="dark">Escuro</option>
            </select>
          </label>
        </aside>

        <div className="main-wrap">
          <main id="main-content" tabIndex={-1}>
            <Outlet />
          </main>
        </div>
      </div>
      <div className="sr-only" role="status" aria-live="polite" aria-atomic="true">
        {announcement}
      </div>
    </>
  );
}
