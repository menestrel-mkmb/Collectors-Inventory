import { createBrowserRouter, Navigate, RouterProvider } from 'react-router-dom';
import { AppShell } from './components/AppShell';
import { ToastProvider } from './components/Toast';
import { ItemFormPage } from './pages/ItemFormPage';
import { ItemsPage } from './pages/ItemsPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { TypeEditorPage } from './pages/TypeEditorPage';
import { TypesPage } from './pages/TypesPage';

const router = createBrowserRouter([
  {
    element: <AppShell />,
    children: [
      { path: '/', element: <Navigate to="/itens" replace /> },
      { path: '/itens', element: <ItemsPage /> },
      { path: '/itens/novo', element: <ItemFormPage mode="create" /> },
      { path: '/itens/:id/editar', element: <ItemFormPage mode="edit" /> },
      { path: '/tipos', element: <TypesPage /> },
      { path: '/tipos/:id', element: <TypeEditorPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]);

export default function App() {
  return (
    <ToastProvider>
      <RouterProvider router={router} />
    </ToastProvider>
  );
}
